<div align="center">
  <img src="./app/src/main/res/drawable/ic_launcher_logo.png" width="96" alt="LunBooster Logo" />
  <h1>LunBooster</h1>
  <p>A lightweight Android game booster built with Kotlin and Jetpack Compose.</p>

  <p>
    <a href="https://github.com/jochris/LunBooster/releases/latest">
      <img src="https://img.shields.io/github/v/release/jochris/LunBooster?style=flat-square&color=e63946" alt="Latest Release" />
    </a>
    <a href="https://github.com/jochris/LunBooster/releases">
      <img src="https://img.shields.io/github/downloads/jochris/LunBooster/total?style=flat-square&color=457b9d" alt="Downloads" />
    </a>
    <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3ddc84?style=flat-square&logo=android&logoColor=white" alt="Android 7.0+" />
    <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  </p>

  <p>
    <a href="https://github.com/jochris/LunBooster/releases/latest"><strong>Download Latest APK</strong></a>
  </p>
</div>

---

## Features

- **Real-time Telemetry** — Monitor RAM usage, CPU load, battery level, temperature, and storage directly from the dashboard.
- **Smart Auto-Boost & Game Profiles** — Automatically detect launched games and apply per-game optimization profiles.
- **Floating Overlay & Edge Sidebar** — Quick access while in-game to boost controls, session stats, and freeform quick-chat shortcuts.
- **In-Game HUD Tools** — Toggleable Mini HUD (FPS/Ping), customizable Crosshair overlay, and Screen Brightness Lock.
- **Focus Mode & Thermal Alerts** — Mute distracting notifications with Do Not Disturb during gaming sessions and get alerts when device temperature rises.
- **System Integration** — Home screen telemetry widget, Quick Settings tile, custom app icon support, and an in-app GitHub update checker.
- **Multilingual UI** — Supports English and Indonesian.

## Installation

1. Download the latest `LunBooster.apk` from the [Releases](https://github.com/jochris/LunBooster/releases/latest) page.
2. Install the APK on your Android device (Android 7.0 / API 24 or higher).
3. Grant the optional permissions inside the app depending on which features you want to use.

## Permissions

LunBooster only requests permissions required for its features:

| Permission | Purpose |
| :--- | :--- |
| **Usage Access** | Detect active foreground games for Smart Auto-Boost and session tracking. |
| **Display Over Other Apps** | Show the floating edge sidebar, Mini HUD, and custom crosshair on top of games. |
| **Do Not Disturb Access** | Enable Focus Mode to silence notifications while playing. |
| **Modify System Settings** | Lock screen brightness during gameplay. |
| **Notifications** | Show active booster status, thermal warnings, and update notifications. |

## Build from Source

**Requirements:** JDK 21 and Android SDK (API 36).

```bash
git clone https://github.com/jochris/LunBooster.git
cd LunBooster
./gradlew assembleDebug
```

The debug APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`.
