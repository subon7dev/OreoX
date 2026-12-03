# OreoX Browser

**OreoX** is an ultra-lightweight, privacy-first Android browser built on Chromium/WebView, featuring **Google Search with no filter**, **built-in Ad & Popup blocking**, and **Free Public VPN access**.

## Features

- **Google-Based, Zero Filter**: Defaults to Google (`safe=off`) with SafeSearch disabled and zero content filtering.
- **No Ads & No Popups**:
  - Host-level request interception (`AdBlocker.kt`) blocks ad networks, trackers, and redirect domains with 0ms overhead.
  - Strict popup blocking (`setSupportMultipleWindows(false)`, `window.open` neutralization, and cosmetic CSS ad-hiding).
  - Live blocked ads/popups counter in the top bar.
- **Free VPN & Privacy Shield**:
  - Built-in Android `VpnService` (`OreoXVpnService`) with unfiltered privacy DNS (`1.1.1.1` / `9.9.9.9`).
  - Live **VPNGate** free public server browser (`VpnGateRepository.kt`) with one-tap `.ovpn` config export/sharing.
- **Lightweight & Fast**:
  - Minimal dependencies, dark AMOLED UI, multi-tab support, Desktop Mode toggle, and 1-tap Cache/Cookie wipe.

## Project Structure

```
OreoX/
├── .github/workflows/android-ci.yml   # Automated APK build on GitHub Actions
├── app/src/main/java/com/oreox/browser/
│   ├── MainActivity.kt                # Browser UI, tabs, Google (no filter) omnibox
│   ├── AdBlocker.kt                   # Host-based + JS cosmetic ad/popup blocker
│   ├── OreoXVpnService.kt             # Built-in Android VpnService (unfiltered DNS)
│   ├── VpnGateRepository.kt           # Live free public VPN server fetcher (VPNGate)
│   └── VpnBottomSheet.kt              # VPN Shield toggle & server list sheet
└── app/src/main/res/                  # Dark theme, layouts, vector icons
```

## Build APK

### Via GitHub Actions (Recommended)
Every push to `main` automatically builds `app-debug.apk` and uploads it under **Actions → OreoX-debug-apk**.

### Locally
```bash
gradle assembleDebug
```

## License
MIT
