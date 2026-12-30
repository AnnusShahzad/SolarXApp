<div align="center">

<img src="docs/banner.png" alt="SolarX: real-time SolaX inverter monitor for Android" width="100%">

# SolarX

**A local Android instrument for SolaX inverters: live energy flow, History charts, telemetry details, and grid-import alerts with notification and alarm sound, all over LAN with no cloud account.**

[![CI](https://github.com/AnnusShahzad/SolarXApp/actions/workflows/ci.yml/badge.svg)](https://github.com/AnnusShahzad/SolarXApp/actions/workflows/ci.yml)
[![CodeQL](https://github.com/AnnusShahzad/SolarXApp/actions/workflows/codeql.yml/badge.svg)](https://github.com/AnnusShahzad/SolarXApp/actions/workflows/codeql.yml)
[![Release](https://img.shields.io/github/v/release/AnnusShahzad/SolarXApp)](https://github.com/AnnusShahzad/SolarXApp/releases/latest)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![PRs welcome](https://img.shields.io/badge/PRs-welcome-brightgreen.svg)](CONTRIBUTING.md)

[Download APK](https://github.com/AnnusShahzad/SolarXApp/releases/latest) · [Screenshots](#screenshots) · [Architecture](#architecture) · [Contributing](CONTRIBUTING.md) · [Changelog](CHANGELOG.md)

</div>

## Overview

SolaX inverters ship with a Pocket WiFi dongle that uploads data to the vendor cloud, where the app refreshes only every few minutes. The dongle also exposes a local HTTP API. SolarX talks to that API directly, so you see what your system is doing **right now**: panel output, battery charge or discharge when present, grid import or export, and house load. It works without an internet connection and needs no cloud account.

The UI follows a **Precision Energy Instrument** direction (see [`DESIGN.md`](DESIGN.md)): warm-stone light and deep-charcoal dark surfaces, crisp hairlines, and tabular numerals.

## Features

| Feature | What it does |
| --- | --- |
| **Live energy flow** | Four-node diamond (Solar, Battery when supported, Grid, Home) with directional captions and comet pulses. Tap a node to open that subsystem in Details. |
| **History** | Today's signed power curve with tap-to-inspect, labeled daily yield bars, and device alarm history fetched on demand. |
| **Grid import alert** | Banner on Home when import exceeds your watt threshold, plus a system notification and looping alarm sound until the condition clears. |
| **Typed poll interval** | Enter refresh cadence in milliseconds (500–60000). Updates follow that interval, including 500 ms when the dongle answers in time. Invalid values keep the last safe interval and notify you. |
| **Self-update** | On startup, checks GitHub Releases, downloads the matching ABI APK, and stays quiet if there is no internet. |
| **Appearance** | System, Light, or Dark theme, applied live. |
| **Details / telemetry** | Flat instrument sections for PV, battery (SOC gauge), signed grid exchange, EPS when present, and device info. |
| **Resilient polling** | Last reading stays on screen with an offline banner when the inverter drops; polling pauses in the background. |
| **Clear connection errors** | Separate messages for missing fields, invalid address, rejected serial, lockout, and unreachable host. |
| **Private by design** | No backend, analytics or cloud. The saved serial (dongle password) is excluded from backups and device transfers. |
| **Light and dark themes** | Material 3 instrument styling with accessibility labels on the diagram and status banners. |

## Screenshots

These images are copied from the [Paparazzi](app/src/test/java/io/github/annusshahzad/solarx/ui/ScreenshotTest.kt) golden files for release **1.4.0** (Precision Energy Instrument). CI keeps them in sync with the composables.

### Home (energy flow)

| Exporting, dark | Exporting, light | Grid import, light |
| --- | --- | --- |
| ![Home tab exporting, dark theme](docs/screenshots/home-exporting-dark.png) | ![Home tab exporting, light theme](docs/screenshots/home-exporting-light.png) | ![Home tab grid import sample, light theme](docs/screenshots/home-grid-import-light.png) |

### History

| Power curve, dark | Power curve, light | Daily yield, light |
| --- | --- | --- |
| ![History power curve, dark theme](docs/screenshots/history-power-dark.png) | ![History power curve, light theme](docs/screenshots/history-power-light.png) | ![History daily bars, light theme](docs/screenshots/history-daily-light.png) |

### Details and settings

| Details, dark | Details, light | Settings, dark |
| --- | --- | --- |
| ![Details telemetry, dark theme](docs/screenshots/details-dark.png) | ![Details telemetry, light theme](docs/screenshots/details-light.png) | ![Settings, dark theme](docs/screenshots/settings-dark.png) |

| Settings, light | Connect, light | Connect, dark |
| --- | --- | --- |
| ![Settings, light theme](docs/screenshots/settings-light.png) | ![LAN setup, light theme](docs/screenshots/login-light.png) | ![LAN setup, dark theme](docs/screenshots/login-dark.png) |

## Tech stack

- **Language & UI:** Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **Architecture:** MVVM with unidirectional data flow, `StateFlow`, Kotlin coroutines and lifecycle-aware collection
- **Networking:** OkHttp with LAN-tuned timeouts, `org.json`
- **Storage:** SharedPreferences for settings; SQLite for local power and daily energy history
- **Testing:** JUnit 4, OkHttp MockWebServer, Paparazzi screenshot tests
- **Tooling:** Gradle Kotlin DSL with a version catalog, R8, Android lint, GitHub Actions, CodeQL, Dependabot

## Architecture

```mermaid
flowchart LR
    subgraph UI["UI (Jetpack Compose)"]
        Login["LoginScreen"]
        Home["Home · History · Details · Settings"]
    end
    subgraph VM["ViewModels"]
        LVM["LoginViewModel"]
        MVM["MonitorViewModel<br/>polls while visible"]
    end
    subgraph Data["Data layer"]
        Client["InverterClient<br/>OkHttp + protocols"]
        Catalog["InverterCatalog<br/>assets"]
        History["HistoryRepository"]
        Settings["SettingsRepository"]
        Alerts["AlertNotifier"]
    end
    Dongle[("SolaX Pocket WiFi<br/>LAN HTTP/HTTPS")]

    Login -- events --> LVM -- state --> Login
    Home -- events --> MVM -- StateFlow --> Home
    LVM & MVM --> Client --> Dongle
    Client --> Catalog
    MVM --> History
    LVM & MVM --> Settings
    MVM --> Alerts
```

- **Screens are stateless.** Each `*Screen` composable receives a state object and callbacks; only thin `*Route` wrappers touch ViewModels.
- **One poller, lifecycle-aware.** `MonitorViewModel` exposes a single `StateFlow` with `stateIn(WhileSubscribed(5 s))`. Tabs share it; polling stops shortly after the app leaves the screen. The next poll starts on the user interval, not interval plus request time.
- **Failures are data, not crashes.** Network errors keep the last reading. A `401` tries one saved-credential re-login; a rejected password or lockout still stops polling.

```
app/src/main/java/io/github/annusshahzad/solarx/
├── data/                  # Client, catalog, history, settings, crypto, formulas
├── notify/                # System notifications and alarm ringtone
├── ui/
│   ├── login/             # LAN setup screen
│   ├── monitor/           # Home, History, Details, Settings, flow diagram
│   └── theme/             # Precision Energy Instrument tokens
├── MainActivity.kt
└── SolarXApplication.kt
```

### How the inverter API works

The dongle accepts local form or JSON posts depending on firmware generation. SolarX discovers the protocol at login and then polls real-time registers. If the session token expires, the app re-logins once with the saved password. In EPS / islanded mode the Grid tile reports backup supply instead of export. Capability maps and register formulas live under `app/src/main/assets/` and [`InverterCatalog.kt`](app/src/main/java/io/github/annusshahzad/solarx/data/InverterCatalog.kt).

## Getting started

### Install the app

1. Download the latest APK for your phone from [Releases](https://github.com/AnnusShahzad/SolarXApp/releases/latest) (`arm64-v8a` for almost all current phones; `armeabi-v7a`, `x86`, or `x86_64` if needed) and install it on an Android 10+ phone. After that first install, SolarX checks GitHub on startup and can update itself.
2. Connect the phone to the same Wi-Fi network as the inverter's Pocket WiFi dongle. You can also join the dongle's own access point, where it is reachable at `192.168.10.10`.
3. Enter the dongle's IP address and the serial number printed on its label, then tap **Connect locally**.
4. Allow notifications if you want grid-import alerts and poll-interval validation notices (Android 13+).

### Build from source

Requires Android Studio (or the Android SDK with platform 37) and JDK 21+.

```bash
git clone https://github.com/AnnusShahzad/SolarXApp.git
cd SolarXApp
./gradlew installDebug   # build and install on a connected device
```

## Testing

```bash
./gradlew testDebugUnitTest    # unit tests
./gradlew verifyPaparazziDebug # unit tests + screenshot comparison
./gradlew lintDebug            # Android lint
```

- **Register decoding and catalog:** formulas and capability maps against fixtures.
- **HTTP client:** MockWebServer verifies form bodies and error surfacing.
- **UI logic:** login validation, grid-alert triggering, poll-interval parsing, theme mode.
- **Screenshots:** Login, Dashboard, History, Details, and Settings in light and dark.

CI runs these plus a debug build on every push and pull request; CodeQL scans weekly.

## Releases

Releases follow [Semantic Versioning](https://semver.org/) and are listed in the [changelog](CHANGELOG.md). Pushing a tag such as `v1.4.0` runs the [release workflow](.github/workflows/release.yml), which runs the checks, builds minified per-ABI APKs signed with the project key (repository secrets), writes `SHA256SUMS.txt`, and attaches them to a GitHub release. Release notes are extracted automatically from the matching `CHANGELOG.md` section.

## Contributing

Contributions are welcome, especially reports from owners of other SolaX models. See [CONTRIBUTING.md](CONTRIBUTING.md) for setup and guidelines, and please follow the [Code of Conduct](CODE_OF_CONDUCT.md). To report a vulnerability, see [SECURITY.md](SECURITY.md).

## License

Released under the [MIT License](LICENSE).

SolarX is an independent project. It is not affiliated with or endorsed by SolaX Power, and "SolaX" is used only to describe which inverters the app works with.
