# Tungsten

**Tungsten** (formerly PhonePulse) is a native Android (Kotlin + Jetpack Compose + Material 3) hardware/software diagnostics, customizable internet speedtest, and zero-root on-device VPN firewall application.

## Download APK

- **Latest APK (v1.2.0)**: [Tungsten-v1.2.0-debug.apk](https://github.com/DENJI-FR/PhonePulse/raw/v1.2.0/releases/Tungsten-v1.2.0-debug.apk) (Android 8.0+ / API 26+)

## Features

- **Nothing OS / Android Quick Settings Tiles**:
  - **Tungsten VPN**: Toggle the VPN Firewall directly from Quick Settings with live blocked-packet counts (plus one-tap pinning from the Firewall tab on Android 13+).
  - **Tungsten Stats**: Live battery %, temperature, and RAM % right in Quick Settings.
  - **Launcher Shortcuts**: Long-press the Tungsten icon to jump straight to Speedtest or Firewall.
- **Anti-Leak Local VPN Firewall (`VpnService`)**:
  - **IPv6 & 5G+ Sinkhole (`::/0` + `AAAA` guard)**, **Browser DoH Bypass Blocking**, and **Socket Bypass Disabled (`allowBypass` OFF by default)**.
  - Transparent intentional local architecture: no remote proxy server — allowed IPv4 traffic exits directly via your carrier/Wi-Fi IP while DNS, IPv6, DoH, trackers, and blocked apps are intercepted locally. Switch to **Kill-Switch Lockdown** for a full zero-leak blackhole.
- **Customizable Native Speedtest**: Multi-threaded HTTP download/upload & ping/jitter/packet-loss suite with configurable endpoints, threads (`1–8`), duration (`5–30s`), payload sizes, units (`Mbps`, `MB/s`, `Kbps`), animated speedometer gauge, and history.
- **Unified Device Hub**: Real-time `Hardware`, `Power`, `System`, and `Sensors` telemetry with fluid OLED animations.

## Build from Source

```bash
./gradlew testDebugUnitTest assembleDebug
```
