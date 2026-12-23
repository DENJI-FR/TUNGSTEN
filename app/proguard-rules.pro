# Keep data models if needed for reflection or future serialization
-keep class com.phonepulse.monitor.data.model.** { *; }
-keep class com.phonepulse.monitor.data.vpn.** { *; }

# Keep WireGuard GoBackend native bindings intact
-keep class com.wireguard.android.backend.GoBackend { *; }
-keepclassmembers class com.wireguard.android.backend.GoBackend { *; }
-keep class com.wireguard.config.** { *; }
-keep class com.wireguard.crypto.** { *; }
