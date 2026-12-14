## Pebble for macOS {{VERSION}} (arm64)

Early macOS build of the Pebble app: the shared Compose UI talking to a Pebble watch over BLE.

**Requires macOS 14 or later, Apple Silicon (arm64).**

### What's new in {{VERSION}}

- **Native macOS menu bar**: standard *Pebble* and *Window* menus now show the app's shortcuts —
  ⌘, Settings, ⌘H Hide, ⌘Q Quit, ⌘W Close Window and ⌘M Minimize — instead of only handling the keys
  invisibly.
- **Settings shortcut fixed**: `WatchSettingsRoute` was missing from the deep-link-to-tab mapping, so
  clicking *Settings…* (or pressing ⌘,) was silently consumed without changing the screen. It now
  switches to the Settings tab, including from a nested page.
- **Test coverage**: unit tests for menu key equivalents and selectors, and for deep-link tab routing.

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
