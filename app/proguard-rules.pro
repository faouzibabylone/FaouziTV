# FaouziTV — règles R8. Le gain de fluidité vient surtout de l'optimisation de Compose ;
# tout ce qui est fragile reste intact.
#
# Historique : la v1.0.43 (R8 + seulement FFmpeg gardé) plantait au lancement du Direct sur la Fire TV,
# sans plantage sur émulateur. Depuis la v1.0.5x, un arrêt au démarrage du Direct n'est plus en boucle
# et la trace s'affiche dans l'écran « Oups ».

# Pas de renommage, et des traces lisibles (fichier + ligne)
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*

# Code de l'app
-keep class com.faouzi.tv.** { *; }

# Media3 / ExoPlayer en entier : sur la Fire TV, Media3 passe par des chemins propres à Amazon
# (décodeurs matériels, son Dolby, réglages Fire OS) qu'aucun émulateur ne teste.
-keep class androidx.media3.** { *; }
-keep interface androidx.media3.** { *; }

# Décodeur FFmpeg de Jellyfin (JNI)
-keep class org.jellyfin.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

-dontwarn org.jellyfin.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
