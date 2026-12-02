#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"
./gradlew :app:assembleDebug
tools="${ANDROID_HOME:?Source scripts/cloud-env.sh first}/build-tools/35.0.0"
apk=app/build/outputs/apk/debug/app-debug.apk
"$tools/zipalign" -c -P 16 4 "$apk"
"$tools/apksigner" verify --verbose --print-certs "$apk"
version=$(python3 -c 'import json; print(json.load(open("app/build/outputs/apk/debug/output-metadata.json"))["elements"][0]["versionName"])')
mkdir -p output
install -m 644 "$apk" "output/vela-vpn-$version-debug.apk"
sha256sum "output/vela-vpn-$version-debug.apk"
