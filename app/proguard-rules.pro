# DevBox R8 keep rules (2026-12-05) — Firebase/Room/coroutines reflection safe rakho.

# Firebase / Google Play services
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**

# Room database
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class *
-dontwarn androidx.room.**

# Kotlin coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**

# Data classes / entities jo reflection se bante hain
-keep class com.example.devboxai.data.** { *; }
-keep class com.example.devboxai.firebase.** { *; }

# License system — naam badlo lekin class rakho (obfuscation chalega)
-keep class com.example.devboxai.license.LicenseManager { *; }

# Compose / AndroidX basic
-dontwarn androidx.compose.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-keep class okhttp3.** { *; }
-keep interface retrofit2.** { *; }
