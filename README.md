# GunzRadar

**GunzRadar** is a native Kotlin & Jetpack Compose defensive network-awareness Android application (`minSdk = 29`, targeting Android 10 / Redmi Note 7 through Android 16). It is strictly designed for inspecting the user's own device, nearby broadcast signals, public Wi-Fi safety, and home LAN devices.

## Features & Screens

1. **Wi-Fi Radar (`WifiRadarScreen`)**: Scans nearby access points via `WifiManager`, displaying SSID, BSSID, live signal strength meter (dBm), IEEE 802.11 channel/frequency, and parsed encryption standard (`WPA3`, `WPA2`, `WPA`, `WEP`, `Open`). Supports saving snapshots to Firestore.
2. **Bluetooth Radar (`BluetoothRadarScreen`)**: Scans nearby BLE peripherals via `BluetoothLeScanner`, displaying device name, MAC address, live signal meter, and estimated distance in meters (`BleDistanceEstimator`).
3. **Public Wi-Fi Shield (`WifiShieldScreen`)**: Audits the active Wi-Fi connection across 4 checks—wireless encryption, captive portal interception, DNS / Android Private DNS (DoT), and live HTTPS TLS X.509 certificate sanity—computing a `0–100` Safety Score with plain-language explanations.
4. **My Network (`MyNetworkScreen`)**: Inspects the user's own `/24` Wi-Fi subnet (`ConnectivityManager.getLinkProperties`, `/proc/net/arp`, `NsdManager` mDNS, and bounded coroutine reachability probes) and lets the user label & trust home devices in Firestore.

## Architecture

- **Pattern**: MVVM + Repository + Domain Analyzers (`ui/` -> `viewmodel/` -> `data/` & `domain/`)
- **Dependency Injection**: Hilt (`@HiltAndroidApp`, `@AndroidEntryPoint`, `@HiltViewModel`, `@AssistedInject` for user-scoped ViewModels, `AppModule`)
- **UI**: Material Design 3 with custom Cyber Dark neon cyan/purple theme (`#00F0FF` / `#A855F7`), Light mode option, `WindowWidthSizeClass` adaptive `NavigationBar` / `NavigationRail`, and `enableEdgeToEdge()`.
- **Localization (LTR & RTL)**: Complete `values/strings.xml` (English) and `values-ar/strings.xml` (Arabic) with live `LocalLayoutDirection` and localized `Configuration` switching.
- **Firebase & Offline Caching**:
  - **Authentication**: Google Sign-In via Jetpack `CredentialManager` (`GetSignInWithGoogleOption` + `GetGoogleIdOption`).
  - **Firestore**: Named enterprise database configured with `PersistentCacheSettings` (`CACHE_SIZE_UNLIMITED`) for offline-first access and zero-trust `firestore.rules` scoped strictly to `/users/{userId}/...`.
- **Daily Reminders**: `WorkManager` (`DailyReminderWorker`) + `NotificationCompat` channel with runtime `POST_NOTIFICATIONS` permission handling on Android 13+.

## Permissions & Pre-Prompt Rationale

GunzRadar displays an explicit in-app rationale card before requesting runtime permissions:
- `ACCESS_FINE_LOCATION` (and `NEARBY_WIFI_DEVICES` on API 33+): Required by Android to read Wi-Fi SSIDs, scan results, and local network info.
- `ACCESS_FINE_LOCATION` (API 29–30) / `BLUETOOTH_SCAN` & `BLUETOOTH_CONNECT` (API 31+): Required for BLE device discovery.
- `POST_NOTIFICATIONS` (API 33+): Optional daily Wi-Fi safety check reminders.

## Verification & Tests

- **JVM & Robolectric Unit Tests**: `gradle :app:testDebugUnitTest` (`NetworkAnalyzersTest.kt`, `ExampleRobolectricTest.kt`)
- **Firestore Security Rules Tests**: `FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js`
- **APK Build**: `gradle :app:assembleDebug`
