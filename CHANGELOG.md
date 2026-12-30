# Changelog

All notable changes to this project are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [1.4.0] - 2026-12-30

GitHub self-update, per-ABI APKs, saved-credential session recovery, millisecond polling, and EPS grid-export fix.

### Added
- Startup check against GitHub Releases that downloads the matching ABI APK, resumes interrupted downloads, verifies SHA-256, and stays silent when the phone has no internet.
- Per-ABI release APKs for `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`, plus `SHA256SUMS.txt`.

### Changed
- The password/serial field keeps the characters and letter case the user typed.
- An expired local session re-logins once with the saved credentials instead of asking the user to sign in again.
- Real-time polling uses a fixed millisecond cadence and publishes each snapshot before history is written.
- Release APKs are split by ABI and ship subset Inter fonts so each download is smaller.
- README install and release instructions describe the per-ABI APKs and startup self-update.

### Fixed
- EPS / islanded mode no longer labels leftover meter or backup watts as Export to Grid.

## [1.3.0] - 2026-12-18

Precision Energy Instrument redesign, richer local protocols, History tab, typed poll interval, and grid-import notifications with alarm sound.

### Added
- Design system document (`DESIGN.md`) for the Precision Energy Instrument look: warm-stone light, deep-charcoal dark, hairline panels, tabular numerals.
- History tab with today's signed power curve (tap to inspect), labeled daily yield bars, and device alarm history with on-demand fetch.
- Four-node energy flow (Solar, Battery when present, Grid, Home) with directional captions, reduced-motion support, and per-node TalkBack that jumps to the matching Details section.
- Multi-protocol local client support (including G5 Local JSON), inverter capability catalog assets, register formula evaluation, and AES payload helpers where the dongle requires them.
- Local SQLite history for power samples and daily energy totals, with a clear-history action in Settings.
- Appearance setting for System / Light / Dark theme, applied live without restarting the app.
- Typed refresh interval in milliseconds (500–60000). Invalid input keeps the last safe value and posts a system notification.
- Grid import alert now also posts a high-priority notification and plays a looping alarm ringtone until import falls below the threshold or the alert is turned off.
- Notification permission request on Android 13+ when enabling alerts or editing the poll interval.
- Expanded Paparazzi coverage for light and dark Login, Dashboard, History, Details, and Settings.

### Changed
- Login, Dashboard, Details, and Settings redesigned as flat instrument panels (no sky gradients, frosted glass, nested yield cards, or colored left stripes).
- Polling cadence is stored in milliseconds; legacy second-based preferences migrate automatically.
- Settings copy and layout updated for monitoring, appearance, connected inverter, and data actions.
- README architecture, feature tables, and `docs/screenshots/` marketing images updated for the 1.3.0 Paparazzi goldens (Home, History, Details, Settings, Login).

### Fixed
- Status and alerts no longer rely on color alone; live status uses a label with a semantic indicator.

## [1.2.0] - 2026-10-21

### Added
- New logo: an amber sun with a lightning bolt, as an adaptive launcher icon with a monochrome layer for themed icons.
- Animated splash screen on Android 12+ (the sun swells in, the rays spin out and the bolt strikes), with a static logo on Android 10 and 11.
- Repository banner and logo images.

### Changed
- More breathing room in the dashboard: tiles keep clear of the panel's corners, tile text has more side margin, and the summary cards and banners have more padding.
- Upgraded the toolchain: Gradle 9.8, Android Gradle Plugin 9.4 with built-in Kotlin, Kotlin 2.4 with the Compose compiler plugin, compileSdk 37 and targetSdk 36. Android 10 (API 29) is still the minimum.
- Upgraded AndroidX (Compose BOM 2026.09, Core 1.19, Lifecycle 2.11, Activity 1.13, Navigation 2.10), OkHttp 5.5 and Paparazzi 2.0.
- CI and releases build with JDK 21.

## [1.1.0] - 2026-10-21

Polish from testing on a real phone and inverter.

### Changed
- Dashboard tiles now show their name and reading inside the icon, and the flow dots stay on the wires between tiles instead of sliding underneath them.
- Complete warm colour scheme for light and dark themes; no default purple left on buttons, switches or the navigation bar.
- Details tab shows each reading large and bold, and Settings has the same header as Details.
- The connection screen is centred and keeps a comfortable width in landscape.

### Fixed
- Diagram tiles overlapped at large system font sizes; they now scale with the font but never exceed the available space.
- The dashboard, details and settings could be cut off in landscape; they now scroll.
- The keyboard stayed open after tapping Connect and hid error messages.
- The keyboard's Done key didn't save the alert threshold.
- The keyboard learned and suggested the Pocket WiFi serial; the field now uses a password keyboard.
- Long navigation labels wrapped onto two lines at the largest font size.
- The window flashed white when the app opened in dark mode.

## [1.0.0] - 2026-10-21

First public release.

### Added
- Live dashboard that polls the inverter every second, with an animated energy-flow diagram showing solar, grid and home load.
- Details tab listing grid exchange, solar output and home load.
- Grid power alert: a warning banner when the house draws more than a configurable number of watts from the grid. Settings are saved across launches.
- "Change inverter" option to connect to a different dongle without reinstalling.
- Clear error messages on the connection screen for missing fields, invalid addresses, a wrong serial, and an unreachable inverter.
- Offline banner that keeps the last reading on screen while the inverter is unreachable.
- Dark theme and accessibility labels for the diagram and status banners.
- Unit tests for the register decoding, HTTP client and UI logic, and Paparazzi screenshot tests for every screen.
- CI (unit tests, screenshot tests, lint, build), CodeQL scanning, Dependabot, and a tag-driven release workflow that publishes the APK.

### Fixed
- Home load on the details screen was solar plus grid instead of solar minus grid export.
- A new ViewModel and HTTP client were created on every recomposition, leaking connections; polling now runs in one ViewModel and pauses when the app is in the background.
- The diagram's paths grew on every recomposition.
- The connection screen only reported timeouts; other network failures failed silently.
- Pressing back on the dashboard returned to the connection screen.

### Changed
- Application ID changed from `com.example.solarx` to `io.github.annusshahzad.solarx`.
- Replaced Retrofit, Ktor and Gson with a single OkHttp client with LAN-friendly timeouts.
- Release builds are minified with R8, reducing the APK from 19.8 MB to about 2.3 MB.
- The saved serial number is excluded from backups and device transfers.

[Unreleased]: https://github.com/AnnusShahzad/SolarXApp/compare/v1.4.0...HEAD
[1.4.0]: https://github.com/AnnusShahzad/SolarXApp/compare/v1.3.0...v1.4.0
[1.3.0]: https://github.com/AnnusShahzad/SolarXApp/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/AnnusShahzad/SolarXApp/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/AnnusShahzad/SolarXApp/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/AnnusShahzad/SolarXApp/releases/tag/v1.0.0
