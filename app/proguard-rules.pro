# Aggressive R8 optimization & compact package shrinking
-allowaccessmodification
-repackageclasses 'o'

# Strip debug & verbose Android logging in release
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static boolean isLoggable(java.lang.String, int);
}

# Preserve all LibVLC JNI bindings, callbacks, and native-invoked classes
-keep class org.videolan.libvlc.** { *; }
-keepclassmembers class org.videolan.libvlc.** { *; }
-dontwarn org.videolan.libvlc.**

# Preserve Android application entry points declared in AndroidManifest.xml
-keep class com.brutal.vlc.BrutalVlcApp { *; }
-keep class com.brutal.vlc.MainActivity { *; }
-keep class com.brutal.vlc.feature.player.PlayerActivity { *; }
-keep class com.brutal.vlc.core.playback.PlaybackService { *; }

# Room database & entities
-keep class * extends androidx.room.RoomDatabase
-keep class com.brutal.vlc.core.database.** { *; }
-dontwarn androidx.room.**

# Kotlin coroutines, serialization & annotations
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# In-app GitHub Releases updater DTOs (kotlinx.serialization)
-keep class com.brutal.vlc.core.update.** { *; }

# OkHttp / Okio optional platform warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
