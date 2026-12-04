# 只支持 macOS 的减仓方案

目标：把仓库收敛成 **macOS 单一产品**，删掉 Android / iOS 平台代码与构建链路，为 macOS app 后续独立发展做准备。

## 一、已定决策

| # | 决策 | 结论 | 理由 |
|---|---|---|---|
| 1 | Ring / Index AI（`experimental`、`libindex`） | **删除** | macOS 构建从未包含 `experimental`（`ringMain` 只在 Android/iOS 挂载），保留等于养 7.1 万行永不构建的代码 |
| 2 | Firebase / 云功能 | **删除** | macOS 上 Firebase 全部由 `macos-stubs` 空实现替代，云能力本就不存在 |
| 3 | 技术形态 | **保持 Kotlin/Native `macosArm64` 可执行文件** | kable + CoreBluetooth 已在 `appleMain` 跑通；迁 JVM/Compose Desktop 等于重写 BLE 层 |
| 4 | `libpebble3` 与上游 `libpebblecommon` 的镜像关系 | **保留**：本模块不删改 Android/iOS 代码，保持与上游对齐，后续可能向上游提交 PR | 本仓其余部分可自由收窄；`libpebble3` 一律不动 |

### 硬约束：`:libpebble3` 例外

`libpebble3` 继续保留 `android { }`、`iosArm64()`、`iosSimulatorArm64()`、`macosArm64()` 全部目标、全部平台源码，以及它自己的 Room / KSP / 依赖配置。后续阶段的操作必须避开它：

- P3 的目标收窄、插件移除、依赖清理：**不作用于 `libpebble3`**
- P4 的平台源码删除：**不删 `libpebble3/src/{androidMain,iosMain,appleMain}`**
- 对 `libpebble3` 的任何改动都应该先问「上游能不能接受」，否则不改
- 副作用：Gradle 仍需 Android SDK 来配置 `libpebble3` 的 android 目标（与现状一致）

## 二、现状基线

| 类别 | 规模 |
|---|---|
| `androidMain` | 219 文件 / 20,292 行（全删） |
| `iosMain` | 86 文件 / 7,468 行（全删） |
| `appleMain` | 101 文件 / 5,067 行（**iOS / macOS 共享**，只删 6 个 `*.ios.kt`） |
| `macosMain` | 51 文件 / 1,662 行（保留） |
| `experimental` | 71,386 行（整体删除） |
| `libindex` | 2,427 行（整体删除） |
| 根 `src/` | 4 文件，未被任何模块引用（死代码） |
| 平台测试 | `commonTest` 246、`androidHostTest` 30、`androidDeviceTest` 14、`iosTest` 3、`macosTest` 0 |
| 模块数 | 18 → 目标约 9 |

## 三、阶段与门禁

每阶段单独提交，门禁不通过不进入下一阶段。基线门禁命令：

```
mise exec java@zulu-21 -- ./gradlew :macosApp:bundleApp
```

| 阶段 | 内容 | 门禁 |
|---|---|---|
| **P0** | 建分支 `macos-only`，确认基线 `bundleApp` 通过 | `bundleApp` 成功 |
| **P1** | 删根 `src/`、`fastlane/`（零引用死代码） | `bundleApp` 成功 |
| **P2** | 删 `iosApp/`；删 `composeApp`、`experimental` 的 `cocoapods {}`、pod 相关 hack 任务、iOS 目标的 grpc/swift 链接参数；删根构建里 `PodInstallLock`、`PodGenTask` 改写、EmbedAndSign 禁用；删 `.github/workflows/release.yml`（XCFramework/SwiftPM/maven 发布） | `bundleApp` 成功且 `--dry-run` 中无 pod/cinterop 任务 |
| **P3** | 各模块（**`libpebble3` 除外**）删 `android {}`、`iosArm64()`、`iosSimulatorArm64()`，只留 `macosArm64()`；KSP 只留 macos；移除本仓自用模块的 AGP / google-services / crashlytics 插件；删本仓自用模块的 Android/iOS 专属依赖（`libpebble3` 的依赖保留） | `bundleApp` 成功，配置阶段无 Android/iOS 任务（`libpebble3` 除外） |
| **P4** | 删本仓自用模块的 `*/src/androidMain`、`*/src/iosMain`、`*/src/androidHostTest`、`*/src/iosTest`、`composeApp/src/ringMain`；**不删 `libpebble3` 的任何平台源码**；删 `appleMain` 中 `*.ios.kt`（`libpebble3` 的除外）；按编译错误补齐 macOS `actual`；删 Android/iOS 入口类 | `bundleApp` 成功 + 启动冒烟 |
| **P5** | 删 `experimental`、`libindex`，以及 `composeApp` / `pebble` / `util` 中指向它们的 macOS 空实现与引用 | `bundleApp` 成功，UI 无 Ring 入口 |
| **P6** | `macos-stubs` 与 Firebase/云栈代码随决策 2 删除；`MACOS_STUBBED_MODULES` 依赖替换机制移除 | `bundleApp` 成功 |
| **P7** | 测试迁移：`androidHostTest` 30 个文件迁到 `macosTest` 或仅测试用的 `jvm()` 目标；`androidDeviceTest` 随 P5 删除 | 测试全绿，用例数不少于迁移前 |
| **P8** | CI 只留 macOS job；文档重写（`README.md`、`CLAUDE.md`、`docs/`）；`scripts/release_macos.py` 清理 JDK / Podfile 残留 | CI 绿，文档命令可执行 |

预计 12 个工作日（决策全按上表）。

## 四、风险

