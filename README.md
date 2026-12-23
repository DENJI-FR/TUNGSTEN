# PhonePulse

**PhonePulse** is a native Android (Kotlin + Jetpack Compose + Material 3) hardware/software diagnostics, internet speedtest, and on-device VPN firewall application.

## Download APK

- **Latest APK (v1.1.0)**: [PhonePulse-v1.1.0-debug.apk](https://github.com/DENJI-FR/PhonePulse/raw/v1.1.0/releases/PhonePulse-v1.1.0-debug.apk) (Android 8.0+ / API 26+)

## Features

- **Native Customizable Speedtest**: Multi-threaded HTTP download/upload & ping/jitter/packet-loss suite with configurable server presets (Cloudflare Global Edge, 1.1.1.1, or Custom URLs), parallel threads (`1–8`), duration (`5–30s`), payload sizes (`2–100 MB`), units (`Mbps`, `MB/s`, `Kbps`), animated speedometer gauge, live curve, and persistent history.
- **On-Device VPN Firewall (`VpnService`)**: Zero-root local firewall supporting **Per-App Blocklist**, **Per-App Allowlist**, **NetShield DNS Filter** (AdGuard / Cloudflare Security & Family / Quad9 / Google / Custom DNS + ad/tracker/telemetry & custom domain blocklist), and **Kill-Switch Lockdown** with IPv6 blocking, PhonePulse auto-exempt, LAN bypass, and live blocked-traffic logs.
- **Fluid OLED UI & Motion**: Deep obsidian Material 3 styling, breathing iridescent pulse emblem, cubic-Bezier sparklines with pulsing tip halos, spring-animated floating pill navigation dock, and rounded modal bottom sheets.
- **Real-Time Device Telemetry**: Unified **Device** hub (`Hardware`, `Power`, `System`, `Sensors`) covering SoC/per-core CPU frequencies, RAM/heap, storage partitions, OpenGL ES GPU, display HDR/refresh rates, battery current/power/thermal zones, network RX/TX, Android OS/kernel/uptime, and live hardware sensors.

## Build from Source

```bash
./gradlew testDebugUnitTest assembleDebug
```
