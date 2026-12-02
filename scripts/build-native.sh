#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
ndk="${ANDROID_NDK_HOME:-${ANDROID_HOME:?}/ndk/28.2.13676358}"
cd "$root/native"
for abi in arm64-v8a x86_64; do
    case "$abi" in
        arm64-v8a) arch=arm64; target=aarch64 ;;
        x86_64) arch=amd64; target=x86_64 ;;
    esac
    dest="$root/app/build/generated/velaJni/$abi"
    mkdir -p "$dest"
    CGO_ENABLED=1 GOOS=android GOARCH="$arch" CC="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/${target}-linux-android29-clang" \
        go build -buildvcs=false -mod=readonly -trimpath -tags with_gvisor -buildmode=c-shared -ldflags="-s -w -extldflags=-Wl,-z,max-page-size=16384" -o "$dest/libvela.so" .
    rm -f "$dest/libvela.h"
done
CGO_ENABLED=1 GOOS=android GOARCH=arm64 CC="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android29-clang" \
    python3 "$root/scripts/native-notices.py" "$root/app/build/generated/velaAssets/THIRD_PARTY.txt"
