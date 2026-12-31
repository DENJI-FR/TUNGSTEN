# Tungsten (Atomic No. 74 • W)

**Tungsten** is an open-source, zero-root Android hardware/software telemetry monitor and customizable native internet speedtest designed with an ultra-clean **Nothing OS**-inspired monochrome, OLED-black, and dot-matrix aesthetic.

[![Download Latest APK](https://img.shields.io/badge/Download-Tungsten%20v2.3.0%20APK-D71921?style=for-the-badge)](https://github.com/DENJI-FR/TUNGSTEN/raw/v2.3.0/releases/Tungsten-v2.3.0-debug.apk)

---

## Core Features

### 1. Real-Time Hardware & Software Telemetry (`Overview` + `Device` Hub)
- **Multi-Source Battery Health & Capacity (`BatteryHealthEstimator`)**: Reads `PowerProfile` / sysfs `charge_full_design` (with persistent DataStore manual mAh override), prioritizes Tier 1 sysfs `charge_full` / full-charge `CHARGE_COUNTER` / `EXTRA_CYCLE_COUNT`, and falls back to event-driven `ACTION_BATTERY_CHANGED` clean-session calibration with outlier-filtered weighted median aggregation and confidence indicators (`Exact (System)`, `High Confidence`, `Calibrating`).
- **App Cache Scanner & 1-Click Cleaner (`CacheScanner` + `CacheCleaner`)**: Uses Android's real `StorageStatsManager` API (`PACKAGE_USAGE_STATS`) to measure exact reclaimable per-app cache, data, and APK sizes sorted largest-first, with live search, system-app filtering, a breakdown sheet, instant 1-click system-wide cache trimming via **Shizuku** (`pm trim-caches`) + verified before/after diff, and an honest **Guided Sequential Clear** / App Info flow for non-Shizuku devices.
- **Processor & SoC**: Live CPU utilization (`/proc/stat` + scaling fallback), SoC model, ABI & 64-bit status, per-core frequencies & governors, and an on-demand 2.5s multi-threaded **CPU Burst Probe**.
- **Memory & Storage**: Physical RAM usage, low-RAM thresholds, JVM/native heap allocation, kernel cache/swap, and mounted `StatFs` partitions with LED dot-bar meters.
- **Display & GPU**: OpenGL ES GPU renderer/vendor/version probe (`EGL14`/`GLES20`), screen resolution, DPI, refresh rates, HDR capabilities, and wide color gamut status.
- **Power & Thermal**: Battery percentage, charging source, health, temperature, voltage, live current (mA/A) & wattage (W), cycle count (API 34+), Android `PowerManager` thermal status & 10s headroom, and kernel thermal zones.
- **System & Network**: Android release/API level, security patch, kernel, bootloader, radio baseband, boot uptime vs. deep sleep, ADB/developer flags, live RX/TX throughput (`TrafficStats`), Wi-Fi standard/RSSI/link speed, and cellular state.
- **Sensors**: Live streaming readouts (accelerometer, gyroscope, magnetometer, ambient light, barometer, proximity) + searchable hardware sensor catalog + 1-tap JSON report export.

### 2. Customizable Native Internet Speedtest (`Speed`)
- **Dot-Matrix Arc Gauge**: Minimal radial LED dot-matrix speedometer with live curve, peak tracking, and phase progress.
- **Modes & Tuning**: `Full Suite`, `Ping & Jitter`, `Download Only`, `Upload Only`; `1–8` parallel streams, `5–30s` phase duration, `10–100 MB` download & `2–25 MB` upload payloads, `5–20` ping probes, TCP slow-start warmup discard, selectable units (`Mbps`, `MB/s`, `Kbps`), Cloudflare or custom endpoints, and persistent history.

### 3. Nothing OS Aesthetic & Studio (`Settings`)
- **Nothing Style (Default)**: Pure `#000000` OLED canvas, crisp `#0B0B0D` matte cards with hairline borders, custom 5×7 dot-matrix `TUNGSTEN` wordmark & Glyph pulse ring, and Nothing Red (`#D71921`) highlights.
- **Full Customization**: Switch anytime between **Nothing Style**, **Liquid Glass**, and **Material 3** (Dynamic Color), dial any shade via the **HSV Color Circle Picker**, and adjust tile sizing, corner radii, glass translucency, motion speed, and Nothing Quick Settings **Stats Tile** pinning.

### 4. Secret Element 74 (Wolfram) Easter Eggs
- Tap the **Tungsten** header (or the Glyph pulse ring) **5 times** — or search `74` / `wolfram` / `tungsten` in the Sensors tab — to unlock the **Wolfram Secret Lab** with real science facts and the **3,422 °C Filament Glow** theme.

---

## Installation

1. Download **[Tungsten-v2.3.0-debug.apk](https://github.com/DENJI-FR/TUNGSTEN/raw/v2.3.0/releases/Tungsten-v2.3.0-debug.apk)** on your Android phone (Android 8.0 / API 26+).
2. Open the APK and allow **Install unknown apps** if prompted.
3. Or install via ADB:
   ```bash
   adb install Tungsten-v2.3.0-debug.apk
   ```

## Build from Source

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```
