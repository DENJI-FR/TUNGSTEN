# Tungsten (Atomic No. 74 • W)

**Tungsten** is an open-source, zero-root native Android diagnostics, customizable internet speedtest, and local `VpnService` firewall application built with **Kotlin**, **Jetpack Compose**, and **Material 3**.

[![Download Latest APK](https://img.shields.io/badge/Download-Tungsten%20v1.4.0%20APK-38BDF8?style=for-the-badge)](https://github.com/DENJI-FR/PhonePulse/raw/v1.4.0/releases/Tungsten-v1.4.0-debug.apk)

---

## Core Features

### 1. Real-Time Hardware & Software Diagnostics (`Overview` + `Device` Hub)
- **Processor & SoC**: Live CPU utilization (`/proc/stat` + scaling fallback), SoC model, ABI & 64-bit status, per-core frequencies & governors, and an on-demand 2.5s multi-threaded **CPU Burst Probe**.
- **Memory & Storage**: Physical RAM usage, low-RAM thresholds, JVM/native heap allocation, kernel cache/swap, and mounted `StatFs` storage partitions.
- **Display & GPU**: OpenGL ES GPU renderer/vendor/version probe (`EGL14`/`GLES20`), screen resolution, DPI, refresh rates, HDR capabilities, and wide color gamut status.
- **Power & Thermal**: Battery percentage, charging source, health, temperature, voltage, live current (mA/A) & wattage (W), cycle count (API 34+), Android `PowerManager` thermal status & 10s headroom, and kernel thermal zones.
- **System & Network**: Android release/API level, security patch, kernel, bootloader, radio baseband, boot uptime vs. deep sleep, ADB/developer flags, live RX/TX throughput (`TrafficStats`), Wi-Fi standard/RSSI/link speed, and cellular state.
- **Sensors**: Live streaming readouts (accelerometer, gyroscope, magnetometer, ambient light, barometer, proximity) + searchable hardware sensor catalog + 1-tap JSON report export.

### 2. Customizable Native Internet Speedtest (`Speed`)
- **Modes**: `Full Suite`, `Ping & Jitter`, `Download Only`, `Upload Only`.
- **Endpoints**: Cloudflare Global Edge, Cloudflare `1.1.1.1`, or **Custom URLs** (ping, download, upload).
- **Tuning**: `1–8` parallel streams, `5–30s` phase duration, `10–100 MB` download & `2–25 MB` upload payloads, `5–20` ping probes, TCP slow-start warmup discard, selectable units (`Mbps`, `MB/s`, `Kbps`), animated arc gauge, and persistent history.

### 3. Resilient Local VPN Firewall & Encrypted DoH Shield (`Shield`)
- **5G+ / Jio True5G Compatible**: Uses **Encrypted DNS-over-HTTPS (RFC 8484)** over port 443 (`AdGuard`, `Cloudflare Security`, `Cloudflare 1.1.1.1`, `DNS.SB`, `Mullvad`, `Google`), plus IPv6 & IPv4 UDP/53 forwarding, 60s sub-millisecond DNS cache, instant `TCP SYN -> RST|ACK` handling for Android Private DNS (`853`), and **Automatic Healthy Failover**.
- **4 Firewall Modes**: `NetShield Encrypted DNS`, `Per-App Blocklist`, `Per-App Allowlist`, and `Kill-Switch Lockdown`.
- **Privacy & Leak Protection**: NetShield ad/tracker/telemetry/DoH-canary filtering, custom domain blocklist, `allowBypass` disabled by default, live traffic logs, and an in-app **Test Connectivity, DoH & DNS** diagnostic check.
  > *Note: Tungsten operates locally on-device with no remote exit servers; allowed traffic uses your carrier/Wi-Fi IP while DNS queries are encrypted and blocked apps/trackers are stopped locally.*

### 4. Nothing OS Quick Settings & Shortcuts
- **Native Quick Settings Tiles**: **Tungsten VPN** (1-tap shield toggle + blocked counter) and **Tungsten Stats** (live battery %, temp, RAM %).
- **One-Tap Pinning**: Pin tiles directly from inside the app on Android 13+ / Nothing OS, plus launcher long-press shortcuts to Speedtest & Firewall.

### 5. All-in-One `Settings` & HSV Color Circle Studio
- **Design Styles**: Switch live between **Liquid Glass**, **Nothing Style** (pure `#000000` OLED + monospace), and **Material 3** (with Material You Dynamic Color).
- **Interactive Color Circle Picker**: Choose any hue and shade (`#RRGGBB`) via the full HSV color wheel + brightness slider.
- **Granular Controls**: Tile size (`Compact`, `Standard`, `Large`), corner geometry (`Sharp`, `Balanced`, `Soft Pill`), glass translucency (`0–100%`), animation speed, and quick access to every app feature.

### 6. Secret Element 74 (Wolfram) Easter Eggs
- Tap the **Tungsten** header (or the Overview wave emblem) **5 times** — or search `74` / `wolfram` / `tungsten` in the Sensors tab — to unlock the **Wolfram Secret Lab** with real science facts and the **3,422 °C Filament Glow** theme!

---

## Installation

1. Download **[Tungsten-v1.4.0-debug.apk](https://github.com/DENJI-FR/PhonePulse/raw/v1.4.0/releases/Tungsten-v1.4.0-debug.apk)** on your Android phone (Android 8.0 / API 26+).
2. Open the APK and allow **Install unknown apps** if prompted.
3. Or install via ADB:
   ```bash
   adb install Tungsten-v1.4.0-debug.apk
   ```

## Build from Source

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```
