-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Conscrypt native JNI / TLS provider (required for Wireless ADB TLS 1.3)
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**

# libadb-android protocol & pairing internals
-keep class io.github.muntashirakon.adb.** { *; }
-dontwarn io.github.muntashirakon.adb.**

# Room entities, DAOs, and generated database classes
-keep class com.jochris.lunbooster.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Data models & enums persisted by name in DataStore/Room
-keep class com.jochris.lunbooster.data.model.** { *; }

# Firebase Messaging & Play Services
-keep class com.google.firebase.messaging.** { *; }
-keep class com.jochris.lunbooster.system.LunBoosterMessagingService { *; }
-dontwarn com.google.firebase.**

# Reflection used for ActivityOptions freeform windowing mode
-keepclassmembers class android.app.ActivityOptions {
    public void setLaunchWindowingMode(int);
}
