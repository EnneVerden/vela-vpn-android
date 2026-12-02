# Vela VPN

A native Android client for one WireGuard profile, with independent application and domain exceptions. Supports Android 10 and newer on ARM64 and x86‑64. The reference phone is Android 15 with Samsung One UI.

## Install and connect

Download the [Vela VPN 0.2.1 debug APK with the Twin Sails icon](output/vela-vpn-0.2.1-debug.apk) to your phone, or use ADB from the repository root.

```sh
adb install -r output/vela-vpn-0.2.1-debug.apk
```

The packaged 0.2.1 APK uses a different debug signing key from the packaged 0.2.0 and 0.1.0 APKs. If you installed either of those builds, save your WireGuard profile file and record your exclusions before uninstalling Vela. Android clears Vela’s saved profile and rules on uninstall. The earlier Twin Sails preview uses the same key as 0.2.1 and supports an in-place update.

Open Vela, choose **Import .conf file**, and select your profile in Android’s picker. Tap **Allow VPN** and confirm the system dialog. To add the Vela VPN tile, open the Quick Settings shade, tap **Edit**, and add **Vela VPN**. Tap the tile to connect or disconnect. Long-press opens Vela. The status describes the local VPN interface. It does not measure VPS reachability.

## Exceptions and DNS

- **Applications** shows your current exclusions first. Search by app name or package, then check or uncheck an app to change its routing. Checked apps bypass the VPN. Android can block its network access while **Block connections without VPN** is enabled. Packages sharing a UID share Android’s routing policy.
- **Domains** matches visible HTTP Host, TLS SNI and supported QUIC handshakes at connection start. Select **Include subdomains** for `ozon.by` and `img.ozon.by` to go direct. `fakeozon.by` stays tunneled. Rules apply across apps, including browsers. Hidden names, IP-only connections and traffic from apps with private resolvers can be unidentifiable. Reused connections keep their original route. Changes to either list apply at the next connection.
- Captured DNS and unidentified traffic use WireGuard. DNS uses the profile’s resolver addresses, or `1.1.1.1` through the tunnel if DNS is omitted. A hostname used as the WireGuard endpoint is bootstrapped on the underlying network. The client captures both IP families. An IPv4-only profile blocks managed IPv6. Peer loss leaves the tunnel route in place.
- Import requires one interface, one peer, an IPv4 address and full IPv4 route coverage. Full IPv6 requires an IPv6 address and full IPv6 route coverage. The importer validates keys, endpoint, MTU, DNS, routes, listen port and keepalive. It reports unsupported directives, including scripts and DNS search suffixes. The saved profile is encrypted with Android Keystore. Replace it from home while disconnected.

## Build

From a fresh x86‑64 Codex Cloud checkout, run the following in Bash. The setup script accepts the Android SDK licenses for the requested packages.

```bash
./scripts/setup-cloud.sh
source scripts/cloud-env.sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
(cd native && go test -tags with_gvisor ./...)
```

The wrapper builds the native engine for both ABIs and writes `app/build/outputs/apk/debug/app-debug.apk`. Run `./scripts/package-debug.sh` to verify its signature and copy it to `output/`. See [Cloud setup](docs/cloud-build.md), [design index](docs/design-index.md), and [verification and phone checks](docs/verification.md).
