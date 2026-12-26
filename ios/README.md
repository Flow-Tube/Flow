# Flow for iOS (Native SwiftUI + Liquid Glass)

Native iOS port of Flow built entirely with Apple frameworks (`SwiftUI`, `AVPlayer`, `AVPictureInPictureController`, `AVRoutePickerView`, `MPNowPlayingInfoCenter`, `CryptoKit`, `LocalAuthentication`) and zero third-party Swift dependencies.

## Features Included
- **Ad-free playback** with zero Google account and zero tracking (direct InnerTube extraction).
- **Native iOS 26+ Liquid Glass UI** (`TabView` with floating search orb, `.tabBarMinimizeBehavior(.onScrollDown)`, `.tabViewBottomAccessory` mini player, `.glassEffect()`, `GlassEffectContainer`, `.buttonStyle(.glass)`), with automatic `.ultraThinMaterial` fallback on iOS 18–25.
- **Background audio & lock screen controls** + **Picture-in-Picture (PiP)** + **AirPlay**.
- **Video & Music hubs**, live autocomplete search, Shorts vertical feed, Channels, Playlists, Comments, Chapters, and Queue reordering.
- **Privacy-preserving SponsorBlock** (SHA-256 4-char hash prefix via `CryptoKit` — auto-skip, auto-mute, skip button, seek bar markers).
- **DeArrow** community titles/thumbnails, **Return YouTube Dislike**, and **LRCLIB** synchronized lyrics.
- **FlowNeuroEngine** on-device recommendations (exact Flow Android scoring constants, time-of-day buckets, EMA channel affinity, diversity penalty, taste transparency dashboard).
- **Offline single-file downloads** (MP4 / M4A) with cached SponsorBlock segments.
- **11 Flow themes**, **Face ID App Lock**, and full **JSON backup export/import**.

## Build & Auto-Release the `.ipa` on GitHub Actions
1. Push commits touching `ios/` or `.github/workflows/ios.yml` to `feat/ios-liquid-glass` or `main` (or trigger **iOS IPA Build & Release** manually from the **Actions** tab).
2. Each run automatically bumps the app version (`3.0.<run_number>`), builds `Flow-iOS-3.0.<run_number>-<sha>.ipa` + `checksums.txt`, uploads it as an Actions artifact, and creates a new tagged GitHub Release (`ios-v3.0.<run_number>-<sha>`, marked `--latest=false` so Android's latest release stays untouched).
3. Download the `.ipa` directly from the repository's **Releases** page.

## Install with Sideloadly
1. Open **Sideloadly** on Windows or macOS and connect your iPhone over USB (or Wi-Fi).
2. Drag `Flow-iOS-unsigned.ipa` into Sideloadly.
3. Enter your Apple ID (free Apple ID works; re-sign every 7 days) and click **Start**.
4. On iPhone: **Settings → General → VPN & Device Management → Trust** your Apple ID certificate.
5. Note: On iOS 16+, enable **Settings → Privacy & Security → Developer Mode**.

## Known Differences vs Android
- `AVPlayer` plays **HLS** (adaptive, up to 1080p+), progressive **MP4**, and **M4A/AAC** audio natively. WebM/Opus adaptive streams and raw YouTube SABR require remuxing or FFmpeg/VLCKit in a future update.
- In-app self-updater, Chromecast (AirPlay replaces it), Android TV UI, Home Screen Widgets (WidgetKit), and `sync2` LAN/CryptoKit sync are not included yet in this phase.
- The existing Android project is completely untouched.
