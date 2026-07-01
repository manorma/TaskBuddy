# DailyPilot ProGuard / R8 rules

# Keep kotlinx.serialization models (LLM + MCP wire models use reflection-free serializers,
# but keep annotations/companions to be safe across R8 versions).
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class com.manorma.dailypilot.**$$serializer { *; }
-keepclassmembers class com.manorma.dailypilot.** {
    *** Companion;
}
-keepclasseswithmembers class com.manorma.dailypilot.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# ML Kit
-dontwarn com.google.mlkit.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
