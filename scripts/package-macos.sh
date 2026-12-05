#!/usr/bin/env bash
set -euo pipefail

# Build a self-contained macOS .app bundle for DayPulse using JDK jpackage.
# Usage: ./scripts/package-macos.sh [app-image|dmg]
TYPE="${1:-app-image}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if ! command -v jpackage >/dev/null 2>&1; then
  echo "Error: jpackage was not found on PATH (requires JDK 17+ or 21+)." >&2
  exit 1
fi

echo "==> Building DayPulse JAR and runtime dependencies..."
mvn -q clean package dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/mods
cp target/daypulse-0.1.0-SNAPSHOT.jar target/mods/

rm -rf dist
mkdir -p dist

ICON_PNG="src/main/resources/images/icon/daypulse-icon.png"
ICON_ICNS="target/DayPulse.icns"
ICON_FLAG=()

# macOS jpackage expects .icns for app icons; generate one cleanly from the bundled PNG if sips+iconutil exist.
if [[ "$(uname -s)" == "Darwin" ]] && [[ -f "$ICON_PNG" ]] && command -v sips >/dev/null 2>&1 && command -v iconutil >/dev/null 2>&1; then
  ICONSET_DIR="target/DayPulse.iconset"
  rm -rf "$ICONSET_DIR"
  mkdir -p "$ICONSET_DIR"
  sips -z 16 16     "$ICON_PNG" --out "$ICONSET_DIR/icon_16x16.png" >/dev/null 2>&1 || true
  sips -z 32 32     "$ICON_PNG" --out "$ICONSET_DIR/icon_16x16@2x.png" >/dev/null 2>&1 || true
  sips -z 32 32     "$ICON_PNG" --out "$ICONSET_DIR/icon_32x32.png" >/dev/null 2>&1 || true
  sips -z 64 64     "$ICON_PNG" --out "$ICONSET_DIR/icon_32x32@2x.png" >/dev/null 2>&1 || true
  sips -z 128 128   "$ICON_PNG" --out "$ICONSET_DIR/icon_128x128.png" >/dev/null 2>&1 || true
  sips -z 256 256   "$ICON_PNG" --out "$ICONSET_DIR/icon_128x128@2x.png" >/dev/null 2>&1 || true
  sips -z 256 256   "$ICON_PNG" --out "$ICONSET_DIR/icon_256x256.png" >/dev/null 2>&1 || true
  sips -z 512 512   "$ICON_PNG" --out "$ICONSET_DIR/icon_256x256@2x.png" >/dev/null 2>&1 || true
  if iconutil -c icns "$ICONSET_DIR" -o "$ICON_ICNS" >/dev/null 2>&1; then
    ICON_FLAG=(--icon "$ICON_ICNS")
  fi
fi

echo "==> Packaging DayPulse ($TYPE) into ./dist..."
jpackage \
  --type "$TYPE" \
  --name DayPulse \
  --app-version 0.1.0 \
  --description "DayPulse - Calm Daily Companion" \
  --input target/mods \
  --main-jar daypulse-0.1.0-SNAPSHOT.jar \
  --main-class com.daypulse.app.Launcher \
  --dest dist \
  "${ICON_FLAG[@]}"

echo "==> Packaged successfully at $ROOT_DIR/dist"
ls -la "$ROOT_DIR/dist"
