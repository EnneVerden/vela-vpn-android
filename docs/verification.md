# Verification

## 0.2.1 Twin Sails APK

An API 35 native-graphics check loaded the resources from the packaged APK. Its launcher, monochrome layer and 24dp tile glyph matched the verified Twin Sails renders pixel for pixel. The six project JVM tests also passed. Android Build Tools verified ZIP alignment and the v2 signature.

| Artifact | Verified value |
|---|---|
| APK | `output/vela-vpn-0.2.1-debug.apk` (version code 3) |
| APK SHA‑256 | `fc80baa37e5c25354046a11b707a836b10e4f15a07014c23ffb81e85a89186c0` |
| Signer certificate SHA‑256 | `0479c218f1ff68f4c135f61839711652547ed9a973970541f231f6d9dcca2f85` |

## 0.2.0 build and settings

The debug build passed all six API 35 Robolectric tests. The settings tests check the green domain action in both themes, the home screen with a saved profile, and exclusion changes from both the saved list and search. They also check icon display for a single search match, removal of an unavailable package, and persistence after reopening Applications.

Build Tools 35.0.0 verified 16 KiB ZIP alignment and the APK v2 signature. The package targets API 35 and contains the ARM64 and x86‑64 engines.

| Artifact | Verified value |
|---|---|
| APK | `output/vela-vpn-0.2.0-debug.apk` |
| APK SHA‑256 | `0dd22fb7e9a54842e3772b4ff978a5102c2c27dcd95719606cd9e8d8cb321053` |
| Signer certificate SHA‑256 | `f161e7e6fd977af7859c8311ca86462496b82853e5d59dc4c0475a73a4d286da` |

## 0.1.0 build and installation

A fresh-directory Cloud setup and the project wrapper produced a debug APK. The final clean build passed all five JVM tests. Build Tools 35.0.0 verified ZIP alignment and the Android Debug v2 signature. The APK contains ARM64 and x86‑64 libraries and targets API 35. Its size is **19,986,926 bytes (19.1 MiB)**. The ARM64 engine is about 21 MiB uncompressed. The optional protocol implementations in the upstream client are excluded from Vela’s registry. Hardware throughput, sustained memory use and idle battery consumption still require phone measurements.

| Artifact | Verified value |
|---|---|
| APK | `output/vela-vpn-0.1.0-debug.apk` |
| Packaged and installed APK SHA‑256 | `5fb12cd384824e6750afcb4b6d754abec3c4988db2ae37099f1972ec036ac7c2` |
| Signer certificate SHA‑256 | `02dba60d8100b87fc3a14787c361403c5b31fe8fe2a04009773aee71bb153fa4` |

ADB installed the packaged APK on a software-emulated Android 15 (API 35) x86‑64 device. The launcher opened Vela. In an interactive run, selecting a synthetic .conf in Android’s DocumentsUI returned to the app with **Profile imported**. After VPN consent was reset, canceling the system connection request left the interface off and showed **VPN permission needed**. Retrying and accepting the dialog started the interface. Home and the notification both reported **VPN active**. Android’s VPN settings listed Vela as **Connected**. Disconnecting there removed the connected indicator and Vela home showed **VPN off** with the message “Android ended VPN access.” Instrumentation exercised the native parser, AES‑GCM/Android Keystore save and restore of both keys, and partial-route rejection on this device. The reported network results below distinguish the Linux packet harness and device coverage.

## Android routing

The API 35 emulator used a synthetic WireGuard profile and a local peer. An independent Android app UID made HTTP connections to one IP and port throughout. The reporter returned the source address it observed for each connection.

| Configuration | HTTP Host | Source observed |
|---|---|---|
| VPN off | `ozon.by` | `127.0.0.1` (underlying network) |
| VPN on, `ozon.by` including subdomains excluded | `img.ozon.by` | `127.0.0.1` (underlying network) |
| Same settings, same app | `fakeozon.by` | `127.0.0.2` (WireGuard peer exit) |
| Same settings, same app | `10.0.2.2` (bare IP) | `127.0.0.2` (WireGuard peer exit) |
| Same domain rule, test app excluded, VPN reconnected | `fakeozon.by` | `127.0.0.1` (underlying network) |

Both Android instrumentation tests passed. The two loopback addresses distinguish exits in this local lab. Public VPS egress is a separate phone check.

## Engine and packet tests

