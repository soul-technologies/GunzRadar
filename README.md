# GunzRadar

**GunzRadar** is a native Kotlin + Jetpack Compose defensive Wi-Fi, Bluetooth LE, and device-security awareness application (`minSdk = 29`, targeting Android 10+ devices such as the Redmi Note 7 without root). Designed strictly for inspecting your own phone and home network, it supports full English (LTR) and Arabic (RTL) localization with Unicode Bidirectional isolation (`BidiUtils`).

## Core & Expanded Features (20 Defensive Capabilities)

1. **Global Arabic RTL + Bidi Support**: Dynamic language switching (`English LTR` / `العربية RTL`) with `BidiUtils.ltrIsolate` wrapping scores (`88 / 100`), `-dBm` readings, BSSIDs, IPv4s, and MAC addresses.
2. **PDF Reports Archive**: Generate local `PdfDocument` audit reports from Public Wi-Fi Shield (`Save PDF`), browse saved reports, open in a PDF viewer, re-share via `FileProvider`, or confirm-delete.
3. **Public Wi-Fi Auto-Prompt Service**: `NetworkGuardService` (`specialUse` foreground service) detects unknown, open, or captive-portal Wi-Fi networks and posts an approval notification (`Approve & Open Shield`)—never starting VPN silently.
4. **One-Tap Lockdown**: Confirm-gated lockdown on Public Wi-Fi Shield starts the local-VPN DNS blocker, refreshes full Wi-Fi + Router + HTTPS audits, and offers confirm-gated quick Wi-Fi cut via `Settings.Panel.ACTION_WIFI`.
5. **Auto-Updating Threat Feed & Offline Fallback**: Daily WorkManager (`BlocklistUpdateWorker`) fetches public OpenPhish/URLhaus domain feeds into local storage, merges user custom block/allow lists, and falls back offline to the built-in categorized list.
6. **Stronger Link Checker**: Normalizes URLs, checks downloaded + built-in feeds, scores phishing heuristics (HTTP, `@` userinfo, Punycode, raw IPv4, brand lookalikes, `.apk` downloads), follows HTTP redirect chains, and supports an optional user-supplied Google Safe Browsing v4 API key.
7. **Accessibility Services Audit**: Audits currently enabled accessibility services for window-content capture, key filtering, and gesture injection risks, with a shortcut to System Accessibility Settings.
8. **APK Pre-Install Analyzer**: Picks any `.apk` via Storage Access Framework (`OpenDocument`) and parses package name, SDK levels, APK SHA-256, signing certificate SHA-256/subject, and requested permission risk ratings before installation.
9. **File SHA-256 & VirusTotal Lookup**: Computes streaming SHA-256 hashes of any picked file and performs optional VirusTotal v3 `/api/v3/files/{hash}` lookups using a user-supplied API key in Settings.
10. **Anti-Theft Siren with PIN Lock**: `TheftSirenService` (`specialUse` foreground service) uses a 3-second grace period, accelerometer motion sensing, and charger-unplug detection to sound a loud `USAGE_ALARM` dual-tone siren until disarmed with the user's salted SHA-256 PIN.
11. **USB Data & Accessory Warnings**: Alerts the user via notification and guard log whenever USB data mode (MTP/PTP/RNDIS/ADB) or a USB host accessory attaches.
12. **Router Guard**: Checks current gateway IP, gateway MAC, DNS resolvers, `/proc/net/arp` duplicate-MAC anomalies, NXDOMAIN DNS hijack probes, and warns against saved per-SSID trust baselines.
13. **Cell Tower Change Detector (Indicative Only)**: Permission-gated sampling of `TelephonyManager.allCellInfo` to log PLMN, TAC/LAC, and signal transitions, flagging suspicious 4G→2G downgrades or rapid TAC shifts.
14. **Daily Tracker Counter**: Tracks blocked DNS tracker/ad/phishing domains per day by tracker category (`ADS`, `ANALYTICS`, `SOCIAL`, `PHISHING_MALWARE`, `TELEMETRY`) and app category.
15. **App DNS Traffic Map**: Rootless `GunzRadarDnsVpnService` uses API 29+ `ConnectivityManager.getConnectionOwnerUid` to map which installed apps issued DNS queries and how many were blocked.
16. **HTTPS Certificate / MITM Checker**: Inspects `AndroidCAStore` for user-installed root CAs and verifies TLS handshakes, issuer organizations, and SPKI SHA-256 fingerprints against well-known hosts.
17. **MAC Randomization Helper**: Inspects current Wi-Fi MAC state and guides the user directly to Android 10+ Wi-Fi privacy settings (since apps cannot toggle MAC randomization programmatically).
18. **Guest-Network IoT Isolation Guide**: Persistent interactive checklist for isolating smart-home devices on a separate router guest SSID.
19. **Hack-Response Interactive Trainer**: Persistent response checklists (Phishing, Hacked Account, Lost Phone) paired with an interactive defensive drill quiz.
20. **App Privacy Permissions Summary**: Audits installed apps for Camera, Microphone, Location, and Contacts access with per-app system info shortcuts.

## Honest Android 10+ Non-Root Notes

- **DNS-Only Local VPN**: Without root, only DNS queried domains and per-app DNS lookup counts are visible; encrypted HTTPS payloads remain private, and apps bypassing system DNS with custom DoH are not intercepted.
- **Cut Wi-Fi & MAC Randomization**: Android 10+ forbids silent programmatic Wi-Fi shutdown or MAC randomization changes; GunzRadar always confirms with the user and opens the official Android Settings panels.
- **Cell Tower Detector**: Android without root cannot inspect raw baseband frames to prove IMSI catchers; warnings are strictly indicative heuristics.

## Architecture & Build

- **Stack**: Kotlin, Jetpack Compose, Material 3, Hilt DI, MVVM, Navigation Compose (`@Serializable` routes), DataStore, WorkManager, Firebase Auth (Credential Manager Google Sign-In) + Cloud Firestore offline cache.
- **Safety Gate**: Every state-changing action (starting VPN blocker, lockdown, cutting Wi-Fi, saving trust baselines/rules, arming theft siren, saving API keys, deleting reports) prompts an in-app confirmation dialog first.
- **Build & Unit Tests**:
  - Compile Debug APK: `gradle :app:assembleDebug`
  - Run JVM Unit Tests: `gradle :app:testDebugUnitTest --tests com.example.NetworkAnalyzersTest --tests com.example.SecurityAnalyzersTest --tests com.example.ExampleUnitTest`
