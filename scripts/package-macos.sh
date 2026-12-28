#!/usr/bin/env bash
set -euo pipefail

# Build a self-contained macOS .app or .dmg bundle for DayPulse without Maven.
# Usage: ./scripts/package-macos.sh [app-image|dmg]
TYPE="${1:-app-image}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

JDK21_HOME="/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home"
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ] && [ -x "$JAVA_HOME/bin/jpackage" ]; then
  TOOL_BIN="$JAVA_HOME/bin"
elif [ -x "$JDK21_HOME/bin/javac" ] && [ -x "$JDK21_HOME/bin/jpackage" ]; then
  TOOL_BIN="$JDK21_HOME/bin"
else
  TOOL_BIN=""
fi

JAVAC_BIN="${TOOL_BIN:+$TOOL_BIN/}javac"
JAR_BIN="${TOOL_BIN:+$TOOL_BIN/}jar"
JPACKAGE_BIN="${TOOL_BIN:+$TOOL_BIN/}jpackage"

if ! command -v "$JAVAC_BIN" >/dev/null 2>&1 || ! command -v "$JPACKAGE_BIN" >/dev/null 2>&1; then
  echo "Error: javac/jpackage not found on PATH (requires JDK 21+)." >&2
  exit 1
fi

echo "==> Compiling DayPulse and collecting lib/app dependencies..."
rm -rf out/packaging-classes out/packaging-sources.txt out/mods dist
mkdir -p out/packaging-classes out/mods dist

find src/main/java -name '*.java' > out/packaging-sources.txt
"$JAVAC_BIN" --release 21 -encoding UTF-8 -cp "lib/app/*" -d out/packaging-classes "@out/packaging-sources.txt"
cp -R src/main/resources/. out/packaging-classes/
"$JAR_BIN" --create --file out/mods/daypulse.jar --main-class com.daypulse.ui.Launcher -C out/packaging-classes .
cp lib/app/*.jar out/mods/

ICON_PNG="src/main/resources/images/icon/daypulse-icon.png"
ICON_ICNS="out/DayPulse.icns"
ICON_FLAG=()

if [[ "$(uname -s)" == "Darwin" ]] && [[ -f "$ICON_PNG" ]] && command -v sips >/dev/null 2>&1 && command -v iconutil >/dev/null 2>&1; then
  ICONSET_DIR="out/DayPulse.iconset"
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
"$JPACKAGE_BIN" \
  --type "$TYPE" \
  --name DayPulse \
  --app-version 1.0.0 \
  --description "DayPulse - Calm Daily Companion" \
  --input out/mods \
  --main-jar daypulse.jar \
  --main-class com.daypulse.ui.Launcher \
  --java-options "--enable-native-access=ALL-UNNAMED" \
  --dest dist \
  "${ICON_FLAG[@]}"

echo "==> Packaged successfully at $ROOT_DIR/dist"
ls -la "$ROOT_DIR/dist"
