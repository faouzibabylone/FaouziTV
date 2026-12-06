# Créer ma propre copie de FaouziTV

> **À donner tel quel à Claude** (Claude Code sur claude.ai/code, ou l'app Claude avec GitHub connecté).
> Claude : lis tout ce fichier, puis le `CLAUDE.md` du dépôt. **Demande-moi d'abord sur quel appareil je veux l'installer**
> (Fire TV Stick et quel modèle, TV Android / Google TV de quelle marque, boîtier Android TV…) et adapte les étapes
> d'installation et les touches de la télécommande à cet appareil. Puis guide-moi étape par étape, en français, avec des
> réponses courtes, des étapes numérotées et les noms des menus en anglais entre parenthèses si ma TV est en anglais.
> L'app est faite pour une TV avec télécommande : sur téléphone ou tablette, préviens-moi qu'elle n'est pas prévue pour.

## Ce qu'est le projet

FaouziTV est une application Android (Kotlin, Jetpack Compose, Media3/ExoPlayer) qui lit un abonnement IPTV **Xtream Codes**
sur **Fire TV** et **Android / Google TV** : Direct façon TiviMate (groupes | chaînes | aperçu + guide, doublons HD/FHD
regroupés, groupe Enfants sous Sport, relance automatique si l'image fige), films et séries façon Netflix (bandeau
qui suit la sélection, rangées en fondu), page acteur (« Voir ses films »), Top 10 France, titres et résumés en français
(TMDB), « Continuer à regarder » sur l'écran d'accueil de Google TV, démarrage rapide sur la dernière chaîne,
mise à jour automatique depuis les Releases GitHub, synchro entre deux TV.

Code source public : **https://github.com/faouzibabylone/faouzitv** — le dépôt est **prêt à copier** :
l'app pointe toute seule vers le dépôt qui la compile, et un workflow crée la clé de signature. **Aucun code à modifier.**

Ma copie est **à moi** et indépendante : mon dépôt, ma clé, mes secrets, mon abonnement. Je ne reçois rien de personnel
de l'auteur et je n'en ai pas besoin.

## Ce dont j'ai besoin

1. Un compte GitHub (gratuit).
2. Mon abonnement IPTV au format **Xtream Codes** (serveur, utilisateur, mot de passe). Il ne va **jamais** dans le dépôt :
   je le saisis dans l'app. (Un lien `get.php?username=…&password=…` marche aussi.)
3. Ma TV / mon Fire TV Stick, et l'app **Downloader** dessus.
4. Facultatif mais conseillé : un compte gratuit sur **themoviedb.org** (TMDB) → Top 10 France + titres et résumés en français.
5. Un téléphone sur le même Wi-Fi que la TV (pour saisir les codes par QR code au lieu du clavier de la télécommande).

## Étapes (Claude me guide, je fais les clics sur GitHub)

### 1. Copier le dépôt (5 min)
1. Sur https://github.com/faouzibabylone/faouzitv : bouton **Fork** › **Create fork** (garder le nom `faouzitv`).
2. Dans **mon** dépôt :
   - onglet **Actions** › « I understand my workflows, go ahead and enable them » ;
   - **Settings › General › Features** › cocher **Issues** (l'écran « Oups » de l'app y envoie les rapports de plantage).
3. Installer l'app GitHub de Claude sur mon dépôt : https://github.com/apps/claude › Configure › mon dépôt.
   Puis connecter GitHub dans Claude (https://claude.ai/connect-github).

### 2. Ma clé de signature (3 min) — très important
1. **Settings › Secrets and variables › Actions › New repository secret** :
   nom `KEYSTORE_PASSWORD`, valeur = un **long mot de passe** (12 caractères minimum), noté dans un gestionnaire de mots de passe.
   (Claude ne peut pas créer les secrets : c'est moi qui le fais.)
2. **Actions › « Créer ma clé de signature » › Run workflow** (une seule fois).
   Il crée ma clé, chiffrée par mon mot de passe, et l'enregistre dans le dépôt avec son empreinte.
3. Je télécharge `signing/release.jks` (bouton Download raw) et je le garde avec le mot de passe en lieu sûr.
   **Si je perds la clé ou le mot de passe, plus aucune mise à jour ne pourra s'installer** : il faudrait désinstaller et tout refaire.
4. Ne **jamais** relancer ce workflow ensuite.

### 3. Top 10 France (facultatif, 3 min)
1. themoviedb.org › avatar › **Settings › API** › créer une clé (usage personnel) › copier le **« API Read Access Token »** (le long).
2. Secret de mon dépôt : nom `TMDB_TOKEN`, valeur = ce jeton.
3. **Actions › « Top 10 » › Run workflow** une fois (il se relance ensuite chaque matin).
Le même jeton servira dans l'app pour les titres et résumés en français (étape 5).

### 4. Publier ma 1re version (5 min)
1. **Actions › « Build APK » › Run workflow** (branche `main`).
2. Quand c'est vert : onglet **Releases** › une version `v1.0.x` avec `FaouziTV.apk`.
3. Si c'est rouge, Claude lit le journal et corrige (souvent : secret mal recopié ou étape 2 oubliée).

### 5. Installer sur la TV
- **Fire TV** : *Settings › My Fire TV › About* › cliquer 7 fois sur le nom de l'appareil (active *Developer Options*),
  puis *Settings › My Fire TV › Developer Options › Install unknown apps* › **Downloader** = ON.
- **Google TV / Android TV** : *Paramètres › Système › À propos* › cliquer 7 fois sur *Build Android TV OS*,
  puis *Paramètres › Applications › Sécurité et restrictions › Sources inconnues* › **Downloader** = ON.
1. Dans Downloader, taper : `https://github.com/<mon-compte>/faouzitv/releases/latest/download/FaouziTV.apk`
   (astuce : raccourcir le lien, ou utiliser le code Downloader d'un site comme aftv.news, pour moins taper).
2. Installer, ouvrir, saisir l'abonnement (QR code avec le téléphone = le plus simple).
3. **1er lancement : 2 à 3 minutes** pour préparer un gros catalogue. Ensuite, la dernière chaîne regardée s'affiche
   en quelques secondes, et films/séries sont prêts en 15 à 25 s.
4. *Réglages › Titres et résumés en français (TMDB)* : coller le jeton TMDB (par QR code). À faire sur **chaque** TV.
5. Facultatif : *Réglages › Synchronisation entre Fire TV* pour partager Ma liste / reprise entre deux TV :
   jeton GitHub **classic** avec **seulement** le droit `gist` (https://github.com/settings/tokens).
6. Google TV / Android TV : les films et séries en cours apparaissent tout seuls dans la rangée
   « À suivre » (*Continue watching*) de l'écran d'accueil de la TV (pas sur Fire TV).
7. Ensuite, les mises à jour se font depuis l'app (*Réglages › Vérifier les mises à jour*), plus besoin de Downloader.

## Utiliser l'app (télécommande)
- Direct, plein écran : ↑/↓ = zapper, ← = chaîne précédente, → = liste des chaînes, OK = infos, Menu (≡) = favori / qualité,
  chiffres = numéro de chaîne (TNT), touche verte = guide.
- Films/Séries : ≡ (ou touche rouge 🔴) sur un programme de « Continuer à regarder » ou de « Ma liste » = le retirer.
- Fiche d'un film : rangée « Distribution » en bas, OK sur un acteur = « Voir ses films » disponibles dans l'abonnement
  (fiche d'une série : bouton « Distribution › »). Nécessite le jeton TMDB dans l'app.
- Si l'image fige ou reste bloquée en chargement en Direct, l'app relance la chaîne toute seule.
- L'app redémarre sur la dernière chaîne regardée.
- Le Direct et le tri TNT sont pensés pour un abonnement avec des chaînes **françaises** ; les autres pays sont rangés à part.

## Après l'installation : personnaliser l'app (Claude, propose-moi ces choix)

> Claude : une fois l'app installée et qui marche, **propose-moi ces options une par une ou par petits groupes**
> (questions à cocher, avec le choix actuel par défaut), comme l'auteur les a ajoutées au fur et à mesure.
> Pour chaque option : explique en une phrase ce que ça change, code-la sur une branche, CI verte, puis demande-moi
> avant de publier. Note mes réponses dans `CLAUDE.md` pour ne pas me les redemander.
> Commence par regarder **mes** catégories de fournisseur (via l'app ou en me demandant des photos) pour adapter les groupes.

**Direct (chaînes)**
- [ ] Ne montrer que les chaînes françaises, les autres pays rangés sous « Autres pays » ? (actuel : oui)
- [ ] Tri des chaînes françaises : par thème (Info, Sport, Cinéma, Séries, Découverte, Musique, Divertissement) + TNT 1 à 26 dans l'ordre ? (actuel : oui)
- [ ] D'autres groupes à créer à partir des catégories de mon fournisseur (ex. Enfants, Sport, Foot, Documentaires, Arabe, Maghreb, Belgique, Suisse…) ? (actuel : groupe « Enfants », placé juste sous « Sport »)
- [ ] Chaînes en double (TF1, TF1 HD, TF1 FHD, 4K, secours) : une seule ligne, meilleure qualité d'abord, bascule auto si coupure ? Ordre des qualités ? (actuel : FHD > HD > 4K > standard > SD > secours)
- [ ] Favoris en tête de liste ? Groupe « Récentes » ? (actuel : oui / oui)
- [ ] Démarrer l'app directement sur la dernière chaîne regardée, ou sur l'Accueil ? (actuel : dernière chaîne)
- [ ] Format du flux : Auto (HLS d'abord), TS ou HLS ? (actuel : Auto)
- [ ] Touches de MA télécommande à associer (chiffres, couleurs, Info, Guide, Menu…) : Claude peut relever les codes des touches avec ADB.

**Films et séries**
- [ ] Top 10 : sources (Netflix France, Disney+, Prime Video, Canal+, tendances TMDB) ? (actuel : toutes, France d'abord)
- [ ] Titres asiatiques (japonais, coréens, chinois, animes) mis en avant seulement s'ils sont dans un Top France ? (actuel : oui)
- [ ] Recommandations uniquement en français / anglais ? (actuel : oui)
- [ ] Rangées de l'accueil et leur ordre : Continuer à regarder, Ma liste, Top 10, Ajouts récents, par genre… ?
- [ ] Onglet ou rangée « Enfants » côté films/séries ? (actuel : non, retiré par l'auteur)
- [ ] Titres et résumés en français via TMDB ? (actuel : oui, clé saisie dans l'app)
- [ ] Bandeau en haut qui suit la sélection ou qui défile tout seul ? (actuel : suit la sélection, rangée choisie remontée sous le résumé avec un fondu)
- [ ] Page acteur (Distribution › Voir ses films) ? (actuel : oui)
- [ ] Touches pour retirer un programme de « Continuer » / « Ma liste » ? (actuel : ≡ ou rouge)

**Lecteur**
- [ ] Langue audio par défaut (VF, sinon VO + sous-titres FR) ? (actuel : oui)
- [ ] Bouton « Passer l'intro » (+85 s) ? (actuel : oui)
- [ ] Taille des sous-titres, vitesse de lecture ? (actuel : réglables)
- [ ] « Êtes-vous toujours là ? » après 3 épisodes ? (actuel : oui)
- [ ] Mode nuit (son compressé) ? Minuterie de mise en veille ? (actuel : mode nuit oui, minuterie retirée)

**Général**
- [ ] Onglets et leur ordre (actuel : Accueil, Séries, Films, Ma liste, Direct, Recherche, Réglages).
- [ ] Sur Google TV : « Continuer à regarder » dans la rangée « À suivre » de l'accueil de la TV ? (actuel : oui)
- [ ] Synchro entre deux TV (Ma liste, favoris, reprise) ? (actuel : oui, par Gist GitHub)
- [ ] Actualisation automatique du catalogue toutes les 24 h ? (actuel : oui)
- [ ] Nom de l'app et couleur principale (actuel : « FaouziTV », orange).
- [ ] Idées pas encore faites, à proposer si utile : profils (plusieurs personnes), replay (si le fournisseur l'a),
  pause du direct, guide en grille, rappel avant un programme, « Sport du jour », code PIN pour les chaînes adultes,
  lancement automatique au démarrage de la TV.

## Si quelque chose ne va pas
- L'app plante : l'écran « Oups » affiche la cause et un QR code pour l'envoyer dans les Issues de mon dépôt.
  Prendre une photo de l'écran et la donner à Claude.
- Image figée en Direct : *OK* sur la chaîne affiche une ligne grise technique (codec, TS/HLS…) : la photographier pour Claude.
- Si l'app plante **à chaque lancement**, la mise à jour in-app est impossible : réinstaller la dernière version par Downloader.
- Pour aller plus loin, Claude peut piloter la TV depuis un PC avec ADB (débogage réseau activé sur la TV) pour tester lui-même.

## Règles pour Claude (elles évitent des pannes déjà vécues)
- **Jamais** d'identifiant, de mot de passe ou de jeton dans le dépôt : il est public.
- **Jamais** régénérer ni remplacer la clé de signature une fois l'app installée.
- Chaque push sur `main` = une nouvelle version qui s'installe chez moi : travailler sur une branche `claude/…`,
  attendre la CI verte (compilation + tests + test sur émulateur), et me demander mon accord avant de fusionner.
  Le message du commit devient les notes de version : en français, clair, une correction par commit.
- Les sessions Claude dans le cloud n'ont pas le SDK Android : on compile **seulement** dans GitHub Actions.
- R8 : garder `-dontobfuscate` et `androidx.media3.**`, et tester le Direct juste après une version qui le touche.
- Petits appareils (Fire TV Stick) : mémoire limitée ; ne pas charger le catalogue en double.
- Mettre à jour `CLAUDE.md` avec **mes** choix (le fichier décrit ceux de l'auteur, ce sont des valeurs de départ) :
  je peux changer les onglets, le tri, les couleurs… en le demandant.
- Recevoir les nouveautés du projet d'origine (facultatif) : bouton **Sync fork** sur GitHub, puis vérifier la CI.
  Mes fichiers `signing/` restent les miens (Claude doit les garder en cas de conflit).
