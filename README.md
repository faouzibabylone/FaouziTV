# FaouziTV

Lecteur IPTV **Xtream Codes** pour **Amazon Fire TV Stick 4K** (Kotlin, Jetpack Compose, Media3/ExoPlayer).
L'app ne fournit aucun contenu : elle lit uniquement un abonnement existant. Aucun identifiant n'est stocké dans ce dépôt ;
ils sont saisis dans l'app au premier lancement et restent sur l'appareil.

## Installer sur la Fire TV

1. Fire TV : **Paramètres › Ma Fire TV › Options pour les développeurs › Apps de sources inconnues** → autoriser **Downloader**
   (*Settings › My Fire TV › Developer Options › Install unknown apps*).
2. Ouvrir **Downloader**, taper :
   `https://github.com/faouzibabylone/faouzitv/releases/latest/download/FaouziTV.apk`
3. Installer, puis ouvrir FaouziTV.

## Fonctions

- TV en direct style TiviMate : groupes, liste des chaînes, aperçu vidéo avec le son, guide TV (EPG), favoris en tête,
  zapping ↑/↓ en plein écran, reconnexion automatique, format TS → HLS automatique.
- Films et séries style Netflix : bannière, Continuer à regarder, Mes favoris, Ajouts récents, Pour toi, une rangée par
  catégorie, Toutes les catégories. Tri récents / note / A-Z.
- Lecteur : avance/recul, pistes audio et sous-titres, reprise, épisode suivant automatique.
- Recherche globale, catégories masquables, langues et genres préférés, recommandations apprises (> 10 min de visionnage).
- Mises à jour automatiques depuis les Releases GitHub.

## Compilation

Chaque push sur `main` lance GitHub Actions (`.github/workflows/build.yml`) qui compile l'APK et publie une Release
`v1.0.<n>`. Signature stable : secret `KEYSTORE_PASSWORD` (mot de passe choisi par le propriétaire). Au premier build, la clé
`signing/release.jks` est créée et ajoutée au dépôt, chiffrée par ce mot de passe.
