## Pebble for macOS {{VERSION}} (arm64)

Early macOS build of the Pebble app: the shared Compose UI talking to a Pebble watch over BLE.

**Requires macOS 14 or later, Apple Silicon (arm64).**

### What's new in {{VERSION}}

- **macOS-only tree**: the Android and iOS app shells, ring, cloud and Firebase-backed code are gone;
  releases are cut from `main`.
- **Native AppKit app shell**: an `NSApplicationDelegate` now owns app lifecycle and `pebble://` URL
  handling. Closing the window quits the app instead of leaving a background process.
- **Real permission checks**: Bluetooth, calendar, contacts, location and notification permissions are
  queried from the macOS APIs, and Settings opens the matching Privacy & Security pane.
- **Background stability**: upgraded to Compose Multiplatform 1.13.0 / Skiko 0.156.1, enabled
  Kotlin/Native app-state tracking and disabled the debug BLE scan by default, fixing the background
  hangs seen in 0.1.0.
- **More reliable Bluetooth**: fixed the disconnect guard during connection negotiation, shortened the
  GATT connect timeout from 60s to 20s, and added exponential backoff for failed reconnects.
- **Diagnostics**: UTC-timestamped session markers, a 60s heartbeat and lifecycle events in
  `~/Library/Logs/CoreApp/macos.log`.

### What works

- Connecting a Pebble watch over Bluetooth LE
- Notifications, and sync of time, weather, calendar and health data
- Installing watchapps and watchfaces from the store
- Watchapp config pages, shown in a sheet with an embedded WebKit view
- Permissions, settings, diagnostics

### Not included yet

- Pebble Index 01 (the ring) and its plugins — removed from this macOS-only build
- Cloud accounts, cloud locker sync and in-app bug reporting — removed along with their Firebase code
- A few libraries that publish no macOS artifacts — replaced by `macos-stubs`

### Installing

1. Open `{{DMG_NAME}}` and drag **Pebble** into *Applications*.
2. This build is **ad-hoc signed, not notarized**, so macOS will refuse to open it on first launch
   ("Apple could not verify…"). Fix it in one of two ways:
   - Right-click the app in Finder → **Open** → **Open** again, or
   - Clear the download quarantine flag:

     ```bash
     xattr -dr com.apple.quarantine /Applications/Pebble.app
     ```

### Checksum

```
{{SHA256}}  {{DMG_NAME}}
```

### Debugging

- Log file: `~/Library/Logs/CoreApp/macos.log`
- On-screen log panel: *Settings → Debug → Show debug log panel* (off by default)
- Verbose connection logging: *Settings → Diagnostics*
- To see a Kotlin stack trace on a crash, run the binary from a terminal:
  `Pebble.app/Contents/MacOS/Pebble`

### Known limitations

- No in-app bug reporting; attach `macos.log` to an issue instead.
- The window remembers its size and position; if it opens on a different display, drag it once and
  it will stay there.
