#!/usr/bin/env bash
# Bootstrap an x86_64 Linux checkout without sudo. Running this script accepts
# the Android SDK licenses for the requested SDK/NDK packages.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"
[[ $(uname -sm) == 'Linux x86_64' ]] || { echo 'This setup targets Linux x86_64.' >&2; exit 1; }
mkdir -p .cloud/downloads
fetch() {
    local file=".cloud/downloads/$1" url="$2" digest="$3"
    if ! echo "$digest  $file" | sha256sum --status -c; then
        curl --fail --location --silent --show-error --retry 3 "$url" -o "$file.part"
        echo "$digest  $file.part" | sha256sum -c
        mv "$file.part" "$file"
    fi
}
fetch jdk.tgz https://cdn.azul.com/zulu/bin/zulu17.70.201-ca-jdk17.0.21.1-linux_x64.tar.gz 2837aee74267e02106ee6006809bb0de23ccfa43bf5005621517194b79975695
fetch go.tgz https://dl.google.com/go/go1.26.11.linux-amd64.tar.gz 9849f4e04ee35303714e34fbc3ac8ab44ea3e448a95aa182f91e3b9b79c710ec
fetch cmdline.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip 2d2d50857e4eb553af5a6dc3ad507a17adf43d115264b1afc116f95c92e5e258
echo '2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046  gradle/wrapper/gradle-wrapper.jar' | sha256sum -c
mkdir -p .cloud/jdk .cloud/android/cmdline-tools
tar -xzf .cloud/downloads/jdk.tgz --strip-components=1 -C .cloud/jdk
tar -xzf .cloud/downloads/go.tgz -C .cloud
unzip -qo .cloud/downloads/cmdline.zip -d .cloud/downloads/android-cli
mkdir -p .cloud/android/cmdline-tools/12.0
cp -a .cloud/downloads/android-cli/cmdline-tools/. .cloud/android/cmdline-tools/12.0/
source scripts/cloud-env.sh
sdkmanager --sdk_root="$ANDROID_HOME" 'platforms;android-35' 'build-tools;35.0.0' 'ndk;28.2.13676358' 'platform-tools' < <(yes 2>/dev/null)
javac -version
go version
echo 'In each new shell, run: source scripts/cloud-env.sh'
