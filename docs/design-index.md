# Vela VPN design index

The home screen answers two questions at a glance. A deep ocean panel says whether the local VPN is running. Two rows immediately below it open the global exceptions. A pair of cut sails identifies Vela on the phone and in the shade.

## Research

All sources were observed on **2 December 2026**. Dates below are the publishers’ dates. The observations come from official documentation, product imagery and release notes.

| Reference | Observed pattern | Decision for Vela |
|---|---|---|
| Mullvad VPN, Android guide updated 16 Nov 2026 | The Android screenshots pair an explicit connection state with a Connect or Disconnect button. Location selection occupies the map and split tunneling sits under Settings. | Keep the state and verb together. A single imported VPS needs no map or server picker. Put both exception editors one tap from home. [Android guide and screenshots](https://mullvad.net/en/help/using-mullvad-vpn-on-android) |
| Proton VPN, Android widget release 27 Feb 2025 | The compact widget exposes one-tap connection and a distinct active lock. Its larger variants also expose recent profiles. The Android setup guide illustrates Samsung One UI. | Give the Quick Settings tile one action and a literal service-state subtitle. Profile history would add a redundant choice. [Android release notes](https://protonvpn.com/support/release-notes-android) · [Widget guide and screenshots](https://protonvpn.com/support/mobile-widgets) |
| Tailscale, native Android redesign 15 May 2024 | The redesign coordinated spacing, color and type across the client, added dark mode and accessibility support, and addressed Quick Settings. | Define semantic pairs for both themes. Reuse the same service-state words on the panel, notification and tile. Account and device directories do not serve this workflow. [Android redesign](https://tailscale.com/blog/android) |
| Niagara Launcher, press kit updated 11 Mar 2026 | Its text-led single list and one-handed navigation make app names easy to scan. | Use an alphabetic, searchable application list with full-row toggles. A wave gesture or custom icon pack would increase the work of selecting exceptions. [Press kit](https://help.niagaralauncher.app/article/83-press-kit) |
| Android, Material 3 Expressive announcement 13 May 2025 | Google uses shape, type and motion to make a focused action glanceable. Rollout and system styling vary by device. | Use the signal fill for the primary action on each screen. Let One UI draw the picker, permission dialog and tile chrome. [Android announcement](https://blog.google/products-and-platforms/platforms/android/material-3-expressive-android-wearos-launch/) |

**Early 2027 forecast.** Compact system controls and immediately readable service status are likely to remain valuable as shade layouts vary. This is a design judgment. The specification targets the Android 15 phone experience available by the observation date.

## Tokens

Follow the system night setting. Use the fixed brand pair on the connection panel in both themes. Use the palette below on flat, opaque surfaces.

| Semantic role | Light | Dark | Use |
|---|---|---|---|
| Canvas | `#F6F8F3` | `#122326` | System-bar backdrop and page |
| Surface | `#FFFFFF` | `#1A3035` | Exception groups and form fields |
| Ink / secondary ink | `#152F34` / `#4B6264` | `#EBF4EE` / `#AEC2BD` | Names and explanatory text |
| Control outline | `#71867E` | `#81968C` | Inputs, checkbox boundary, keyboard focus |
| Divider | `#D8E1DB` | `#344B4C` | Decorative separators with spacing |
| Ocean panel | `#183D42` | `#17393D` | Home status and setup |
| Panel ink / secondary | `#F4FAF3` / `#C1D4CC` | Same | State, profile label and helper |
| Signal / on signal | `#C9F477` / `#172E25` | Same | Primary action, selected state on ocean |
| Error / error surface | `#B53234` / `#FFF0EC` | `#FFB4AB` / `#482728` | Field errors and corrective actions |

- **Type.** Use device Roboto/sans-serif. Status 36sp/42sp medium, screen title 28/34 medium, wordmark 22/28 medium, row title and button 16/22 medium, body 16/24 regular, supporting text 14/20 regular. Reserve monospace for package identifiers or domains when it improves recognition. Keep sentence case.
- **Geometry.** Use a 4dp spacing increment. Page gutter 20dp, panel padding 20dp, compact item gap 8dp, group gap 16dp, section gap 24dp. Center content at a maximum width of 600dp. Panel corners 24dp, grouped list corners 16dp, fields 12dp, primary action 16dp. Primary action minimum height 52dp. Row minimum height 64dp. Allow all heights to grow.
- **Icons.** Use a 24dp viewport for interface symbols, 2dp strokes, round ends. Exceptions use an app grid and globe respectively. Use an end chevron only on rows that navigate. Local app icons can occupy 32dp. Use platform ripple and focus feedback. Avoid elevation stacks.
- **Motion.** State text may crossfade over 160ms. Show indeterminate progress only while a request is pending. No ambient animation while idle or active. With disabled animations, switch text and glyph instantly.

## Screens

Use one scrollable column with system-bar and keyboard insets. Keep system Back behavior in both editors. On an ordinary portrait phone, status, the main action and both exception rows belong in the first viewport. At large font sizes, preserve reading order and allow scrolling.

| Screen | Content, order and interaction |
|---|---|
| Initial setup | Compact sail and Vela VPN wordmark. Ocean panel with **Set up your VPN**, a sentence requesting an existing WireGuard profile, and **Import .conf file**. Open the Android file picker. Explain a rejected directive or missing default route in a visible inline error, naming only the field. Keep the import action available. A canceled picker returns to setup. First Connect requests VPN consent through Android. |
| Home | Wordmark, then ocean panel with the full-text state, a safe profile display name, and a full-width primary action. Under **Exceptions**, group **Applications** and **Domains** with a count and chevron on each row. Zero is meaningful. The system Quick Settings editor provides tile placement. Keep profile replacement secondary. |
| Application exclusions | Back, **Excluded applications**, one sentence explaining that all traffic from checked apps goes direct, then search and an alphabetic list grouped by exclusion status, with saved exclusions first. Each application row has an icon, an app name and package identifier when available, and a checkbox. Tapping the row toggles once. Expose saved choices even when searching. For zero search results show **No matching applications**. For a failed package query show a retry action. If Android blocks direct access, explain the lockdown policy. |
| Domain exclusions | Back, **Excluded domains**, a labeled domain field, **Include subdomains** choice and green **Add domain** action. Below, show saved names with **Exact domain** or **Includes subdomains** and a labeled remove action. Empty copy reads **No excluded domains**. Show invalid or duplicate input inline and retain it for editing. Explain that private DNS inside an app or a direct IP connection can hide the intended domain. Unidentified destinations use the tunnel unless the app is excluded. |

For `ozon.by`, the subdomain choice includes `img.ozon.by` while `fakeozon.by` stays routed normally. The application checkbox is independent and covers the entire application. A form allowing edits while connected must say when they take effect if a restart or reconfiguration is pending.

### Connection states

| Source condition | Panel state and affordance |
|---|---|
| Saved profile, service stopped | **VPN off** with open-circle symbol and **Connect**. |
| Start or stop pending | **Connecting…** or **Disconnecting…**, progress indicator, suppress repeated requests. |
| Service and tunnel interface established | **VPN active**, check symbol and **Disconnect**. Only publish this state after the service confirms it. |
| Missing consent | **VPN permission needed** and **Allow VPN**. Return to this state if the user declines. |
| Service active, underlying network unavailable | Keep **VPN active**, add **Waiting for a network** when the network monitor confirms loss. Keep Disconnect available. |
| Failed setup or engine start | **Couldn’t start VPN**, sanitized actionable reason, **Retry** or **Import profile** depending on the cause. |

The active state describes the local VPN service. Idle handshake age alone cannot establish that the VPS is offline. The tile uses the system active state only for the established service. Use an inactive tile with a setup or permission subtitle when a tap can resolve the issue. Use the unavailable state when interaction is disabled. Normal tile taps change the service state directly. Long-press opens Vela.

## Identity assets

The two forward-leaning sails share a slanted foot and a transparent diagonal channel. Use these original filled polygons in a 24 × 24 viewport. The shorter sail sits to the left.

| Path | VectorDrawable pathData |
|---|---|
| Short sail | `M3,16 L11,7 L8,17 Z` |
| Tall sail | `M10,18 L14,3 L21,20 Z` |

Use both paths as a single **solid white** vector on a transparent 24dp tile canvas. Android owns the tile shape, tint and selected background. For the adaptive icon, use a full-bleed ocean background and place the mark on a 108 × 108 foreground with group scale 2.45 and translation (24.6, 25.8). Paint the short sail panel ink and the tall sail signal. That placement retains the mark inside the central 66dp safe circle through circular and squircle masks. Use identical geometry with one opaque color for the monochrome layer. The same mark can sit beside the wordmark. Omit its accessibility label there. [Adaptive icon guidance](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive) · [Quick Settings tile guidance](https://developer.android.com/develop/ui/views/quicksettings-tiles)

## Accessibility and visual review

- Aim for at least 4.5:1 for all meaningful text and 3:1 for controls against their backgrounds. Calculated sRGB ratios include 6.08:1 for light secondary ink on canvas, 7.41:1 for dark secondary ink on surface, 7.59:1 for secondary ink on the light-theme ocean panel, and 11.48:1 on the signal action. Keep the pale signal color on dark surfaces or use it as a fill with dark text. [Android accessibility guidance](https://developer.android.com/guide/topics/ui/accessibility/apps)
- Give every interactive element at least a 48 × 48dp target. Make each application row a single checkable accessibility node. Label remove buttons with the domain name. Mark titles as headings. Expose error text on the associated input and preserve focus. Announce confirmed service changes once using a polite live region. Text, action and glyph together distinguish states without color.
- Before packaging, compare setup, home and both exception editors in light and dark on a compact Android phone viewport. Inspect a long domain, empty list, selected app, error and pending state. At 200% font size, check wrapping, scrolling and keyboard avoidance. Check TalkBack traversal and state announcements, both launcher masks, themed icon and tile readability in the collapsed and expanded One UI shade. Record the device or rendering method for each executed check. [Android mobile accessibility](https://developer.android.com/design/ui/mobile/guides/foundations/accessibility)
