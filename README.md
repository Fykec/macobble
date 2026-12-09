# Pebble App (macOS)

English | [简体中文](README.zh-CN.md)

This is a macOS-only fork of the official Pebble app source. It builds a single product: the Pebble
app for macOS, as a Kotlin/Native executable around the shared Compose Multiplatform UI. Android and
iOS builds, the Pebble Index 01 ring support and the cloud (Firebase) integration have been removed
from this tree; see `docs/macos-only-plan.md` for what was removed and why.

The default branch is **`main`**. Releases are cut from `main` and tagged `v<major>.<minor>.<patch>`.

# Architecture

**New to Pebble?** A Pebble watch runs its own firmware and its own apps/watchfaces, but has no
internet connection of its own. This app is the watch's companion and gateway to the world: it holds
a persistent Bluetooth connection (BLE, or Bluetooth Classic on older watches) to relay
notifications, sync data (time, weather, calendar, contacts, health), install watchapps, and proxy
network requests on the watch's behalf. Much of the app's job is to be a reliable background
connector that stays connected and answers the watch quickly.

The codebase is **Kotlin Multiplatform + Compose Multiplatform** with a single target
(`macosArm64`). Almost everything lives in `commonMain`; platform pieces sit behind
`expect`/`actual` interfaces. `macosApp` is a small Kotlin/Native executable that assembles
`Pebble.app` around the shared Compose UI.

Watch communication lives in `libpebble3` and follows a few core concepts:

- **Pebble Protocol** — a binary, endpoint-based message protocol spoken over the Bluetooth
  connection. Packet definitions live in `libpebble3` under `io/rebble/libpebblecommon/packets/`.
- **Services & endpoint managers** — both scoped to a single watch connection. Services translate raw
  protocol messages into typed APIs for the rest of the app; endpoint managers handle the more
  complex stateful flows on top of them.
- **BlobDB** — the watch keeps small key-value databases (notifications, timeline pins, installed
  apps, contacts, …). The app keeps the canonical copy of each record in a Room database and
  reconciles with the watch over the protocol (mostly app → watch, with some watch-originated
  writebacks). The `blobannotations` + `blobdbgen` modules generate the serialization/sync plumbing
  via KSP.
- **PebbleKit JS** — watchapps can include a JavaScript component that runs on the *Mac*, inside this
  app (`js/`), giving watchapps network access and configuration UIs.

Module map:

| Module | What it is |
|---|---|
| `macosApp` | Application shell: Kotlin/Native executable, `Info.plist`, and the `bundleApp` task that assembles `Pebble.app` |
| `composeApp` | Shared Compose UI, navigation, DI wiring (Koin), entry point |
| `pebble` | Pebble features and screens above the library layer |
| `libpebble3` | BLE transport, protocol, services, endpoint managers, BlobDB sync. Kept aligned with the upstream `libpebblecommon` repo |
| `util` | Shared utilities: logging, storage, API clients, transcription support |
| `mcp` | MCP (Model Context Protocol) client/tool integration |
| `cactus`, `resampler` | Audio/ML support: on-device model inference and audio resampling |
| `blobannotations`, `blobdbgen` | KSP annotations + code generator for BlobDB records |
| `macos-stubs` | No-op implementations of libraries that publish no macOS artifacts (health, notifier, webview, geocoder, haversine), so the shared code links for macOS |

Stack at a glance: Koin (DI), Ktor (HTTP), Room (storage), Kermit (logging), coroutines/Flow
throughout.

# Prerequisites

1. **Java 17+** for Gradle (21 works).
2. **Xcode command line tools** (`xcode-select --install`), which provide the macOS SDK and the
   toolchain Kotlin/Native links against.

No Android SDK, CocoaPods or `google-services.json` is needed.

# Build and Run

```bash
# Compile only (a quick check while iterating)
./gradlew :macosApp:compileKotlinMacosArm64

# Run the unit tests for the single target
./gradlew macosArm64Test

# Link the binary and assemble Pebble.app (ad-hoc signed)
./gradlew :macosApp:bundleApp

# Launch it
open macosApp/build/macosApp/Pebble.app

# Or build and install it into /Applications in one step
scripts/install_macos_app.sh
```

`bundleApp` copies everything the app reads out of its own bundle: `Info.plist`, the icon,
localizations, the merged Compose resources, and the two scripts the PebbleKit JS runner loads from
`NSBundle` (`JSTimeout.js` and `startup.js`) — a missing script there is what makes watchapp
companion apps fail to start.

Versions come from `CFBundleShortVersionString` in `macosApp/src/macosMain/resources/Info.plist`, so
the target does not need a git tag to build.

# What works, and what it does not include

