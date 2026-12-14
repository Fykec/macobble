# macOS 原生化设计：应用外壳与权限层

本轮只做设计与计划，不改代码。范围限定为前面分析中优先级最高的两层：

1. **应用外壳层**：把 `macosApp/Main.kt` 的手搓 `NSApplication` + Compose `Window` 重构为原生 `NSApplicationDelegate`
2. **平台权限层**：让 `MacosPermissionRequester` 真实查询/申请 macOS 权限

设计遵循 `CLAUDE.md` 的硬约束：最小改动、复用现有抽象、单一职责 PR、注释极简、新逻辑要有单测。

---

## 一、设计前提（已核实的事实）

| # | 事实 | 依据 |
|---|---|---|
| F1 | Compose 1.13.0 的 macOS klib **不设置** `NSApplication.delegate`，delegate 可安全接管 | `klib dump-metadata` 扫过全部 `ui-*-macosArm64Main-1.13.0.klib`，无 delegate/ShouldTerminate 符号；产物中的 `NSApplicationDelegate` 协议符号来自 K/N 的 AppKit 绑定 |
| F2 | K/N 2.4.21 已导出完整 `NSApplicationDelegateProtocol`（`open fun`，可选择性 override） | `~/.konan/.../klib/platform/macos_arm64/org.jetbrains.kotlin.native.platform.AppKit` |
| F3 | `PebbleAppDelegate.init()` 已在 `MacosApplication.kt:41` 调用，其中 `permissionsRequester.init()` 也在跑 | `PebbleAppDelegate.kt:81-90` |
| F4 | **`PebbleAppDelegate.onAppResumed()` 全项目无调用点** → `AppResumed` 通道从不触发 → 用户从"系统设置"改完权限回来不会刷新 | grep `onAppResumed()` 只有定义；`PermissionRequester.init()` 订阅了 `appResumed.appResumed` |
| F5 | `MacosPermissionRequester` 三个方法分别是 `Rejected` / `false` / 固定跳蓝牙设置页 | `util/src/macosMain/.../MacosPermissionRequester.kt` |
| F6 | `RequiredPermissions` 在 macOS 是 `flow { emit(emptySet()) }` → `missingPermissions` 恒空；但 `grantedPermissions` 被 `CalendarScreen`、`OnboardingScreen` 等消费 | `macosDefaultModule.kt`；`CalendarScreen.kt:65`、`PermissionsScreen.kt:58` |
| F7 | `appleMain/WatchesScreen.ios.kt` 的 `scanPermission()` 返回 `null` → 蓝牙权限不参与扫描前置检查 | `pebble/src/appleMain/.../WatchesScreen.ios.kt:43` |
| F8 | `Info.plist` 已声明 `pebblecore` / `pebble` URL scheme，但无 `application:openURLs:` 处理入口 | `macosApp/src/macosMain/resources/Info.plist` |
| F9 | 权限相关 Darwin 绑定的 K/N 签名均已确认可用（CoreBluetooth / EventKit / Contacts / CoreLocation / UserNotifications） | 见 §三 映射表，逐个由 `klib dump-metadata` 核实 |
| F10 | 当前系统 macOS 27.2.1，隐私设置由 `SecurityPrivacyExtension.appex` 提供；旧 `com.apple.preference.security` URL 需实测 | `sw_vers`、`/System/Library/ExtensionKit/Extensions/` |

**F4 是两层之间的真实联动点**：外壳层接上 `applicationDidBecomeActive` 后，权限层才具备"从系统设置返回自动刷新"的能力，而不需要自建轮询或定时器。

### 当前问题链（权限层）

```
init() 跑一次 → hasPermission() 恒 false → grantedPermissions = ∅
                                          ├─ CalendarScreen 红色横幅常驻，点 Approve 恒 Rejected
                                          ├─ Onboarding 权限页的申请按钮无效
                                          └─ openPermissionsScreen 只跳蓝牙，日历/通讯录申请失败无处可去
appResumed 不通 → 用户在系统设置里改完权限，回来仍是 ∅
```

