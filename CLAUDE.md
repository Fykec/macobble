# CoreApp (macOS fork)

Kotlin Multiplatform / Compose Multiplatform app with a single target: **`macosArm64`**. The default
branch is **`main`**; releases are cut from it and tagged `v<major>.<minor>.<patch>`.

## Overview

- App supports Pebble/Core watches over BLE and Bluetooth Classic, exposing notifications, health
  data, watchfaces, watchapp installs and settings.
- Android and iOS builds, the Pebble Index 01 ring (`:experimental`), the Index AI modules
  (`:index-ai`, `:libindex`) and the Firebase cloud stack have been removed from this tree. See
  `docs/macos-only-plan.md` for the rationale and the execution record.

## Platform Rules

- **macOS only.** Write code in `commonMain`; keep platform code in `macosMain` (or `appleMain` when
  it is genuinely shared with libpebble3's own targets). If something cannot be done on macOS, say so
  instead of adding a platform shim.
- **`:libpebble3` is upstream-aligned.** It is mirrored from a standalone `libpebblecommon` repo and
  fixes there are meant to be contributed back, so keep changes to it minimal and
  upstream-friendly. Its Android/iOS targets and sources stay in place even though this app does not
  build them.
- **Cloud features are gone.** There is no sign-in, no Firestore sync, no analytics upload and no
  in-app bug reporting. Do not reintroduce a Firebase dependency for those.

## Repository layout

- `:macosApp` — application shell: Kotlin/Native executable, `Info.plist`, resources, and the
  `bundleApp` task that assembles `Pebble.app`.
- `:composeApp` — shared Compose UI, navigation, Koin DI, entry point.
- `:pebble` — Pebble features and screens above the library layer.
- `:libpebble3` — BLE transport, protocol, services, endpoint managers, BlobDB sync. Mirrored from a
  standalone repo; see the rule above.
- `:util` — shared utilities (logging, storage, API clients, transcription support).
- `:mcp` — MCP (Model Context Protocol) client/tool integration.
- `:cactus`, `:resampler` — audio/ML support modules.
- `:blobannotations`, `:blobdbgen` — KSP annotations + code generator for Pebble blobdb.
- `:macos-stubs` — no-op implementations of libraries that publish no macOS artifacts (health,
  notifier, webview, geocoder, haversine), substituted per macOS configuration in the root build.

The plugin API guide is on the developer site (`coredevices/sdk-docs`,
`source/_guides/plugins/preview.md`). Demo apps and plugins live in `coredevices/pebble-plugins`.

## General editing info

- Source layout per module follows standard KMP: `src/commonMain/kotlin`, `src/macosMain/kotlin`,
  plus `commonTest`. `src/appleMain` holds code shared by the Apple targets of `libpebble3`.
- Compose resources are generated under the package `coreapp.composeapp.generated.resources`.
- Versions come from `CFBundleShortVersionString` in `macosApp/src/macosMain/resources/Info.plist`;
  this target does not need a git tag to build.
- DI is Koin (`koin-core`, `koin-compose`, `koin-compose-viewmodel`); navigation uses
  `androidx.navigation.compose`; logging uses Kermit; HTTP is Ktor (Darwin engine).
- Some dependencies are internally developed and published. You can ask for their source to be
  included in the session if you need context, but don't go looking for it on the filesystem.

## Guidance

- Project follows DRY principles; attempt to use shared code and split out to platform-specific when
  required or more performant. The `util` module can hold reusable generic utilities, even if they are
  not reused yet.
- Changes should reuse existing code where possible and loosely follow clean coding principles; this
  is a big project which needs production-level maintainable code and good separation of concerns.
- Write tests for new logic, and consider test coverage when modifying existing code. Stick to unit
  tests where possible; `./gradlew macosArm64Test` runs them on the one target.

## Code Guidelines

### 1. Minimal fixes only — no scope creep

Make the smallest change that fixes the problem. Do not bundle extra "improvements," retry logic, or
defensive code alongside a root-cause fix. If a bug is a one-line fix, the PR should be a one-line
fix.

- **Bad:** Fixing a stale token bug + adding retry loops + adding token refresh in the UI layer.
- **Bad:** Fixing a dispatcher issue (`Dispatchers.IO` → `Dispatchers.Default`) + restructuring file
  writes to be async fire-and-forget.

### 2. Use existing abstractions at the correct scope — don't reinvent

Before writing new code, search for existing services, injectables, and utilities that already do
what you need. This codebase uses dependency injection extensively. When adding state, put it at the
correct DI scope — per-watch state belongs in per-watch services, not in singletons.

- **Bad:** Manually querying DAOs and iterating to find the right record. The injectable that tracks
  it already exists.
- **Bad:** Writing temp files for audio playback. In-memory data sources avoid temp file management.
- **Bad:** Putting per-watch state in `LibPebble3` (a singleton). It belongs in `SystemService`
  (per-watch).

### 3. Understand root causes before fixing

Do not apply brute-force workarounds to symptoms.

- **Bad:** Removing `LookaheadScope` to "fix" an animation; the real bug was a first-compose bounds
  change, and the "fix" made the UI blink.
- **Bad:** Setting `disableNextTransitionAnimation = true` by default, which disabled all page
  transitions.

### 4. Distinguish transient vs. deterministic failures

Do not mark deterministic failures as recoverable/retryable. If a model can't handle the input,
retrying won't change the outcome.

- **Rule:** Network errors = transient (retry). Model/processing errors = deterministic (fail
  permanently).

### 5. Never blur state boundaries for marginal performance

If the system defines clear states (transferring → complete), do not introduce async operations that
make work appear finished while writes are still in flight.

### 6. Use the existing permission-nag UI — don't add manual permission requests

The app already nags users about missing permissions. Don't add manual `requestPermission()` calls in
feature code — rely on the existing flow and handle the denied case gracefully.

### 7. Keep PRs single-purpose

Each PR should address one concern. Multi-concern PRs are harder to review and get closed as
"rewritten" when any part is wrong.

### 8. Include tests for new logic

Non-trivial new logic (parsers, encoders, state machines) must have unit tests.

### 9. Prefer simple architectures over clever ones

Keep the local storage format unchanged and convert at the boundary. Don't introduce mode dispatch,
dual paths, or multi-step replacement schemes when one encode/decode step will do.

### 10. No `init()` blocks

Never use kotlin class `init()` blocks. They run on class creation (during DI graph init) and can
block the main thread at an unexpected time. Use an explicit initialization method called from
somewhere sensible.

### 11. Minimal comments

Comment only what is interesting or not obvious, and keep it concise:

- No "X, not Y" comments naming a rejected alternative.
- No ticket/issue references — the commit message carries that.
- No comments defending why the change is correct — that is for the reviewer.
- Default to no comment on a fix. If the code has a genuine landmine someone would reintroduce later,
  one line stating the constraint; the full story goes in the commit message.
- Comments describing a method's inner workings go stale; don't write them unless really needed.

### 12. Imports

Always use imports where possible, rather than fully-qualified references. Don't use wildcard imports.

### 13. Firmware compatibility

Never write checks like "firmwareVersion > 1.2.3". Either use a capability bit, or don't do the check.
New preferences do not warrant capability bits (they are ignored by firmware if unknown).

### 14. Duration

Use `kotlin.time.Duration` whenever possible (not milliseconds expressed as a long).

## Useful references

- Build, release and debugging steps: `README.md`.
- What was removed and why: `docs/macos-only-plan.md`.
- Contribution / licensing: `CONTRIBUTING.md`, `LICENSE`, `LICENSE-COMMERCIAL`.

## Building

- Gradle wrapper at the root: `./gradlew`.
- JDK 17+ required (`mise exec java@zulu-21 -- ./gradlew …` works when the local JDK is older).
- Version catalog: `gradle/libs.versions.toml`.

```bash
./gradlew :macosApp:compileKotlinMacosArm64   # compile only
./gradlew :macosApp:bundleApp                 # link + assemble + ad-hoc sign Pebble.app
./gradlew macosArm64Test                      # unit tests for the one target
open macosApp/build/macosApp/Pebble.app       # run
```

Both `:macosApp:bundleApp` and `macosArm64Test` must stay green.

## macOS app notes

- `bundleApp` copies `Info.plist`, the icon, localizations, merged Compose resources and the two
  PebbleKit JS scripts (`JSTimeout.js`, `startup.js`) into the bundle; a missing script is what makes
  watchapp companion apps fail to start.
- Databases live in `~/Library/Application Support/coredevices.coreapp.macos/` (`coreapp.db`,
  `libpebble3.db`) because Documents is TCC-protected on macOS and prompts before the first window.
- Logs: `~/Library/Logs/CoreApp/macos.log`. In-app overlay: Settings → Debug → Show debug log panel.
- The app store home row requires `appstore-api.rebble.com`; when that host fails over TLS the page
  renders without the store sections and logs `AppstoreService: Error loading app store home`.
- This machine's Maven Central is blocked (HTTP 403); a user-level Gradle init script points Central
  at Google's mirror. It lives outside the repo and can be deleted to restore default resolution.
- Compose Multiplatform 1.13.0 samples `scene.density` only at window init, so content scales wrongly
  when a window moves to a display with a different `backingScaleFactor`. `scripts/patches/compose-window-dpi.patch`
  adds a `NSWindowDidChangeBackingPropertiesNotification` observer; `scripts/build_compose_dpi_patch.sh`
  builds the patched `org.jetbrains.compose.ui:ui-macosarm64:1.13.0` into the local Maven repo and
  `settings.gradle.kts` routes that one module there while the artifact exists. See `docs/compose-dpi-patch.md`.
  Delete the local artifact (or that block) and raise `compose-multiplatform` once upstream fixes it.
