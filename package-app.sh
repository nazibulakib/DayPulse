#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT_DIR"

APP_NAME="DayPulse"
APP_VERSION="1.0.0"
MAIN_JAR="daypulse.jar"
MAIN_CLASS="com.daypulse.ui.Launcher"
ICON_PNG="src/main/resources/images/icon/daypulse-icon.png"
BUILD_CLASSES="out/packaging-classes"
SOURCES_FILE="out/packaging-sources.txt"
PKG_DIR="out/packaging"
INPUT_DIR="out/app-input"
DIST_DIR="dist"
MODULES="java.se,jdk.xml.dom,jdk.jfr,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.unsupported,jdk.unsupported.desktop,jdk.charsets,jdk.localedata,jdk.zipfs"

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
  echo "Error: javac/jpackage not found (requires JDK 21+)." >&2
  exit 1
fi

echo "[1/4] Compiling DayPulse and assembling JAR from lib/app..."
rm -rf "$BUILD_CLASSES" "$SOURCES_FILE" "$INPUT_DIR" "$PKG_DIR" "$DIST_DIR/$APP_NAME.app" "$DIST_DIR/$APP_NAME-$APP_VERSION.dmg"
mkdir -p "$BUILD_CLASSES" "$INPUT_DIR" "$PKG_DIR/$APP_NAME.iconset" "$DIST_DIR"

find src/main/java -name '*.java' > "$SOURCES_FILE"
"$JAVAC_BIN" --release 21 -encoding UTF-8 -cp "lib/app/*" -d "$BUILD_CLASSES" "@$SOURCES_FILE"
cp -R src/main/resources/. "$BUILD_CLASSES/"

"$JAR_BIN" --create --file "$INPUT_DIR/$MAIN_JAR" --main-class "$MAIN_CLASS" -C "$BUILD_CLASSES" .
cp lib/app/*.jar "$INPUT_DIR/"

echo "[2/4] Generating macOS .icns app icon..."
for sz in 16 32 128 256; do
  sips -z "$sz" "$sz" "$ICON_PNG" --out "$PKG_DIR/$APP_NAME.iconset/icon_${sz}x${sz}.png" >/dev/null
done
sips -z 32 32 "$ICON_PNG" --out "$PKG_DIR/$APP_NAME.iconset/icon_16x16@2x.png" >/dev/null
sips -z 64 64 "$ICON_PNG" --out "$PKG_DIR/$APP_NAME.iconset/icon_32x32@2x.png" >/dev/null
sips -z 256 256 "$ICON_PNG" --out "$PKG_DIR/$APP_NAME.iconset/icon_128x128@2x.png" >/dev/null
sips -z 512 512 "$ICON_PNG" --out "$PKG_DIR/$APP_NAME.iconset/icon_256x256@2x.png" >/dev/null
iconutil -c icns "$PKG_DIR/$APP_NAME.iconset" -o "$PKG_DIR/$APP_NAME.icns"

echo "[3/4] Packaging standalone macOS .app bundle..."
"$JPACKAGE_BIN" \
  --type app-image \
  --name "$APP_NAME" \
  --app-version "$APP_VERSION" \
  --vendor "$APP_NAME" \
  --description "Calm all-in-one JavaFX daily companion" \
  --icon "$PKG_DIR/$APP_NAME.icns" \
  --input "$INPUT_DIR" \
  --main-jar "$MAIN_JAR" \
  --main-class "$MAIN_CLASS" \
  --add-modules "$MODULES" \
  --java-options "--enable-native-access=ALL-UNNAMED" \
  --java-options "-Dapple.awt.application.name=$APP_NAME" \
  --mac-package-identifier "com.daypulse.app" \
  --mac-package-name "$APP_NAME" \
  --dest "$DIST_DIR"

echo "[4/4] Packaging macOS .dmg installer..."
"$JPACKAGE_BIN" \
  --type dmg \
  --name "$APP_NAME" \
  --app-version "$APP_VERSION" \
  --app-image "$DIST_DIR/$APP_NAME.app" \
  --dest "$DIST_DIR"

echo "Done:"
ls -lh "$DIST_DIR"
