#!/usr/bin/env bash
# Builds the patched Compose Multiplatform `ui-macosarm64` klib that fixes the
# cross-display scaling bug (scene.density was only sampled once at window init),
# and publishes it to the local Maven repository.
#
# Why this exists
# ---------------
# `ComposeWindow.macos.kt` in compose-multiplatform-core v1.13.0 never listens for
# NSWindowDidChangeBackingPropertiesNotification, so when a window moves between a
# 1x display and a 2x Retina display the render space changes while the layout
# density stays at the startup value: content renders at ~half (or double) size
# and pointer events land in the wrong place. The patch in
# scripts/patches/compose-window-dpi.patch keeps scene.density in sync.
#
# Output
# ------
# org.jetbrains.compose.ui:ui-macosarm64:1.13.0 (same version as upstream, so
# settings.gradle.kts routes just that module to the local repository; see
# `localPatchedUi` there). Delete the local artifact + that block to go back to
# the stock artifact.
#
# Usage
# -----
#   scripts/build_compose_dpi_patch.sh                 # full build + publish
#   scripts/build_compose_dpi_patch.sh --skip-fetch    # reuse an already extracted tree
#   REPO_MIRROR=... scripts/build_compose_dpi_patch.sh # override the download base
#
# Environment overrides:
#   JAVA_HOME      JDK 21 (default: zulu-21 if installed)
#   ANDROID_HOME   Android SDK (needed by the AndroidX build scripts; the macOS
#                  target itself does not use it)
#   REPO_MIRROR    base URL for Maven mirrors (default: Aliyun)
#   GRADLE_BIN     Gradle 9.5.0 binary (default: let the CMP wrapper download it)
#
# Notes (learned the hard way; keep these in mind if the build breaks):
#   * The version must have a "legal" release phase for the CMP verify task
#     (stable / rc / beta / alpha). A custom suffix like "-dpi1" fails with
#     "Project has unexpected release phase".
#   * CMP's buildSrc compiles with -Werror; Kotlin 2.4.20 warns about deprecated
#     `properties` accessors there, so the two buildSrc shared.gradle files have
#     that flag removed in the extracted tree.
#   * The wrapper pins Gradle 9.5.0 (9.6.0 removed an internal API AGP relies on).
#   * If the machine is slow to reach cache-redirector.jetbrains.com, this script
#     passes an init script that rewrites the repositories to mirrors.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CMP_REF="v1.13.0"
VERSION="1.13.0"
PATCH_FILE="$REPO_ROOT/scripts/patches/compose-window-dpi.patch"
WORK="${CMP_DPI_WORK:-/tmp/cmp-dpi-patch}"
SRC="$WORK/compose-multiplatform-core-${CMP_REF#v}"
TARBALL="$WORK/cmp-$CMP_REF.tar.gz"
BUILD_LOG="$WORK/build.log"
SKIP_FETCH=0
[ "${1:-}" = "--skip-fetch" ] && SKIP_FETCH=1

: "${JAVA_HOME:=/Library/Java/JavaVirtualMachines/zulu-21.jdk/Contents/Home}"
export JAVA_HOME
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
export ANDROID_HOME="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
REPO_MIRROR="${REPO_MIRROR:-https://maven.aliyun.com/repository/public}"
CENTRAL_MIRROR="https://maven-central.storage-download.googleapis.com/maven2"
ANDROID_MIRROR="https://dl.google.com/dl/android/maven2"

mkdir -p "$WORK"

if [ "$SKIP_FETCH" -eq 0 ] && [ ! -d "$SRC" ]; then
    echo "==> Fetching compose-multiplatform-core $CMP_REF"
    # CMP_SOURCE_URL can point at a mirror (e.g. a gh-proxy URL); default is GitHub.
    SRC_URL="${CMP_SOURCE_URL:-https://codeload.github.com/JetBrains/compose-multiplatform-core/tar.gz/refs/tags/$CMP_REF}"
    curl -L --fail -o "$TARBALL" "$SRC_URL"
    gzip -t "$TARBALL"
    tar -xzf "$TARBALL" -C "$WORK"
fi

CFILE="$SRC/compose/ui/ui/src/macosMain/kotlin/androidx/compose/ui/window/ComposeWindow.macos.kt"
[ -f "$CFILE" ] || { echo "missing $CFILE; run without --skip-fetch" >&2; exit 1; }

