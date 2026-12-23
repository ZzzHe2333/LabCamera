#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
test -f keystore.properties || { echo "Create keystore.properties from the example first." >&2; exit 1; }
./gradlew :app:testDebugUnitTest :app:assembleRelease
apk=app/build/outputs/apk/release/app-release.apk
test -f "$apk" || { echo "Signed APK missing; verify signing config." >&2; exit 1; }
ls -lh "$apk"
