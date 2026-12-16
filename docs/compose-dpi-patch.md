# Compose Multiplatform 跨屏缩放修复（local patch）

## 现象

应用窗口在不同缩放比的显示器之间移动时，内容会突然很小或很大：

- 1x 主屏 → 2x Retina 屏：内容缩小约一半（表盘卡片从每行 6 张变成 11 张）
- 反方向：内容放大一倍
- 同一屏内点「设置」等标签无响应（输入坐标同样错位）
- 往返移动可逆，重启后以启动时所在屏为准

## 根因

`compose-multiplatform-core v1.13.0` 的
`compose/ui/ui/src/macosMain/kotlin/androidx/compose/ui/window/ComposeWindow.macos.kt`：

- `init` 里 `scene.density = Density(window.backingScaleFactor.toFloat())` 只采样一次
- 从来不监听 `NSWindowDidChangeBackingPropertiesNotification`
- Skiko 的 `SkiaLayer.contentScale` 每次动态读 `backingScaleFactor`，`onRender` 收到的是
  物理像素尺寸（points × 当前 scale）

于是布局空间 = `points × 当前 scale / 启动 scale`：内容大小随屏幕翻转。同一个 `scene.density`
还用于 `onMouseEvent` 的坐标换算，所以点击也会偏。上游
`v1.13.10-alpha01+dev5266` 仍未修复；`compose-multiplatform` 历史上修过同类问题
（#990 / #1193 → PR #516 / #72），所以这属于原生窗口层漏接的通知。

## 修复

`scripts/patches/compose-window-dpi.patch`（只碰上面这一个文件）：

- `onRender` 开头：先算出稳定的 `backingScaleFactor`，同步 `scene.density`（带 0.01
  容差，不一致才写），再设 `scene.size`，然后 `scene.render()`。这样同一帧的
  `measureAndLayout()` + `draw()` 用的是同一份 density 和 size，跨屏第一帧就到位。
  密度变化时额外调 `Snapshot.sendApplyNotifications()`：`LayoutNode.density` 是在重组
  时由 `LocalDensity` 写入的，只改 `scene.density` 而不发通知，当帧的 `measureAndLayout`
  仍按旧 density 布局，第一帧会错。
- **scale 稳定化**：AppKit 跨屏时 `backingScaleFactor` 可能短暂抖动（例如 2→1→2，持续
  1~2 帧），但 Skiko 的 Metal drawable 已按这个瞬时值 resize；直接拿它改 density 会让整页
  缩放一帧，表现为「闪一下」。所以只有当同一个 scale 连续两帧读到相同值才采纳；例外是
  本帧 drawable 像素宽度变了（真正的跨屏）——这种情况必须立刻跟随新 scale，否则 pixels 与
  density 不匹配又会出错帧。诊断日志确认跨屏时 drawable 尺寸与 scale 严格同步变化，
  这条快速路径保证真实切换不被稳定化延迟。
- 在 `init` 里、`skiaLayer.attachTo(view)` 之后注册
  `NSWindowDidChangeBackingPropertiesNotification` 观察者：回调里只做
  `skiaLayer.needRender()`（density 同步已由 `onRender` 负责），保证通知到达时至少
  调度一帧。
- `dispose()` 里移除观察者。

只改这一个文件，`Main.kt` 与所有 UI 代码不动。

这是**帧级**修复：在 Compose 层保证「每帧进入 `scene.render()` 时 size 与 density 一致」，
覆盖所有触发路径（Skiko 自己的通知观察者、窗口 resize、手动 needRender）。结构性根因在
Skiko（`SkiaLayer` 改了 `contentsScale`/`drawableSize` 但不通知 Compose 层），上游若在
`SkiaLayer` 暴露 `contentScale` 变化回调、或让 CMP 的 `scene.density` 直接读
`skiaLayer.contentScale`，这个补丁即可撤掉。

### 为什么不能只在通知回调里改 density（会抖动）

Skiko 的 `SkiaLayer` 自己也在 `attachTo` 时注册了同一个通知的观察者，而且**注册早于
我们的**，所以通知到达时它先执行：同步 Metal layer 的 `contentsScale`/`drawableSize`，并
`renderImmediately()` → `onRender(canvas, 新像素尺寸, ...)` 用的是**新的像素尺寸**，而那时
`scene.density` 还是旧值 → 这一帧按「新尺寸 + 旧 density」布局（内容突然变小/变大）；之后
我们的观察者才把 density 改对、`needRender()` 再画一帧（画布还没 resize 时又是另一姿态）。
连续截屏能看到跨屏瞬间有 2~4 帧异常：一次内容放大 2 倍、一次内容被压缩得很小，然后才稳定。
这就是「切换显示屏时页面内列表会抖动」。

把 density 同步移到 `onRender` 里（在任何渲染前）就消除了这个中间态：无论谁触发的
`onRender`，进入 `scene.render()` 时 size 与 density 总是一致。

## 构建与使用

```sh
scripts/build_compose_dpi_patch.sh
```

脚本做这些事：