---

## 二、设计 A：应用外壳 AppDelegate 化

### 2.1 目标与边界

把决定进程存亡、激活状态、外部事件入口的逻辑从 `main()` 和 Compose 的 `DisposableEffect` 里收出来自成一层。

**改**：`macosApp/src/macosMain/kotlin/coredevices/coreapp/Main.kt`（拆出新文件 `PebbleAppDelegate.kt`）
**不动**：`composeApp` 的任何 Composable、`MacosApplication.kt` 的 Koin 接线、业务/数据层

### 2.2 目标结构

```
main()
 ├─ NSApplication.sharedApplication()
 ├─ app.delegate = appDelegate        ← 顶层 val 强引用保活
 ├─ app.setActivationPolicy(.Regular)
 ├─ Window(...) { MacosApp() }        ← 只负责画界面与窗口 frame
 └─ app.run()

PebbleAppDelegate : NSObject(), NSApplicationDelegateProtocol   ← 原生外壳
 ├─ 生命周期 / 激活状态
 ├─ 关窗即退出、Dock 重开
 └─ 外部事件（URL scheme / 文件）
```

### 2.3 回调 → 现有能力映射

| Delegate 回调 | 接管后的动作 | 替换掉的现有实现 |
|---|---|---|
| `applicationShouldTerminateAfterLastWindowClosed(sender): Boolean` | 返回 `true` | `NSWindowWillCloseNotification` observer + `terminating` guard |
| `applicationShouldHandleReopen(sender, hasVisibleWindows): Boolean` | 无可见窗口时重建 `Window` 组合 | 无（现在靠关窗即退出绕开） |
| `applicationDidBecomeActive(notification)` | `DebugLogs.setAppActive(true)`；`PebbleAppDelegate.onAppResumed()`（Koin 就绪时） | `NSApplicationDidBecomeActiveNotification` observer |
| `applicationDidResignActive(notification)` | `setAppActive(false)` + `[Lifecycle] resigned` | `NSApplicationDidResignActiveNotification` observer |
| `applicationWillTerminate(notification)` | `[Lifecycle] terminate` | `NSApplicationWillTerminateNotification` observer |
| `application(application, openURLs: List<*>)` | 转 `PebbleDeepLinkHandler.handle(Uri.parse(...))` | 无（F8） |
| `applicationDidFinishLaunching(notification)` | 消费冷启动期间暂存的 URL | 无 |

`DebugLogs.startWriting` 的 60 秒心跳、`setAppActive`、session 分隔行**保持不变**——它们是诊断基础设施，不属于外壳职责。

### 2.4 已确认的协议签名（K/N 2.4.21）

```kotlin
// platform.AppKit.NSApplicationDelegateProtocol
override fun applicationShouldTerminateAfterLastWindowClosed(sender: NSApplication): Boolean
override fun applicationShouldHandleReopen(sender: NSApplication, hasVisibleWindows: Boolean): Boolean
override fun applicationDidBecomeActive(notification: NSNotification)
override fun applicationDidResignActive(notification: NSNotification)
override fun applicationWillTerminate(notification: NSNotification)
override fun application(application: NSApplication, openURLs: List<*>)
override fun application(sender: NSApplication, openFiles: List<*>)
// platform.AppKit.NSApplication
val delegate: NSApplicationDelegateProtocol?   // setDelegate(...)
```

### 2.5 三个必须处理的实现坑

**① delegate 强引用保活。** `NSApplication.delegate` 在 AppKit 是 unsafe-unretained，Kotlin 侧不持有强引用就会被 GC 回收，回调静默失效（与现在 `lifecycleObservers` 顶层 list 保活 observer 是同一问题）。用顶层 `private val appDelegate = PebbleAppDelegate()`，不要局部变量。

