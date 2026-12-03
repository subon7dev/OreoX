# OreoX Browser

**OreoX** is an open-source, lightweight, privacy-focused Android browser built with Kotlin and Android WebView, featuring a dark **Liquid Glass** interface, native ad and popup protection, and an integrated DNS privacy shield.

## Features

- **Liquid Glass Dark UI**:
  - Pure `#000000` backdrop with slowly drifting blurred slate/silver blobs (`DriftingBlobsView`).
  - Reusable optical `GlassSurfaceView` with translucent gradients, pointer-tracking specular highlights, spring animations, and reduced-motion support.
  - Floating bottom navigation bar, expanding address pill with live suggestions, Start Page favorites grid, and a 2-column animated tab switcher.
- **Native Ad, Tracker & Popup Blocker (`AdBlocker.kt`)**:
  - Hostname and subdomain-level request interception in `WebViewClient.shouldInterceptRequest()`.
  - Strict popup protection (`window.open()` interception + `WebChromeClient.onCreateWindow()` blocking).
  - Throttled `MutationObserver` cosmetic filtering to hide dynamic ad containers without affecting legitimate content.
  - Thread-safe session & lifetime statistics (`BlockingPreferences.kt`).
- **Privacy & Protection Settings**:
  - Dedicated settings sheet to toggle **Ad Blocker**, **Popup Blocker**, and **Cosmetic Filtering** in real time, inspect blocked counts, and reset statistics.
- **DNS Privacy Shield & VPNGate Client**:
  - Built-in Android `VpnService` (`OreoXVpnService`) with privacy DNS (`1.1.1.1` / `9.9.9.9`).
  - Public **VPNGate** academic relay directory browser (`VpnGateRepository.kt`) with `.ovpn` configuration export.

## Build APK

Every push to `main` automatically builds the debug APK via GitHub Actions (`.github/workflows/android-ci.yml`) and uploads `OreoX-debug-apk` under the **Actions** tab.

## License

MIT License — see [LICENSE](LICENSE) for details.
