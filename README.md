# Tungsten (Atomic No. 74 • W)

**Tungsten** is an open-source, zero-root native Android diagnostics, customizable internet speedtest, and local `VpnService` firewall application built with **Kotlin**, **Jetpack Compose**, and **Material 3**.

[![Download Latest APK](https://img.shields.io/badge/Download-Tungsten%20v2.0.0%20APK-38BDF8?style=for-the-badge)](https://github.com/DENJI-FR/PhonePulse/raw/v2.0.0/releases/Tungsten-v2.0.0-debug.apk)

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

### 3. Unified Full-Tunnel WireGuard VPN + NetShield Firewall (`Shield`)
- **Single-`VpnService` Architecture**: Uses `com.wireguard.android:tunnel` (`libwg-go.so`) integrated directly inside `PulseFirewallVpnService` alongside Tungsten's Kotlin TUN/DoH shield (no second `VpnService` registered in Manifest), keeping APK size lean (`arm64-v8a` + `armeabi-v7a`) and supporting Android **Always-On VPN + Block connections without VPN**.
- **3 Unified Modes**:
  1. **Shield Only**: Local encrypted DoH (RFC 8484 over port 443) + IPv4/IPv6 UDP/53 + NetShield ad/tracker/telemetry blocking + 60s sub-millisecond DNS cache + per-app firewall.
  2. **Full VPN + Shield**: Real remote WireGuard tunneling (`[Interface]` / `[Peer]`) + tunnel-internal DNS (`10.2.0.1` or NetShield DNS) + dual-stack IPv6 leak trapping + 5G+/464XLAT-safe `1280` MTU + Kill-Switch blackhole hold on unexpected tunnel drop.
  3. **High Anonymity**: Strict no-logs default (RAM log ring buffer disabled & wiped on disconnect), randomized MTU/keepalive, AmneziaWG config metadata parsing, and Orbot (`org.torproject.android`) exemption hooks.
- **Honest Profile Import & Verification**: Zero fake servers or dummy credentials. Import real `.conf`, `.zip`, clipboard configs, or camera QR codes encrypted at rest via **Android Keystore (`AES/GCM/NoPadding`)**, with optional user-triggered **Verify** exit check and **Android Private DNS (DoT port 853) Conflict Detector**.
- **3-State Per-App Rules**: `Tunnel + Shield`, `Blocked (Drop)`, and `Bypass VPN` (with strict anti-leak invariant: `Blocked` apps never use `addDisallowedApplication()`).

### 4. Nothing OS Quick Settings & Shortcuts
- **Native Quick Settings Tiles**: **Tungsten VPN** (1-tap shield/VPN toggle + active profile / blocked counter) and **Tungsten Stats** (live battery %, temp, RAM %).
- **One-Tap Pinning**: Pin tiles directly from inside the app on Android 13+ / Nothing OS, plus launcher long-press shortcuts to Speedtest & Shield.

### 5. All-in-One `Settings` & HSV Color Circle Studio
- **Design Styles**: Switch live between **Liquid Glass**, **Nothing Style** (pure `#000000` OLED + monospace), and **Material 3** (with Material You Dynamic Color).
- **Interactive Color Circle Picker**: Choose any hue and shade (`#RRGGBB`) via the full HSV color wheel + brightness slider.
- **Granular Controls**: Tile size (`Compact`, `Standard`, `Large`), corner geometry (`Sharp`, `Balanced`, `Soft Pill`), glass translucency (`0–100%`), animation speed, and quick access to every app feature.

### 6. Secret Element 74 (Wolfram) Easter Eggs
- Tap the **Tungsten** header (or the Overview wave emblem) **5 times** — or search `74` / `wolfram` / `tungsten` in the Sensors tab — to unlock the **Wolfram Secret Lab** with real science facts and the **3,422 °C Filament Glow** theme!

---

## Installation

1. Download **[Tungsten-v2.0.0-debug.apk](https://github.com/DENJI-FR/PhonePulse/raw/v2.0.0/releases/Tungsten-v2.0.0-debug.apk)** on your Android phone (Android 8.0 / API 26+).
2. Open the APK and allow **Install unknown apps** if prompted.
3. Or install via ADB:
   ```bash
   adb install Tungsten-v2.0.0-debug.apk
   ```

## Build from Source

```bash
gradle lintDebug testDebugUnitTest assembleDebug
```