**② Koin 时序。** `main()` 里 Koin 图未就绪，`applicationDidBecomeActive` 又可能早于 composition 触发。沿用 `Main.kt` 里 `WatchStackDiagnostics` 已有的范式：`KoinPlatform.getKoinOrNull()` 延迟取依赖，取不到就跳过业务动作，只写日志。不新建桥接单例（避免 `CLAUDE.md §9` 的过度设计）。

**③ URL 冷启动。** `application(openURLs:)` 可能在 Koin 就绪前到达。AppDelegate 侧用一个 `pendingUrls: MutableList<String>` 暂存；`MacosApplication.kt` 在 composition 首次进入时（Koin 已可用）取出并交给 `PebbleDeepLinkHandler.handle()`。这是本设计里唯一新增的状态，需要单测覆盖暂存/消费语义。

### 2.6 回收清单

重构完成后删除：`installLifecycleLogging()`、`lifecycleObservers` 列表、`NSWindowWillCloseNotification` observer 及 `terminating` guard、四个 `NSNotificationCenter` import。`Window` 的 `DisposableEffect` 只保留 frame 相关设置。净效果应是**代码变少**。

---

## 三、设计 B：权限层真实实现

### 3.1 架构：薄适配 + 纯映射

为了让新逻辑可单测，把 Darwin 调用和状态判定分开：

```
MacosPermissionRequester : PermissionRequester          (util/macosMain)
 ├─ hasPermission()        → MacosPermissionStatus.of(permission)  【Darwin 查询】
 ├─ requestPlatformPermission() → suspendCancellableCoroutine     【Darwin 弹窗】
 └─ openPermissionsScreen() → 按 permission 选 System Settings pane

MacosPermissionStatus (enum) + asResult()                (util/macosMain, 纯 Kotlin)
 └─ 状态 → PermissionResult 映射，单测覆盖
```

`PermissionRequester` 的 common 基类**完全不改**（`CLAUDE.md §2` 复用现有抽象）；`macosDefaultModule.kt` 的绑定也保持 `singleOf(::MacosPermissionRequester)`。

### 3.2 Permission → macOS API 映射表

| Permission | 查询（K/N 绑定已核实） | 申请 | 结果映射 |
|---|---|---|---|
| `Bluetooth` | `CBManager.authorization: Long`（伴生对象），`CBManagerAuthorizationAllowedAlways = 3L` / `Denied = 2L` / `NotDetermined = 0L` / `Restricted = 1L` | 构造一次 `CBCentralManager(delegate = null, queue = null)` 触发 TCC，再读 authorization | AllowedAlways→Granted；Denied/Restricted→RejectedForever；其余→Rejected |
| `Calendar` | `EKEventStore.authorizationStatusForEntityType(EKEntityType.EKEntityTypeEvent): Long`，`EKAuthorizationStatusAuthorized/FullAccess = 3L`、`Denied = 2L` | `EKEventStore().requestAccessToEntityType(EKEntityType.EKEntityTypeEvent, completion)`（`Function2<Boolean, NSError?, Unit>`） | 同上 |
| `Contacts` | `CNContactStore.authorizationStatusForEntityType(CNEntityType.CNEntityTypeContacts): Long` | `CNContactStore().requestAccessForEntityType(...)` | 同上 |
| `Location` / `BackgroundLocation` | `CLLocationManager.authorizationStatus: Int`，`kCLAuthorizationStatusAuthorizedAlways = 3` / `AuthorizedWhenInUse = 4` | `CLLocationManager().requestWhenInUseAuthorization()` + delegate；`Info.plist` 已有 `NSLocationWhenInUseUsageDescription` | Always→Granted；WhenInUse→Location Granted / BackgroundLocation RejectedForever |
| `PostNotifications` | `UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings -> settings?.authorizationStatus }`，`UNAuthorizationStatusAuthorized = 2L` | `requestAuthorizationWithOptions(options, completion)` | 同上 |
| 其余 11 项 | 无对应 macOS 授权 | — | `Rejected`（不弹窗、不跳设置页、不记入 granted） |

