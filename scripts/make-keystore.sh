#!/usr/bin/env bash
# Creates the personal signing key ONCE. Back up keystore/ and keystore.properties!
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$EMA_ROOT"
if [ -f keystore/ema-release.jks ]; then echo "Key already exists, not overwriting."; exit 0; fi
mkdir -p keystore
PW=$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)
keytool -genkeypair -v -keystore keystore/ema-release.jks -alias ema -keyalg RSA -keysize 4096 \
  -validity 36500 -storepass "$PW" -keypass "$PW" -dname "CN=EMA personal" 2>&1 | grep -v JAVA_TOOL_OPTIONS
cat > keystore.properties <<PROPS
storeFile=keystore/ema-release.jks
storePassword=$PW
keyAlias=ema
keyPassword=$PW
PROPS
chmod 600 keystore.properties keystore/ema-release.jks
echo "Created keystore/ema-release.jks and keystore.properties - back them up!"
