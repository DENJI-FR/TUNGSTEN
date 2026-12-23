# PhonePulse

**PhonePulse** is a native Android (Kotlin + Jetpack Compose + Material 3) hardware and software diagnostics application for inspecting any Android phone's real-time status and telemetry directly on-device.

## Download APK

- **Latest APK (v1.0.2)**: [PhonePulse-v1.0.2-debug.apk](https://github.com/DENJI-FR/PhonePulse/raw/v1.0.2/releases/PhonePulse-v1.0.2-debug.apk) (Android 8.0+ / API 26+)

## Features

- **Fluid OLED UI & Motion**: Deep obsidian Material 3 styling, breathing iridescent pulse emblem, cubic-Bezier sparklines with pulsing tip halos, spring-animated floating pill navigation dock, and rounded modal bottom-sheet sampling selector.
- **Overview**: Real-time system health assessment, sampling interval selector (`0.5s`, `1s`, `2s`, `Paused`), 60-sample animated sparklines (CPU load, RAM usage, battery temperature, network throughput), 2.5s multi-threaded CPU burst probe, and JSON report export.
- **Hardware**: SoC/chipset & ABI info, per-core CPU frequencies & governors, physical RAM & JVM/native heap breakdown, storage partition usage, display specs (resolution, DPI, refresh rates, HDR), and OpenGL ES GPU renderer probe.
- **Power & Thermal**: Battery percentage, charging source, health, voltage, real-time current (mA/A) & power (W), cycle count (API 34+), Android thermal status & headroom, and readable kernel thermal zones.
- **System & Network**: Live download/upload throughput (RX/TX B/s), Wi-Fi & cellular radio details, Android OS/security patch/kernel/bootloader/baseband info, boot uptime vs. deep sleep, and installed app counts.
- **Sensors**: Live streaming event readouts (accelerometer, gyroscope, magnetometer, ambient light, barometer, proximity) and searchable hardware sensor catalog.

## Build from Source

```bash
./gradlew testDebugUnitTest assembleDebug
```
