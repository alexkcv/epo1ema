#!/usr/bin/env bash
# Runs the tests and builds the signed APK: dist/ema-<version>.apk
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$EMA_ROOT"
if [ ! -f keystore.properties ]; then
  echo "Signing key missing. Run scripts/make-keystore.sh first." >&2; exit 1
fi
./gradlew --no-daemon -q testDebugUnitTest assembleRelease 2>&1 | grep -v "Picked up JAVA_TOOL_OPTIONS" || true
APK=app/build/outputs/apk/release/app-release.apk
[ -f "$APK" ] || { echo "Build failed." >&2; exit 1; }
VERSION=$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts)
mkdir -p dist
cp "$APK" "dist/ema-$VERSION.apk"
echo "OK: dist/ema-$VERSION.apk"