- **Works:** connecting a watch over BLE and Classic, notifications, sync (time, weather, calendar,
  health), installing watchapps and watchfaces from the store, watchapp config pages (embedded
  `WKWebView` in a sheet), permissions, settings, on-screen and file logging.
- **Not included:** the Pebble Index 01 ring and its recording/agent features, cloud accounts,
  cloud locker sync and in-app bug reporting — those lived in the removed Android/iOS-only modules or
  behind Firebase, which this build does not link.
- **Stubbed:** a few libraries that publish no macOS artifacts are replaced by `macos-stubs`.

# Releasing

One command builds, versions, tags and publishes from `main`. It refuses to start on a dirty tree,
and re-releasing the same version is blocked by the tag check:

```bash
scripts/release_macos.py 0.1.1            # build, commit the version bump, tag, push, publish
scripts/release_macos.py 0.1.1 --dry-run  # stop once the DMG is built, for inspection
```

The script sets `CFBundleShortVersionString`/`CFBundleVersion` from the version you pass, builds
`Pebble.app`, ad-hoc signs it, packs `Pebble-<version>-macos-arm64.dmg`, renders
`macosApp/release-notes.md`, then commits, tags `v<version>`, pushes and uploads the DMG to the GitHub
release. `--no-upload` stops after the push; `--dry-run` keeps the DMG and notes in
`macosApp/build/release/`.

Requirements: Java 17+, Xcode command line tools, and `gh auth login` with `repo` scope (only needed
when uploading) — the repo is taken from `origin`. Nothing is notarized, so releases are ad-hoc
signed and the notes tell testers how to get past Gatekeeper.

# Debugging

- Log file (always written): `~/Library/Logs/CoreApp/macos.log`. `latest.log` in the same directory
  holds the current session.
- On-screen log overlay: `Settings → Debug → Show debug log panel` (off by default).
- Verbose connection logging (e.g. per-packet PPoG traces): `Settings → Diagnostics`.
- Crashes are written to `~/Library/Logs/DiagnosticReports/`, but those reports do not contain the
  Kotlin exception. To see it, run the binary from a terminal so stderr is captured:

  ```bash
  macosApp/build/macosApp/Pebble.app/Contents/MacOS/Pebble
  ```

- The app store home row needs `appstore-api.rebble.com`; when that host is unreachable over TLS the
  page silently renders without the store sections and logs
  `AppstoreService: Error loading app store home`.

# Naming your project

In order to honour the Pebble trademark, you may not use "Pebble" in the name of your app, product or
service, except in a referential manner. For example, "Awesome App for Pebble" is acceptable, but
"Pebble Awesome" is not.

# Contributing

Pebble employs several (extremely busy) full time developers to work on this app. If you'd like to
contribute, we welcome PRs but caution you that it may take us some time before we can review your
PR. Please be patient with us :)

For this fork, treat `main` as the source of truth and keep `libpebble3` changes upstream-friendly:
that module is mirrored from a standalone repository and fixes there are meant to be contributed back.

# Reporting bugs

The in-app bug report feature has been removed from this tree. Attach
`~/Library/Logs/CoreApp/macos.log` to a GitHub issue instead.

# Development Guidelines

(We don't follow all of these everywhere, yet, and need to document a lot more..)

- Use `optIn` in `build.gradle.kts` rather than individual source files.
- Only use injected coroutine scopes: either LibPebbleCoroutineScope (instead of GlobalScope) or
  ConnectionCoroutineScope (scoped per-connection).

Connection:
- Services are scoped to the connection. Their main job is to translate raw pebble protocol messages
  to something readable by the rest of the app.
- Endpoint managers are also scoped to the connection, and manage complex state around services.

# Copyright and Licensing

See https://ericmigi.notion.site/Core-Devices-Software-Licensing-1c0fbb55ea8480f88d27ccf20fcb84a8

Copyright 2026 Core Devices LLC

This software is dual-licensed by Core Devices LLC. It can be used either:

(1) for free under the terms of the GNU GPLv3; OR

(2) under the terms of a paid-for Core Devices Commercial License agreement between you and Core
Devices (the terms of which may vary depending on what you and Core Devices have agreed to).

Unless required by applicable law or agreed to in writing, software distributed under the Licenses is
distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
implied. See the Licenses for the specific language governing permissions and limitations under the
Licenses.

Additional Permissions For Submission to Apple App Store: Provided that you are otherwise in
compliance with the GPLv3 for each covered work you convey (including without limitation making the
Corresponding Source available in compliance with Section 6 of the GPLv3), Core Devices also grants
you the additional permission to convey through the Apple App Store non-source executable versions of
the Program as incorporated into each applicable covered work as Executable Versions only under the
Mozilla Public License version 2.0 (https://www.mozilla.org/en-US/MPL/2.0/).