1. **`appleMain` 语义漂移**：删掉 iOS 后它名义上成为“macOS 共享层”，但内部仍按 iOS 语义编写（权限、通知、音频会话）。P4 之后应重命名为 `darwinMain` 或并入 `macosMain`。
2. **测试空窗**：`macosTest` 当前为 0 个文件，删除 Android 后 30 个 host 测试失去运行环境。P7 未完成前，平台测试覆盖为 0。
3. **`expect`/`actual` 补齐量**：共 190 处（`libpebble3` 55、`pebble` 37、`util` 32、`cactus` 32、`composeApp` 29、`libindex` 5）。多数可从现有 `androidMain` / `iosMain` 实现改写。
4. **不可逆的产品删除**：`experimental`（Ring 录音 + Agent）与云栈代码只能在 git 历史中找回。建议在合入前打 tag `pre-macos-only`（已打）。
5. **`libpebble3` 的双重身份**：它既是 macOS 构建的实际依赖，又要保持上游对齐。任何为了 macOS-only 必要而必须改它的情况，都要先评估上游接受度，否则只能在本仓新增适配层绕过。

## 五、执行记录（截至写入本文档时）

分支：**`main`**（由 `macos-only` 改名而来，`master` 保留为旧线）。

### 已落地

| 阶段 | 内容 |
|---|---|
| P0 | 打 tag `pre-macos-only`，建立工作分支 |
| P1 | 删根 `src/`（未参与编译的孤儿）、`fastlane/` |
| P2 | 删 `iosApp/`；删 `composeApp` / `experimental` 的 `cocoapods {}`、pod hack 任务、iOS 目标的 grpc/swift 链接参数；删根构建的 `PodInstallLock`、`PodGenTask` 改写、EmbedAndSign 禁用；`release.yml` 先删后按用户要求恢复 |
| P3 | `cactus` / `resampler` / `mcp` / `index-ai` / `libindex` / `util` / `pebble` / `composeApp` 收窄为 `macosArm64`（`mcp`、`index-ai` 保留 `jvm()` 供测试）；删 `androidApp`、`cactus-native`、`experimental`、`toolschemaannotations`、`toolschemagen` |
| P4 | 删本仓自用模块的 `androidMain` / `iosMain` / `androidHostTest` / `iosTest` / `ringMain`；`libpebble3` 的平台源码与构建配置完整保留 |
| P5 | 删 `libindex` + `index-ai`、Ring/Index 全部 UI 与路由（`WatchHomeNavTab.Index`、`PebbleNavBarRoutes.IndexRoute`、`RingItem`/`RingMenu`、Ring 深链与空实现）、`CompanionDevice` 的 4 个 Index overload |
| P6（部分） | 删 `FirestoreKnownWatchesSync`、`PermissionSettingsSync`、`PermissionDecisionSync`、`UserConfigDao`、`EnableExperimentalDevices`；删 BugReport 子系统（`BugApi`/`BugReports*`/3 个 QA 路由/预览与设置入口，含 push 的 `atlas_message` 分支）；删 Memfault 上传链路（保留 `serialForMemfault`） |
| P7 | `macosArm64Test` 可运行，876 个用例通过；修复 4 处平台依赖：`NSLocale` 语言标签、K/N Debug 下的性能断言、`@Composable` 在测试中的调用、K/N 测试名不允许逗号；libpebble3 的 2 个测试夹具改为平台无关（`DataBuffer.array()` 语义差异） |
| P8 | `README.md` / `CLAUDE.md` 重写为 macOS-only；`scripts/release_macos.py` 的 `DEFAULT_BRANCH` 改为 `main`；CI 只留 macOS job |

### 效果

| 指标 | 起点 | 现在 |
|---|---|---|
| 模块数 | 18 | 11 |
| Kotlin 总行数 | ~230k | ~106k |
| `composeApp` | 11.7k | 5.8k |
| `util` | 13.0k | 9.7k |
| 平台源码目录 | androidMain 219 文件 / iosMain 86 文件 | 0 / 0（`libpebble3` 除外） |

### 未完成（按用户决定暂停）

Firebase 仍有 31 个文件引用，剩三块彼此耦合的改造：

1. **Auth**：`FirebaseAuth.kt`、`util/auth/*`、`SignInButton`（320 行）、`composeApp/auth/*`、onboarding 的 SignIn 阶段；`PebbleAccountProvider` 的 token 被 14 个 HTTP 调用点使用。
2. **UsersDao + FirestoreLocker**：`UsersDao`（389 行）被 10 处注入；`FirestoreLockerEntry` 是 `AppstoreService.fetchAppStoreApps(entries: …)` 的参数类型，删除需改商店签名。
3. **Analytics**：`CoreAnalytics` / `AnalyticsBackend` / `AnalyticsIngest` / `AnalyticsHeartbeatQueue`；`AnalyticsBackend.kt` 里的 `PROP_FIREBASE_UID`/`setUser` 被 auth 与 users 使用，必须最后删。

最后一步才是构建清理：`macos-stubs` 的 firebase 桩（672 行）、`MACOS_STUBBED_MODULES` 的 4 条 firebase 条目、`firebase-*` 依赖与版本目录条目。

### 已知限制

- 仓库已收敛为**单分支 `main`**：本地与远端的 `master` 已删除，GitHub 默认分支改为 `main`。指向 `master` 的旧链接会失效，历史仍可经 `pre-macos-only` tag 追溯。
- `libpebble3` 的两处测试夹具修改是唯一对其的改动，属于上游可接受的测试可移植性修复。
- 本机 Maven Central 返回 403，靠用户级 Gradle init 脚本指向 Google 镜像；仓库文件未改。
- `appstore-api.rebble.com` 偶发 TLS 连不通，此时应用页不显示商店区块（日志 `Error loading app store home`），与本仓代码无关。
