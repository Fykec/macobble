# 只支持 macOS 的减仓方案

目标：把仓库收敛成 **macOS 单一产品**，删掉 Android / iOS 平台代码与构建链路，为 macOS app 后续独立发展做准备。

## 一、已定决策

| # | 决策 | 结论 | 理由 |
|---|---|---|---|
| 1 | Ring / Index AI（`experimental`、`libindex`） | **删除** | macOS 构建从未包含 `experimental`（`ringMain` 只在 Android/iOS 挂载），保留等于养 7.1 万行永不构建的代码 |
| 2 | Firebase / 云功能 | **删除** | macOS 上 Firebase 全部由 `macos-stubs` 空实现替代，云能力本就不存在 |
| 3 | 技术形态 | **保持 Kotlin/Native `macosArm64` 可执行文件** | kable + CoreBluetooth 已在 `appleMain` 跑通；迁 JVM/Compose Desktop 等于重写 BLE 层 |
| 4 | `libpebble3` 与上游 `libpebblecommon` 的镜像关系 | **解除** | 本仓自管，后续不再同步上游，避免改动持续冲突 |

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
| **P3** | 各模块删 `android {}`、`iosArm64()`、`iosSimulatorArm64()`，只留 `macosArm64()`；KSP 只留 macos；移除 AGP 全家插件、google-services、crashlytics、cocoapods 插件；删 Android/iOS 专属依赖 | `bundleApp` 成功，配置阶段无 Android/iOS 任务 |
| **P4** | 删 `*/src/androidMain`、`*/src/iosMain`、`*/src/androidHostTest`、`*/src/iosTest`、`composeApp/src/ringMain`；删 `appleMain` 中 `*.ios.kt`；按编译错误补齐 macOS `actual`；删 Android/iOS 入口类 | `bundleApp` 成功 + 启动冒烟 |
| **P5** | 删 `experimental`、`libindex`，以及 `composeApp` / `pebble` / `util` 中指向它们的 macOS 空实现与引用 | `bundleApp` 成功，UI 无 Ring 入口 |
| **P6** | `macos-stubs` 与 Firebase/云栈代码随决策 2 删除；`MACOS_STUBBED_MODULES` 依赖替换机制移除 | `bundleApp` 成功 |
| **P7** | 测试迁移：`androidHostTest` 30 个文件迁到 `macosTest` 或仅测试用的 `jvm()` 目标；`androidDeviceTest` 随 P5 删除 | 测试全绿，用例数不少于迁移前 |
| **P8** | CI 只留 macOS job；文档重写（`README.md`、`CLAUDE.md`、`docs/`）；`scripts/release_macos.py` 清理 JDK / Podfile 残留 | CI 绿，文档命令可执行 |

预计 12 个工作日（决策全按上表）。

## 四、风险

1. **`appleMain` 语义漂移**：删掉 iOS 后它名义上成为“macOS 共享层”，但内部仍按 iOS 语义编写（权限、通知、音频会话）。P4 之后应重命名为 `darwinMain` 或并入 `macosMain`。
2. **测试空窗**：`macosTest` 当前为 0 个文件，删除 Android 后 30 个 host 测试失去运行环境。P7 未完成前，平台测试覆盖为 0。
3. **`expect`/`actual` 补齐量**：共 190 处（`libpebble3` 55、`pebble` 37、`util` 32、`cactus` 32、`composeApp` 29、`libindex` 5）。多数可从现有 `androidMain` / `iosMain` 实现改写。
4. **不可逆的产品删除**：`experimental`（Ring 录音 + Agent）与云栈代码只能在 git 历史中找回。建议在合入前打 tag `pre-macos-only`。

## 五、执行记录

- P0 / P1 / P2 已在本分支落地，详见对应 commit。
- 未执行：P3 起的平台收窄与源码删除。
