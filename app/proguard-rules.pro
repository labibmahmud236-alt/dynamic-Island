# Keep Shizuku UserService (instantiated via reflection in remote shell process)
-keep class com.island.dynamic.system.statusbar.ShizukuShellUserService {
    public <init>();
    public <init>(android.content.Context);
}
-keep class com.island.dynamic.shizuku.** { *; }

# Keep public AIDL Live Activity API classes
-keep class com.island.dynamic.api.** { *; }

# Keep kotlinx.serialization serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.island.dynamic.domain.model.**$$serializer { *; }
-keep enum com.island.dynamic.domain.model.** { *; }
-keepclassmembers class com.island.dynamic.domain.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.island.dynamic.domain.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room entities & database classes
-keep class com.island.dynamic.data.local.db.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public *;
}