**异步封装**：所有 completion-handler 用 `suspendCancellableCoroutine<Boolean>` 包成 suspend，`NSError` 非空一律视为失败。`PermissionRequester.requestPermission` 只在 `Granted` 时刷新，所以申请成功后不需要额外刷新逻辑。

**`RejectedForever` 的意义**：`PermissionsScreen.kt:128` 在该结果下会调用 `openPermissionsScreen()`。把 Denied/Restricted 映射成 `RejectedForever` 才能让用户跳到正确的设置页——这是当前"申请失败无处可去"的解法。

### 3.3 `openPermissionsScreen` 按权限分流

替换为 `when (permission)` 选择 pane，而不是固定蓝牙。建议集中成一个 `internal fun Permission.settingsPaneUrl(): String?`，纯 Kotlin 函数，可直接单测 URL 内容。

**需实测项**：本机 macOS 27.2.1，现有 `x-apple.systempreferences:com.apple.preference.security?Privacy_Bluetooth` 属旧格式；新版候选为 `x-apple.systempreferences:com.apple.settings.PrivacySecurity.extension?Privacy_<Pane>`。实施前用一个独立小命令验证哪个能正确打开对应 pane，再定值。未验证前不要猜。

### 3.4 与外壳层的联动（F4）

`applicationDidBecomeActive` 里调用 `PebbleAppDelegate.onAppResumed()`，触发 `AppResumed.appResumed` → `PermissionRequester.refreshPermissions()` → 重新跑一遍全部 `hasPermission()`。这样"去系统设置授权 → 切回 App → 权限 UI 自动更新"闭环成立，且不需要改 common 层。

### 3.5 风险：蓝牙申请与现有扫描冲突

`CBCentralManager` 构造会触发授权弹窗，但项目里 `LibPebble` 和 `RawBleScan` 各自持有 `CBCentralManager`。设计上申请用的实例构造后即释放（不放进 Koin、不做 long-lived 引用），并在验收时确认不会导致扫描中断或重复弹窗。若实测有冲突，退化为"Bluetooth 只查询不主动申请，`RejectedForever` 时跳设置页"——这也符合 macOS 上蓝牙权限通常由系统设置管理的习惯。

---

## 四、测试策略

| 层 | 测试 | 位置 |
|---|---|---|
| 纯映射 | `MacosPermissionStatus.asResult()` 全分支：Granted / NotDetermined / Denied / Restricted / Unsupported；`Location` 与 `BackgroundLocation` 在 WhenInUse 下的差异 | `util/src/macosMain` 对应的 `macosArm64Test` |
| pane 映射 | `settingsPaneUrl()` 对每个支持的权限返回非空且含正确 pane；不支持的返回 `null` | 同上 |
| URL 暂存 | pending URL 的暂存、消费一次后清空、Koin 未就绪时不丢失 | `macosApp` 或 `composeApp` 的 `macosArm64Test` |
| 构建门禁 | `compileKotlinMacosArm64`、`bundleApp`、`macosArm64Test` | JDK 21 必填：`JAVA_HOME=/Library/Java/JavaVirtualMachines/zulu-21.jdk/Contents/Home` |
| 运行时回归 | 会话行、`[Lifecycle]`、`[Heartbeat]` 持续；关窗退出；`open -a` 重开带窗口；后台挂一夜无新增 `Pebble_*.hang` / `.cpu_resource.diag` | `scripts/install_macos_app.sh --skip-build` 后用 CoreGraphics 查窗口 |

---

## 五、执行 Plan

按 `CLAUDE.md §7` 拆单一职责 PR，每步独立可回滚。**Step 1 全部完成并挂机验证后再动 Step 2**。

### Step 1：应用外壳 AppDelegate 化

