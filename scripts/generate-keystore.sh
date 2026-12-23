#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p signing
test ! -e signing/labcamera.jks || { echo "Signing key already exists; refusing to overwrite." >&2; exit 1; }
keytool -genkeypair -v -keystore signing/labcamera.jks -storetype JKS -alias labcamera -keyalg RSA -keysize 2048 -validity 18250
echo "Copy keystore.properties.example to keystore.properties and enter your local passwords."