1. 取 `compose-multiplatform-core v1.13.0` 源码（`CMP_SOURCE_URL` 可覆盖，国内可用 gh-proxy）
2. 打 patch
3. 去掉 `buildSrc/shared.gradle` 的 `-Werror`（Kotlin 2.4.20 对 `properties` 访问器报弃用警告）
4. 用带镜像的 init 脚本跑
   `./gradlew :mpp:publishComposeJbToMavenLocal -Pcompose.platforms=macosarm64 -Pjetbrains.publication.version.COMPOSE=1.13.0 -Pjetbrains.publication.libraries=COMPOSE`
5. 把 `org.jetbrains.compose.ui:ui-macosarm64:1.13.0`（klib + module + pom）放进
   `~/.m2/repository`（若 `~/.m2/settings.xml` 改了 localRepository 则复制过去）

`settings.gradle.kts` 的 `dependencyResolutionManagement` 里有一段 `exclusiveContent`，
只在本地存在 `ui-macosarm64-1.13.0.klib` 时启用，把**这一个模块**路由到本地仓库，
其余模块照常走远程。`local.properties` 的 `compose.patch.repo` 可覆盖本地仓库路径。

关键约束（脚本已处理，手动复现时注意）：

| 约束 | 说明 |
|---|---|
| 版本号 | CMP 的 verify 任务要求合法 release phase，`1.13.0-dpi1` 会报 `unexpected release phase`，所以与官方同号 1.13.0 |
| Gradle | wrapper 要求 9.5.0；9.6.x 移除了 AGP 依赖的内部 API |
| native 包 | 需要 `~/.konan/kotlin-native-prebuilt-macos-aarch64-2.4.20`（≈290MB）；下载慢时可从 Maven 镜像预取 |
| 仓库 | `cache-redirector.jetbrains.com` 在部分网络下极慢，脚本用 init 脚本重定向到 Google 镜像/阿里云 |

## 验证

本机双屏（1x Q2490W1 2560×1440 主屏 + 2x Retina 1728×1117）：

- 1x → 2x → 1x 往返，截图按 points 归一化后字号、卡片数一致（修复前 6 → 11 张）
- 2x 屏点击底部「设置」tab 能切到 Settings 页（修复前无响应）
- 2x 屏最小化/恢复后仍是 2x 像素（2576×1732）
- 跨屏连拍对比（`screencapture -l` 连续抓帧）+ 帧级日志：早期版本 `init` 只采样一次
  density，跨屏第一帧是「整页放大 2 倍」的错帧；把同步放进 `onRender` 并补
  `sendApplyNotifications()` 后，第 1 帧起就是正确的 2x 布局
- 帧级日志（`backingScaleFactor` / drawable 像素 / density 逐帧记录）确认：跨屏瞬间 drawable
  尺寸与 scale 同步变化、之后稳定；旧值回跳只是单帧毛刺。稳定化据此忽略无 resize 的瞬时
  回跳，同时保留 resize 时的立即跟随。诊断代码已移除，不进 patch
- 门禁：`:macosApp:bundleApp` 与 `macosArm64Test` 绿

## 交互

- 跨屏后窗口的 points 尺寸不变，所以 `.dp` 单位下的布局（卡片尺寸、字号、间距）不变；
  但网格列数按宽度（points）自动重排，这是 `GridCells.FixedSize` / `Adaptive` 的正常行为，
  不是抖动。用户能感知到的「抖动」来自上面说的中间帧，已修。
- **滚动位置保持**：`LazyListState`/`LazyGridState` 的滚动偏移是以**像素**存的
  （`firstVisibleItemScrollOffset`）。跨屏后 dp 尺寸不变而密度变了，同一像素偏移在新密度
  下对应不同的 dp 位置 → 列表内容会被「顶走」一段（实测 30–80dp）。修法在
  `pebble/.../ui/DensityAwareLazyState.kt`：`rememberDensityAwareLazyListState()` /
  `rememberDensityAwareLazyGridState()` 在**组合期**（不是 `LaunchedEffect`，那样会晚一帧）
  检测 `LocalDensity` 变化，用 `state.requestScrollToItem(index, offset * newDensity / oldDensity)`
  同步换算（`requestScrollToItem` 是同步 API，下次测量前生效）。各页面原来的
  `rememberLazyListState()` / `rememberLazyGridState()` 已替换；`LockerScreen` 里 ViewModel
  持有的 3 个 state 用 `PreserveScrollOffsetOnDensityChange(state)` 在外层挂载。

## 退出

- 临时回退：删 `~/.m2/repository/org/jetbrains/compose/ui/ui-macosarm64/1.13.0/`
  （或只删 `.klib`），`settings.gradle.kts` 的 `exclusiveContent` 自动不生效，回到官方 klib
- 正式退出：上游修复发布后，把 `gradle/libs.versions.toml` 的 `compose-multiplatform`
  升级到修复版，删除 `scripts/patches/`、`scripts/build_compose_dpi_patch.sh`、
  `settings.gradle.kts` 的 `exclusiveContent` 块和本文件，重跑上面的验证
