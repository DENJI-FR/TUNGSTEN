# Keep data models if needed for reflection or future serialization
-keep class com.phonepulse.monitor.data.model.** { *; }

# Keep Shizuku UserService instantiated via reflection by Shizuku server
-keep class com.phonepulse.monitor.storage.ShizukuCacheTrimService {
    public <init>(...);
    *;
}
-keep class com.phonepulse.monitor.storage.ICacheTrimService** { *; }

