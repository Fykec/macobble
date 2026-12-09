# Pebble 应用（macOS）

简体中文 | [English](README.md)

这是官方 Pebble 应用源码的 **macOS 专用分支**，只构建一个产品：以 Kotlin/Native 可执行文件
包裹共享 Compose Multiplatform UI 的 macOS 版 Pebble 应用。Android 与 iOS 构建、Pebble Index 01
戒指支持以及 Firebase 云能力均已从本仓库移除；移除内容与原因见
[`docs/macos-only-plan.md`](docs/macos-only-plan.md)。

默认分支为 **`main`**。发版从 `main` 切出，tag 形如 `v<major>.<minor>.<patch>`。

# 架构

**第一次接触 Pebble？** Pebble 手表运行自己的固件与应用/表盘，本身没有联网能力。本应用是手表的
伴侣与网关：维持一条常驻蓝牙连接（BLE，老款手表用蓝牙经典），转发通知、同步数据（时间、天气、
日历、联系人、健康）、安装应用，并代替手表发起网络请求。应用的大部分工作是做一个可靠的连接器，
保持连接并快速响应手表。

代码库是 **Kotlin Multiplatform + Compose Multiplatform**，只有一个目标平台（`macosArm64`）。
绝大部分代码位于 `commonMain`；平台相关部分通过 `expect`/`actual` 隔离。`macosApp` 是一个小的
Kotlin/Native 可执行文件，围绕共享 Compose UI 组装成 `Pebble.app`。

与手表的通信位于 `libpebble3`，核心概念：

- **Pebble 协议** —— 基于 endpoint 的二进制消息协议，跑在蓝牙连接上。包定义在 `libpebble3` 的
  `io/rebble/libpebblecommon/packets/`。
- **服务与 endpoint manager** —— 都限定在单条手表连接内。服务把原始协议消息翻译成类型化 API；
  endpoint manager 在其上处理更复杂的状态机流程。
- **BlobDB** —— 手表维护若干小型键值库（通知、时间线、已安装应用、联系人……）。应用在 Room 中
  保存每条记录的权威副本，并通过协议与手表对账（主要是应用 → 手表，少量手表发起回写）。
  `blobannotations` + `blobdbgen` 通过 KSP 生成序列化与同步代码。
- **PebbleKit JS** —— 表盘/应用可以带一段 JavaScript，在本机的应用内运行（`js/`），为手表应用
  提供网络访问与配置界面。

模块一览：

| 模块 | 说明 |
|---|---|
| `macosApp` | 应用外壳：Kotlin/Native 可执行文件、`Info.plist`，以及组装 `Pebble.app` 的 `bundleApp` 任务 |
| `composeApp` | 共享 Compose UI、导航、Koin 依赖注入、入口点 |
| `pebble` | 位于库层之上的 Pebble 功能与界面 |
| `libpebble3` | BLE 传输、协议、服务、endpoint manager、BlobDB 同步。与上游 `libpebblecommon` 仓库保持对齐 |
| `util` | 共享工具：日志、存储、API 客户端、转写支持 |
| `mcp` | MCP（Model Context Protocol）客户端/工具集成 |
| `cactus`、`resampler` | 音频/机器学习支持：端侧模型推理与音频重采样 |
| `blobannotations`、`blobdbgen` | BlobDB 记录的 KSP 注解与代码生成器 |
| `macos-stubs` | 对没有发布 macOS 产物的库（健康、通知、WebView、地理编码、haversine）提供空实现，让共享代码能在 macOS 链接 |

技术栈：Koin（依赖注入）、Ktor（HTTP）、Room（存储）、Kermit（日志）、协程与 Flow。

# 环境要求

1. **Java 17+** 用于 Gradle（21 也可以）。
2. **Xcode 命令行工具**（`xcode-select --install`），提供 macOS SDK 与 Kotlin/Native 链接所需的工具链。

不需要 Android SDK、CocoaPods 或 `google-services.json`。

# 构建与运行

```bash
# 只编译（迭代时的快速检查）
./gradlew :macosApp:compileKotlinMacosArm64

# 跑单元测试（单目标）
./gradlew macosArm64Test

# 链接二进制并组装 Pebble.app（adhoc 签名）
./gradlew :macosApp:bundleApp

# 启动
open macosApp/build/macosApp/Pebble.app

# 一步构建并安装到 /Applications
scripts/install_macos_app.sh
```

`bundleApp` 会把应用需要的全部资源拷进自身的 bundle：`Info.plist`、图标、本地化、合并后的 Compose
资源，以及 PebbleKit JS 运行器从 `NSBundle` 读取的两个脚本（`JSTimeout.js`、`startup.js`）——
少了这两个脚本，手表应用的配置页面就起不来。

版本来自 `macosApp/src/macosMain/resources/Info.plist` 的 `CFBundleShortVersionString`，因此该目标
不需要 git tag 就能构建。