echo "==> Applying density patch"
if grep -q "backingPropertiesObserver" "$CFILE"; then
    echo "    patch already applied"
else
    patch -p1 -d "$SRC" < "$PATCH_FILE"
fi

echo "==> Removing -Werror from buildSrc (Kotlin 2.4.20 deprecation warnings)"
for f in "$SRC/buildSrc/shared.gradle" "$SRC/buildSrc-fork/shared.gradle"; do
    [ -f "$f" ] && python3 - "$f" <<'PY'
import sys
p = sys.argv[1]
s = open(p).read()
if '                "-Werror",\n' in s:
    open(p, 'w').write(s.replace('                "-Werror",\n', ''))
PY
done

# Init script: redirect CMP's cache-redirector/maven-central repositories to
# reachable mirrors. Only used for this build; it is not part of pebble-app.
INIT="$WORK/cmp-mirror.init.gradle"
cat > "$INIT" <<EOF
def FAST_CENTRAL = "$CENTRAL_MIRROR"
def FAST_GOOGLE = "$ANDROID_MIRROR"
def fixRepos = { RepositoryHandler repos ->
    repos.all { r ->
        try {
            def u = r.url.toString()
            if (u.contains("cache-redirector.jetbrains.com/maven-central") || u.contains("repo.maven.apache.org") || u.contains("repo1.maven.org")) {
                r.url = FAST_CENTRAL
            } else if (u.contains("cache-redirector.jetbrains.com/dl.google.com") || u.contains("maven.google.com")) {
                r.url = FAST_GOOGLE
            }
        } catch (Throwable ignored) {}
    }
}
settingsEvaluated { s ->
    fixRepos(s.pluginManagement.repositories)
    fixRepos(s.dependencyResolutionManagement.repositories)
}
allprojects { p ->
    fixRepos(p.buildscript.repositories)
    fixRepos(p.repositories)
}
EOF

GRADLE_BIN="${GRADLE_BIN:-}"
if [ -z "$GRADLE_BIN" ]; then
    if [ -x "$SRC/gradlew" ]; then
        GRADLE_BIN="$SRC/gradlew"
    else
        echo "set GRADLE_BIN to a Gradle 9.5 installation" >&2
        exit 1
    fi
fi

echo "==> Publishing $VERSION to the local Maven repository"
(cd "$SRC" && "$GRADLE_BIN" -I "$INIT" --no-configuration-cache \
    :mpp:publishComposeJbToMavenLocal \
    -Pcompose.platforms=macosarm64 \
    -Pjetbrains.publication.version.COMPOSE="$VERSION" \
    -Pjetbrains.publication.libraries=COMPOSE \
    --console=plain) 2>&1 | tee "$BUILD_LOG"

# Gradle's mavenLocal() (and settings.gradle.kts) read ~/.m2/repository, but a
# ~/.m2/settings.xml can point Maven's localRepository elsewhere (this machine
# does). Copy the one patched artifact to ~/.m2/repository when they differ.
REL="org/jetbrains/compose/ui/ui-macosarm64/$VERSION"
DEST="$HOME/.m2/repository/$REL"
MVN_LOCAL="$HOME/.m2/repository"
SETTINGS_XML="${HOME}/.m2/settings.xml"
if [ -f "$SETTINGS_XML" ]; then
    PARSED=$(sed -n 's:.*<localRepository>\(.*\)</localRepository>.*:\1:p' "$SETTINGS_XML" 2>/dev/null | head -1 || true)
    [ -n "$PARSED" ] && MVN_LOCAL="$PARSED"
fi
if [ "$MVN_LOCAL" != "$HOME/.m2/repository" ] && [ -d "$MVN_LOCAL/$REL" ]; then
    mkdir -p "$DEST"
    cp -f "$MVN_LOCAL/$REL"/* "$DEST/"
fi

echo "==> Verify"
ls -la "$DEST" 2>/dev/null || true
if [ -f "$DEST/ui-macosarm64-$VERSION.klib" ] && unzip -p "$DEST/ui-macosarm64-$VERSION.klib" \
        'default/ir/strings.knt' 2>/dev/null | grep -q "windowDidChangeBackingProperties"; then
    echo "    klib contains the density fix"
else
    echo "    WARNING: could not confirm the fix symbol in the klib"
fi
echo "    ./gradlew :macosApp:dependencies --configuration macosArm64CompileKlibraries | grep ui-macosarm64"