| PR | 改动 | 验收 |
|---|---|---|
| **1a** | 新增 `PebbleAppDelegate.kt`：delegate 类 + 顶层强引用；`Main.kt` 设置 `app.delegate`；实现 `applicationShouldTerminateAfterLastWindowClosed` 并**删除** `NSWindowWillCloseNotification` 整套补丁 | 启动有窗口；AX 点关闭后进程退出且日志只有一条退出记录；`open -a` 重开带窗口；`[Lifecycle]` 不回归 |
| **1b** | 把 4 个 `NSNotificationCenter` observer 迁入 delegate 回调；`applicationDidBecomeActive` 接 `PebbleAppDelegate.onAppResumed()`；删除 `installLifecycleLogging()` 与 `lifecycleObservers` | 心跳与 `active` 状态正确；日志确认 `AppResumed` 被触发（为 Step 2 铺路，本 PR 不改权限代码） |
| **1c** | 实现 `application(application, openURLs:)` + pending URL 暂存/消费，接到 `PebbleDeepLinkHandler.handle()`；补 URL 暂存单测 | `open pebble://...` 冷启动和热启动都能进入对应页面；`macosArm64Test` 绿 |

> `applicationShouldHandleReopen` 若 1a 的"关窗即退出"已使 Dock 点击必然是新进程，可不实现——**只在实测发现确有 windowless 场景时才加**，避免为不存在的问题写代码。

### Step 2：权限层真实实现

| PR | 改动 | 验收 |
|---|---|---|
| **2a** | 新增 `MacosPermissionStatus` + `asResult()` + `settingsPaneUrl()` 两个纯函数及其单测；`MacosPermissionRequester.hasPermission()` 接查询（Bluetooth / Calendar / Contacts / Location / Notifications），其余返回 `false` | `macosArm64Test` 绿；启动后日志/UI 中 `grantedPermissions` 反映真实授权；`CalendarScreen` 横幅在已授权时消失 |
| **2b** | 实现 `requestPlatformPermission()` 的 suspend 封装与申请流程 | 未授权时点 Approve 弹出系统授权框；同意后 `grantedPermissions` 更新、UI 横幅消失；拒绝后返回 `RejectedForever` 并跳对应设置页 |
| **2c** | 按权限分流 `openPermissionsScreen()`；实测并定值新版 System Settings URL | 各权限跳转到正确 pane；从设置页切回 App 后状态自动刷新（验证 §3.4 闭环） |

### 门禁与回退

- 每个 PR 前确认工作区干净、跑完三条构建命令；提交信息承载设计背景，代码里不留 issue 号与辩护性注释
- 回退点：1a 若 delegate 回调不触发，回退到当前 `NSWindowWillCloseNotification` 方案（已验证可用）；2b 若蓝牙申请与扫描冲突，按 §3.5 退化为只查询
- 每步安装到本地后保留 `[Heartbeat]` 观察，不与明早 9:00 的挂机检查任务冲突

---

## 六、明确不做

- 业务 UI / 数据层 / 协议层改写（Compose 主场，改写等于重写）
- `NoOpWatchNotifier`、电量/网络、分享/保存/更新等其余 stub——按产品路线图另立计划
- 菜单栏、Dock 菜单、`.pbz` 文件关联、`application:openFiles:`——Info.plist 未声明文档类型，不在本轮
- 为"可能存在的 windowless 场景"提前实现 reopen 逻辑
- 修改 `PermissionRequester` common 基类或 `RequiredPermissions` 的 `emptySet()` 语义

---

## 七、待实测 / 待确认

| 项 | 影响 |
|---|---|
| macOS 27.2.1 的 System Settings 隐私 pane URL 格式 | 决定 2c 的 `settingsPaneUrl()` 定值，猜错会静默打开错误页面 |
| `CBCentralManager` 临时实例是否触发重复授权弹窗 / 干扰主扫描 | 决定 2b 蓝牙分支是否需要退化 |
| `applicationShouldHandleReopen` 在"关窗即退出"下是否会实际被调用 | 决定 1a/1c 是否需要补该回调 |
| `UNUserNotificationCenter` 在非沙盒（`app-sandbox=false`）签名下的行为 | 决定 `PostNotifications` 分支是否纳入 2a 首版 |
