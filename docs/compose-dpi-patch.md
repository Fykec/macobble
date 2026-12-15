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

`scripts/patches/compose-window-dpi.patch`（+35 行，只碰上面这一个文件）：

- 在 `init` 里、`skiaLayer.attachTo(view)` 之后注册
  `NSWindowDidChangeBackingPropertiesNotification` 观察者
- 回调里更新 `scene.density` 并 `skiaLayer.needRender()`（Skiko 自己也监听同一通知，
  回调顺序不保证，所以显式触发重绘）
- `dispose()` 里移除观察者

只改这一个文件，`Main.kt` 与所有 UI 代码不动。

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
- 门禁：`:macosApp:bundleApp` 与 `macosArm64Test` 绿

## 退出

- 临时回退：删 `~/.m2/repository/org/jetbrains/compose/ui/ui-macosarm64/1.13.0/`
  （或只删 `.klib`），`settings.gradle.kts` 的 `exclusiveContent` 自动不生效，回到官方 klib
- 正式退出：上游修复发布后，把 `gradle/libs.versions.toml` 的 `compose-multiplatform`
  升级到修复版，删除 `scripts/patches/`、`scripts/build_compose_dpi_patch.sh`、
  `settings.gradle.kts` 的 `exclusiveContent` 块和本文件，重跑上面的验证
