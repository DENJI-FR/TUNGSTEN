# Tungsten

**Tungsten** is a native Android (Kotlin + Jetpack Compose + Material 3) hardware/software diagnostics, customizable internet speedtest, and zero-root on-device VPN firewall application.

## Download APK

- **Latest APK (v1.3.0)**: [Tungsten-v1.3.0-debug.apk](https://github.com/DENJI-FR/PhonePulse/raw/v1.3.0/releases/Tungsten-v1.3.0-debug.apk) (Android 8.0+ / API 26+)

## Features

- **Metallic Tungsten `W` Icon & Adaptive Monochrome Layer**: Pure black adaptive icon with metallic silver split `W` emblem and Android 13+ themed icon support.
- **All-in-One `Settings` & Theme Engine**:
  - Switch live between **Liquid Glass**, **Nothing Style**, and **Material 3** (plus Material You Dynamic Color on Android 12+).
  - Customize **Tile Size** (`Compact`, `Standard`, `Large`), **Corner Geometry** (`Sharp`, `Balanced`, `Soft Pill`), **Glass & Card Translucency** (`0%–100%`), **Accent Color**, **Animation Speed**, and **Nothing-style Monospace Headings**, plus quick-access toggles for all app features in one place.
- **5G+ / Jio True5G-Compatible Local VPN Firewall (`VpnService`)**:
  - Supports **NetShield DNS Filter** (IPv4 & IPv6 UDP/53 interception with regional privacy DNS presets in Switzerland, Sweden, Germany, Cyprus, and Global Anycast — without blackholing 5G+ data or Private DNS), **Per-App Blocklist**, **Per-App Allowlist**, and **Kill-Switch Lockdown**.
  - Includes a live **Test Connectivity & DNS** diagnostic check inside the Shield tab.
  - *Note*: Runs strictly on-device with no remote exit servers; public IP masking requires an external VPN server.
- **Nothing OS Quick Settings Tiles**: One-tap pin **Tungsten VPN** & **Tungsten Stats** tiles into Quick Settings + launcher long-press shortcuts.
- **Customizable Native Speedtest & Device Telemetry Hub**: Multi-threaded speedtest + real-time Hardware, Power, System, and Sensor monitoring.

## Build from Source

```bash
./gradlew testDebugUnitTest assembleDebug
```
