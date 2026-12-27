#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"

JAVA_HOME="${JAVA_HOME:?Set JAVA_HOME}"
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT}"
BUILD_TOOLS="${BUILD_TOOLS:-$ANDROID_SDK_ROOT/build-tools/35.0.0}"
ANDROID_JAR="${ANDROID_JAR:-$ANDROID_SDK_ROOT/platforms/android-25/android.jar}"

CERT_PEM="${CERT_PEM:?Set CERT_PEM}"
KEY_PK8="${KEY_PK8:?Set KEY_PK8}"

OUT_DIR="$REPO_ROOT/artifacts"
BUILD_DIR="$SCRIPT_DIR/build"
OUT_APK="$OUT_DIR/kiosk-switcher-6290w.apk"

rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/classes" "$BUILD_DIR/dex" "$OUT_DIR"

echo "[1/4] Compiling Java sources against Android API 25..."
find "$SCRIPT_DIR/src" -name "*.java" > "$BUILD_DIR/sources.txt"
"$JAVA_HOME/bin/javac" \
  -source 8 -target 8 \
  -Xlint:-options \
  -bootclasspath "$ANDROID_JAR" \
  -classpath "$ANDROID_JAR" \
  -d "$BUILD_DIR/classes" \
  @"$BUILD_DIR/sources.txt"

echo "[2/4] Converting bytecode to DEX (min-api 24)..."
"$JAVA_HOME/bin/jar" cf "$BUILD_DIR/classes.jar" -C "$BUILD_DIR/classes" .
JAVA_HOME="$JAVA_HOME" PATH="$JAVA_HOME/bin:$PATH" "$BUILD_TOOLS/d8" \
  --lib "$ANDROID_JAR" \
  --min-api 24 \
  --output "$BUILD_DIR/dex" \
  "$BUILD_DIR/classes.jar"

echo "[3/4] Packaging and aligning APK..."
"$BUILD_TOOLS/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest "$SCRIPT_DIR/AndroidManifest.xml" \
  -o "$BUILD_DIR/unaligned.apk"

python3 -c '
import zipfile, sys
with zipfile.ZipFile(sys.argv[1], "a", compression=zipfile.ZIP_DEFLATED) as z:
    z.write(sys.argv[2], "classes.dex")
' "$BUILD_DIR/unaligned.apk" "$BUILD_DIR/dex/classes.dex"

"$BUILD_TOOLS/zipalign" -f -p 4 "$BUILD_DIR/unaligned.apk" "$BUILD_DIR/aligned.apk"

echo "[4/4] Signing APK with configured key (v1+v2)..."
JAVA_HOME="$JAVA_HOME" PATH="$JAVA_HOME/bin:$PATH" "$BUILD_TOOLS/apksigner" sign \
  --min-sdk-version 24 \
  --key "$KEY_PK8" \
  --cert "$CERT_PEM" \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --out "$OUT_APK" \
  "$BUILD_DIR/aligned.apk"

JAVA_HOME="$JAVA_HOME" PATH="$JAVA_HOME/bin:$PATH" "$BUILD_TOOLS/apksigner" verify --verbose "$OUT_APK" | head -n 6
ls -lh "$OUT_APK"