# 能做什么、不含什么

- **可用**：通过 BLE 与经典蓝牙连接手表、通知、同步（时间、天气、日历、健康）、从商店安装表盘
  与应用、手表应用配置页（内嵌 `WKWebView` 以 sheet 呈现）、权限、设置、屏幕与文件日志。
- **不含**：Pebble Index 01 戒指及其录音/Agent 功能、云账号、云端 locker 同步、应用内 bug 上报
  —— 它们依赖已删除的 Android/iOS 专属模块或 Firebase，本构建不链接。
- **有空实现**：少数没有 macOS 产物的库由 `macos-stubs` 顶替。

# 发版

一条命令完成构建、写版本、打 tag 与发布（从 `main`）。工作区不干净时拒绝执行，重复版本会被 tag
检查拦住：

```bash
scripts/release_macos.py 0.1.1            # 构建、提交版本号、打 tag、推送、发布
scripts/release_macos.py 0.1.1 --dry-run  # 只生产 DMG，便于检查
```

脚本会按传入版本写入 `CFBundleShortVersionString`/`CFBundleVersion`，构建 `Pebble.app`、adhoc 签名、
打包 `Pebble-<version>-macos-arm64.dmg`、渲染 `macosApp/release-notes.md`，然后提交、打
`v<version>` tag、推送并上传 DMG 到 GitHub release。`--no-upload` 只到推送为止；`--dry-run` 把 DMG
与发布说明留在 `macosApp/build/release/`。

依赖：Java 17+、Xcode 命令行工具，以及有 `repo` 权限的 `gh auth login`（仅上传需要）——仓库名取自
`origin`。没有公证，发布为 adhoc 签名，发布说明里会告诉测试者如何绕过 Gatekeeper。

# 调试

- 日志文件（始终写入）：`~/Library/Logs/CoreApp/macos.log`；同目录的 `latest.log` 是当前会话。
- 应用内日志浮层：`设置 → 调试 → 显示调试日志面板`（默认关闭）。
- 更详细的连接日志（例如逐包 PPoG）：`设置 → 诊断`。
- 崩溃报告写入 `~/Library/Logs/DiagnosticReports/`，但不含 Kotlin 异常。要看异常，从终端直接运行
  二进制以便捕获 stderr：

  ```bash
  macosApp/build/macosApp/Pebble.app/Contents/MacOS/Pebble
  ```

- 应用商店首页依赖 `appstore-api.rebble.com`；该域名 TLS 不通时页面会静默省略商店区块，并记录
  `AppstoreService: Error loading app store home`。

# 命名

为尊重 Pebble 商标，你的应用、产品或服务名称不得包含 "Pebble"，引用式用法除外。例如
"Awesome App for Pebble" 可以，而 "Pebble Awesome" 不行。

# 贡献

Pebble 有多位（非常忙的）全职开发者在维护这个应用。欢迎 PR，但审核可能需要等待，请耐心 :)

对本分支而言，把 `main` 视为唯一事实来源，并保持 `libpebble3` 的改动对上游友好：该模块镜像自独立
仓库，对其修复应当回贡上游。

# 报告问题

本仓库已移除应用内 bug 上报功能。请在 GitHub issue 中附上
`~/Library/Logs/CoreApp/macos.log`。

# 开发约定

（我们尚未在所有地方遵循这些，也需要补充更多文档。）

- 在 `build.gradle.kts` 里用 `optIn`，而不是在每个源文件里加。
- 只使用注入的协程作用域：`LibPebbleCoroutineScope`（代替 `GlobalScope`）或
  `ConnectionCoroutineScope`（按连接）。

连接相关：
- 服务限定在连接内，职责是把原始 pebble 协议消息翻译成应用可读的内容。
- Endpoint manager 同样限定在连接内，负责围绕服务管理复杂状态。

# 版权与许可

见 https://ericmigi.notion.site/Core-Devices-Software-Licensing-1c0fbb55ea8480f88d27ccf20fcb84a8

Copyright 2026 Core Devices LLC

本软件由 Core Devices LLC 双许可，可选择：

(1) 按 GNU GPLv3 条款免费使用；或

(2) 按你与 Core Devices 签订的付费商业许可协议使用（条款依双方约定而变）。

除适用法律要求或书面约定外，本软件按"现状"分发，不附带任何形式的明示或默示担保，包括但不限于
适销性与特定用途适用性担保。具体条款与限制见许可协议。

App Store 提交附加许可：在你对每个传播的作品均遵守 GPLv3（包括按 GPLv3 第 6 条提供对应源码）的
前提下，Core Devices 额外允许你通过 Apple App Store 以可执行版本形式传播本程序，该可执行版本适用
Mozilla Public License 2.0（https://www.mozilla.org/en-US/MPL/2.0/）。
