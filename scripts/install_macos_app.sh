#!/usr/bin/env bash
# Builds the macOS app and installs it into /Applications, replacing any copy there.
#
#   scripts/install_macos_app.sh              # build, install, launch
#   scripts/install_macos_app.sh --skip-build # install the existing build output
#   scripts/install_macos_app.sh --no-launch  # install without starting it
set -euo pipefail

APP_NAME="Pebble"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILT_APP="$REPO_ROOT/macosApp/build/macosApp/$APP_NAME.app"
INSTALLED_APP="/Applications/$APP_NAME.app"
STAGED_APP="/Applications/.$APP_NAME.app.new"

BUILD=1
LAUNCH=1
for arg in "$@"; do
    case "$arg" in
        --skip-build) BUILD=0 ;;
        --no-launch) LAUNCH=0 ;;
        -h|--help) sed -n '2,6p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 0 ;;
        *) echo "unknown argument: $arg" >&2; exit 2 ;;
    esac
done

if [ "$BUILD" -eq 1 ]; then
    echo "==> Building $APP_NAME.app"
    (cd "$REPO_ROOT" && ./gradlew :macosApp:bundleApp)
fi

if [ ! -d "$BUILT_APP" ]; then
    echo "build output missing: $BUILT_APP (run without --skip-build)" >&2
    exit 1
fi

# The app keeps its databases in Application Support, so quitting is only needed to
# avoid replacing a bundle that is still mapped into a running process.
if pgrep -f "$INSTALLED_APP/Contents/MacOS/$APP_NAME" >/dev/null; then
    echo "==> Quitting the installed app"
    osascript -e "quit app \"$APP_NAME\"" >/dev/null 2>&1 || true
    for _ in $(seq 1 20); do
        pgrep -f "$INSTALLED_APP/Contents/MacOS/$APP_NAME" >/dev/null || break
        sleep 0.5
    done
    if pgrep -f "$INSTALLED_APP/Contents/MacOS/$APP_NAME" >/dev/null; then
        echo "the installed app is still running; quit it and retry" >&2
        exit 1
    fi
fi

echo "==> Installing to $INSTALLED_APP"
rm -rf "$STAGED_APP"
ditto "$BUILT_APP" "$STAGED_APP"
rm -rf "$INSTALLED_APP"
mv "$STAGED_APP" "$INSTALLED_APP"

# The bundle is ad-hoc signed by bundleApp; a bad copy would fail this.
codesign --verify --strict "$INSTALLED_APP"

VERSION="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleShortVersionString' "$INSTALLED_APP/Contents/Info.plist")"
echo "==> Installed $APP_NAME $VERSION"

if [ "$LAUNCH" -eq 1 ]; then
    echo "==> Launching"
    open -a "$INSTALLED_APP"
fi
