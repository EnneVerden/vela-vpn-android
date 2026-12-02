# Build in Codex Cloud

The managed Debian 13 x86‑64 image initially supplied OpenJDK Runtime 21.0.13. Inspection found no `javac`, Android SDK, `sdkmanager`, SDK build tools, Gradle installation or Android device. The setup below uses user-owned directories inside the checkout and needs Bash, Python 3, curl, tar, unzip and sha256sum. The native cross-build uses the Android NDK’s Clang.

## Saved Cloud setup command

The selected machine opened in `/workspace`, with the checkout at `/workspace/vela-vpn-android`. Use this Bash setup command for that layout. It also works when Cloud starts the script in the checkout itself.

```bash
if [[ ! -f scripts/setup-cloud.sh ]]; then cd /workspace/vela-vpn-android; fi
bash scripts/setup-cloud.sh
```

## Environment setup

1. Configure the environment with the existing Git repository. The network policy verified for this build was **unrestricted outbound HTTP/S**. No secrets, VPN, inbound ports or signing credentials are required.
2. Run the setup command below in the checkout. Running it accepts Google’s licenses for the installed SDK/NDK packages.
3. Source the environment file in **each build shell**, including after a saved setup command finishes. All installed tools and caches are under the ignored `.cloud/` directory. Cache this directory to speed subsequent builds. Regenerate it with the same script after a fresh checkout.

```bash
./scripts/setup-cloud.sh
source scripts/cloud-env.sh
javac -version
sdkmanager --version
./gradlew --version
./gradlew --no-daemon :app:assembleDebug
./gradlew :app:testDebugUnitTest
(cd native && go test -tags with_gvisor -v ./...)
```

| Component | Version used |
|---|---|
| JDK | Azul Zulu 17.70.201, OpenJDK 17.0.21.1+2 |
| Gradle Wrapper / Android Gradle Plugin / Kotlin | 8.11.1 / 8.9.2 / 2.1.20 |
| Android command-line tools | 12.0, Google archive 11076708 |
| SDK platform / build tools | Android 35 revision 2 / 35.0.0 |
| NDK / Go | 28.2.13676358 (r28c) / 1.26.11 linux-amd64 |
| Platform tools | 37.0.3 in this build. sdkmanager supplies its current revision for ADB |
| Debug package | `dev.vela.vpn`, version 0.1.0 (1), min API 29, target API 35 |

The script verifies the JDK, Go, SDK command-line archive and checked-in wrapper JAR with pinned SHA‑256 values. The wrapper verifies its own distribution. sdkmanager verifies SDK package archives. Go checks the pinned module versions and checksums. A new Gradle user directory generates a new debug signing key. An APK signed by a different debug key requires uninstalling the old app before installation, which removes its saved profile and rules.

## Network access

Keep the Cloud proxy and CA configuration. `scripts/cloud-env.sh` passes the inherited proxy host and port to Java and uses the managed Debian Java trust store. Go and curl use the inherited HTTPS proxy and system trust. TLS verification stays enabled. No access to a commercial VPN account or a real WireGuard endpoint is involved in the build.

For restricted outbound policies, allow HTTPS GET/HEAD to the artifact origins and their redirects:

| Downloads | Hosts |
|---|---|
| JDK, Go, Android SDK/NDK, Google Maven | `cdn.azul.com`, `dl.google.com` |
| Gradle distribution and redirects | `services.gradle.org`, `downloads.gradle.org`, `github.com`, `release-assets.githubusercontent.com` |
| Android/Kotlin plugins and Maven dependencies | `plugins.gradle.org`, `plugins-artifacts.gradle.org`, `repo.maven.apache.org` |
| Go modules, checksums and blob redirects | `proxy.golang.org`, `sum.golang.org`, `storage.googleapis.com` |
| Robolectric Android runtime for JVM screen tests | `repo1.maven.org`, `repo.maven.apache.org` |

Keep outbound access enabled during both setup and the first wrapper build, which downloads Gradle plugins, Maven artifacts and Go modules. This restricted list is a configuration aid. The executed build used unrestricted egress. Run the wrapper build to verify an allowlisted environment and inspect any denied redirect hostname. Fresh installs need multiple gigabytes of free disk for the NDK and compiler caches. This run used an 8 GiB machine. Emulator system images require additional space.

A second source tree in a fresh directory, with independent empty SDK, Gradle and Go caches, completed setup and `:app:assembleDebug` on this machine. A clean wrapper build and the JVM tests also passed in the working checkout.

## Package and verify

```bash
source scripts/cloud-env.sh
./scripts/package-debug.sh
adb devices -l
```

ADB needs its standard writable `~/.android` directory for device authentication. In the managed tool sandbox, creating the directory required a one-time write grant on its parent, followed by a write grant on that directory for `adb start-server`. The build itself uses project-local storage.

## Optional Android 15 emulator

The APK build and JVM/packet tests run without an emulator. For device tests on Linux x86‑64, install the following additional packages and create a disposable AVD.

```bash
source scripts/cloud-env.sh
sdkmanager 'emulator' 'system-images;android-35;default;x86_64'
export ANDROID_AVD_HOME="$PWD/.cloud/avd"
export ANDROID_EMULATOR_HOME="$PWD/.cloud/emulator-home"
mkdir -p "$ANDROID_AVD_HOME" "$ANDROID_EMULATOR_HOME"
echo no | avdmanager create avd -n vela35 -k 'system-images;android-35;default;x86_64' -d pixel_4
"$ANDROID_HOME/emulator/emulator" -avd vela35 -no-window -no-audio -no-snapshot
```

This Cloud instance lacked `/dev/kvm`. To boot the emulator here we set `ANDROID_I_WANT_MY_TCG=yes` on the emulator command and added `-accel off -no-boot-anim -gpu swiftshader_indirect -memory 1536 -cores 2`. Boot was slow enough for the guest watchdog to restart its system services. On this disposable AOSP userdebug image we used `adb root` and `adb shell setprop ro.hw_timeout_multiplier 12` to increase the guest’s hardware timeout multiplier. We also set `adb shell settings put global watchdog_timeout_millis 600000` once the settings service was available. Wait for `adb shell getprop sys.boot_completed` to report `1`, then use `adb unroot` and `adb wait-for-device` before testing. The VPN itself runs as an ordinary Android application.
