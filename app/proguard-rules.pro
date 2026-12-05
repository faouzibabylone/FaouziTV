# FaouziTV — règles R8 prudentes : on optimise surtout les bibliothèques (Compose),
# sans renommer et sans toucher au code de l'app.
-dontobfuscate
-keep class com.faouzi.tv.** { *; }

# Décodeur FFmpeg (JNI + chargé par réflexion par Media3)
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class org.jellyfin.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

# Renderers d'extension chargés par réflexion
-keep class * extends androidx.media3.exoplayer.Renderer { <init>(...); }

-dontwarn org.jellyfin.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