Vela embeds sing-box v1.14.7 (released 1 December 2026) through a small JNI bridge, using its TUN inbound, direct outbound, WireGuard endpoint and gVisor user-space IP stack. Android establishes one VPN and selects applications by UID. sing-box selects the outbound per recognized flow. The standard WireGuard Android tunnel backend provides prefix routing. Vela also needs a flow-level decision for two names sharing one IP. Neither IP bypass lists nor a local CA are required. The native registry includes only the engine types the app configures. The project includes the GPL license, pinned source dependencies and third-party notices in the APK. [Upstream release](https://github.com/SagerNet/sing-box/releases/tag/v1.14.7) · [License](https://github.com/SagerNet/sing-box/blob/v1.14.7/LICENSE) · [WireGuard endpoint](https://sing-box.sagernet.org/configuration/endpoint/wireguard/) · [Protocol recognition](https://sing-box.sagernet.org/configuration/route/sniff/)

The Linux integration test creates ephemeral X25519 keys, a real userspace WireGuard peer and an HTTP source-address reporter. A synthetic phone sends raw IP packets through a socket pair into the production TUN adapter. Two local source addresses distinguish direct egress and egress through the peer. The network stays on the Cloud computer.

| Executed on Linux | Result |
|---|---|
| One client and one shared destination IP | HTTP requests naming `ozon.by` and `img.ozon.by` took the direct path. `fakeozon.by` and an IP-literal host arrived from the peer’s `127.0.0.2` exit. |
| Delayed HTTP header | An excluded Host sent 650 ms after connecting still took the direct route. A 300 ms recognition window had previously sent this flow through WireGuard. |
| Exact-only rule | `exact.test` went direct. `sub.exact.test` used WireGuard. |
| TLS SNI | A TLS source reporter observed the direct and peer sources on distinct connections to the same IP. The TLS client verified the reporter’s test certificate. |
| DNS | A real UDP A query for an excluded domain arrived at the test resolver from the peer exit. |
| IPv4-only profile | A managed IPv6 connection failed with both families captured. |
| Dual-stack profile | An IPv6 TCP request traveled inside WireGuard to a synthetic peer, which forwarded it to the controlled reporter. |
| Peer stopped | A new unexcluded connection failed. An excluded connection with a known destination continued directly. |
| Profile parser | Valid default and paired /1 routes passed. Partial IPv4 routes, repeated peers, unsupported directives and invalid keys failed. Public validation metadata omitted the private key. |

Run `(cd native && go test -count=1 -tags with_gvisor -v ./...)` after sourcing the Cloud environment. The optional emulator-peer fixture starts only when `VELA_DEVICE_LAB` is set.

## Interface checks

The API 35 Robolectric native-graphics tests render the actual Activity in light and dark at 393 × 852 dp. They cover setup, permission, home, connecting, active, error, both exception editors, invalid input, exact/subdomain persistence and application selection. A separate 200% font-size check verifies that a long domain wraps without ellipsis. The tile test supplies system tile storage and simulated service confirmations, and checks the start/stop intents and pending state. Generated PNGs are under `app/build/reports/screens/`. The design review compared panel hierarchy, state wording, theme contrast, primary action and exception rows with the [design index](design-index.md). [Light and dark renders](design-review.png)

In 0.1.0, the in-app **Add Quick Settings tile** action opened Android’s placement dialog. Confirming **Add tile** added Vela to the system tile list. On the Android 15 emulator the system shade displayed **Import a profile** on a fresh install. After setup and a process restart it displayed **VPN off**. One tap started the saved VPN from the shade, which progressed through **Connecting…** to **VPN active**. The foreground notification reported the same active state. A second tap stopped the service and returned the tile to **VPN off**. Long-press opened Vela with its saved profile and both exceptions intact. A short screen-off check confirmed that Android was asleep and the VPN remained active. Android reported 51,375 KiB of proportional set size (PSS) with the tile active and 49,991 KiB during this screen-off sample. These single-process samples are from an x86‑64 debug build. Enabling airplane mode while the screen was off changed the notification to **Waiting for a network**. Restoring the virtual mobile network brought it back to **VPN active**.

## Repeat the Android lab

Use a fresh disposable API 35 emulator. The fixture accepts traffic only for its source reporter and synthetic resolver. The following commands assume a single emulator attached to ADB and a Bash shell with `scripts/cloud-env.sh` sourced.

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
lab_dir=$(mktemp -d)
(cd native && VELA_DEVICE_LAB="$lab_dir" go test -tags with_gvisor -run '^TestEmulatorPeer$' -v -timeout 2h) &
while [[ ! -s "$lab_dir/probe.json" ]]; do sleep 1; done
adb push "$lab_dir/Vela-lab.conf" /data/local/tmp/Vela-lab.conf
adb shell chmod 644 /data/local/tmp/Vela-lab.conf
adb shell appops set dev.vela.vpn ACTIVATE_VPN allow
adb shell pm grant dev.vela.vpn android.permission.POST_NOTIFICATIONS
reporter=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["reporter"])' "$lab_dir/probe.json")
port=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["port"])' "$lab_dir/probe.json")
adb shell am instrument -w -e velaLab true -e reporter "$reporter" -e port "$port" dev.vela.vpn.test/androidx.test.runner.AndroidJUnitRunner
touch "$lab_dir/stop"
```

The device scenario supplies a content URI as the Android picker result and uses pre-granted VPN consent. It drives the Activity’s import, rule editors and connect/disconnect controls, and sends requests from a separate app UID. The Keystore test uses a separate test preference file. For an interactive run on a fresh install, push the generated profile to `/sdcard/Download/`, open Vela, select the file through Downloads, and accept Android’s VPN dialog. The test profile targets the emulator host alias `10.0.2.2`.

## Physical phone and VPS

1. Install the APK, select your local profile, and check its IPv4/IPv6 behavior before enabling Always-on. Decline consent once, then allow it. Check the VPN entry in system Settings.
2. On two controlled hostnames resolving to one IP, compare a source-address report with the VPN off, tunneled, and domain-excluded. Repeat in two apps. Add an app exception, reconnect and check an unrelated host in that app. Stop the peer and repeat a fresh unexcluded connection. Use fresh connections to avoid browser coalescing.
3. Check dual-stack DNS and egress on a dual-stack VPS. With an IPv4-only profile, try a managed IPv6-only destination. Test a browser with private DNS/ECH and an IP-only connection.
4. Add the tile, start and stop with single taps, and long-press it. Compare the panel, notification, shade and system VPN settings. Revoke consent in Settings and try the tile again. Enable Always-on and **Block connections without VPN** and verify the behavior of an excluded app.
5. Turn the screen off, transition between Wi-Fi and mobile data, then restore the peer. Record reconnection time, throughput, memory and idle battery use on the Samsung phone. Check TalkBack announcements, 200% text and the launcher masks on One UI.

The service reacts to Android network callbacks. It keeps the TUN descriptor open during handover and engine reconfiguration. Existing flows can reset during a network change. This build has no background status polling or peer-reachability timer. Handshake age does not determine the displayed state.
