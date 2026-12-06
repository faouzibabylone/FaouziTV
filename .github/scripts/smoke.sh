#!/usr/bin/env bash
# Test sur émulateur : l'app démarre sur la dernière chaîne (comme sur la Fire TV), on zappe, on relance,
# et on vérifie qu'elle ne plante pas. Captures d'écran + logcat dans smoke-out/.
set -u
OUT=smoke-out; mkdir -p "$OUT"
APK=test.apk
PKG=com.faouzi.tv
D=/data/data/$PKG
FAIL=0

python3 .github/scripts/mock_xtream.py media 8080 > "$OUT/mock.log" 2>&1 &
sleep 2

adb root >/dev/null; sleep 3; adb wait-for-device
adb install -r "$APK" || { echo "::error::Installation impossible"; exit 1; }
# Crée le dossier de données de l'app, puis on y dépose les réglages (compte de test, dernière chaîne = TF1)
adb shell am start -W -n $PKG/.ui.MainActivity >/dev/null; sleep 4; adb shell am force-stop $PKG
cat > /tmp/faouzitv.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="server">http://10.0.2.2:8080</string>
    <string name="user">u</string>
    <string name="pass">p</string>
    <boolean name="onboarding" value="true" />
    <int name="lastLive" value="1" />
    <string name="lastLiveGroup">all</string>
</map>
XML
APPUID=$(adb shell stat -c %u $D | tr -d '\r')
adb shell mkdir -p $D/shared_prefs
adb push /tmp/faouzitv.xml $D/shared_prefs/faouzitv.xml >/dev/null
adb shell chown -R "$APPUID:$APPUID" $D/shared_prefs
adb shell chmod 771 $D/shared_prefs; adb shell chmod 660 $D/shared_prefs/faouzitv.xml
adb shell restorecon -R $D/shared_prefs

alive() { [ -n "$(adb shell pidof $PKG | tr -d '\r')" ]; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
key() { adb shell input keyevent "$1"; sleep "${2:-2}"; }
step() {
  if alive; then echo "OK   $1"; else echo "::error::L'app ne tourne plus après : $1"; FAIL=1; fi
}

adb logcat -c
adb shell am start -n $PKG/.ui.MainActivity
sleep 45; shot 01-demarrage-tf1-mp2; step "démarrage sur la dernière chaîne (TF1, son MP2)"
key DPAD_DOWN 15; shot 02-zap-1; step "zapping 1"
key DPAD_DOWN 15; shot 03-zap-2; step "zapping 2"
key DPAD_UP 10; shot 04-zap-retour; step "zapping retour"
key DPAD_CENTER 3; shot 05-infos; key BACK 2
# Relance : l'app doit repartir sur la dernière chaîne
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.ui.MainActivity
sleep 30; shot 06-relance; step "relance sur la dernière chaîne"
# Retour à l'onglet Direct puis Accueil
key BACK 4; shot 07-onglet-direct; step "onglet Direct"
key BACK 2; key DPAD_UP 2; shot 08-barre-onglets
for i in 1 2 3 4; do key DPAD_LEFT 1; done
key DPAD_DOWN 8; shot 09-accueil; step "Accueil"
key DPAD_CENTER 8; shot 10-fiche; step "fiche film/série"
key DPAD_CENTER 20; shot 11-lecture; step "lecture film"
key BACK 3; key BACK 3; shot 12-retour; step "retour"

# ----- Télécommande -----
# Arbre de l'écran. On efface l'ancien fichier d'abord : si la capture échoue (vidéo qui tourne, écran jamais
# « au repos »), on ne relit pas l'écran précédent par erreur. Jusqu'à 3 essais.
ui() {
  for _ in 1 2 3; do
    adb shell rm -f /sdcard/ui.xml
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell cat /sdcard/ui.xml > "$OUT/$1.xml" 2>/dev/null
    grep -q "<hierarchy" "$OUT/$1.xml" && return 0
    sleep 1
  done
  echo "::warning::Capture de l'écran impossible ($1)"
}
# Centre vertical (y) de l'élément qui a le focus dans une capture ui (9999 si aucun)
focus_y() { python3 - "$OUT/$1.xml" <<'PY'
import re, sys
x = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
f = [n for n in re.findall(r"<node [^>]*>", x) if 'focused="true"' in n]
m = re.search(r'bounds="\[\d+,(\d+)\]\[\d+,(\d+)\]', f[-1]) if f else None
print((int(m.group(1)) + int(m.group(2))) // 2 if m else 9999)
PY
}
# Onglet Direct : → depuis la liste des chaînes ne doit pas partir sur les onglets
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.ui.MainActivity; sleep 20
key BACK 3; key DPAD_RIGHT 1; key DPAD_RIGHT 2; shot 19-direct-droite; ui 19-direct-droite
if [ "$(focus_y 19-direct-droite)" -lt 100 ]; then echo "::error::Direct : → depuis les chaînes part sur les onglets"; FAIL=1; else echo "OK   Direct : → reste dans la liste"; fi
# La fenêtre « Quitter ? » garde le focus : ↑ et ← ne doivent pas aller sur les onglets derrière
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.ui.MainActivity; sleep 20
key BACK 3; key BACK 2; key BACK 2; shot 20-quitter; ui 20-quitter
if grep -q "Quitter FaouziTV" "$OUT/20-quitter.xml"; then
  key DPAD_UP 1; key DPAD_UP 1; key DPAD_LEFT 1; shot 21-quitter-fleches
  key DPAD_RIGHT 1; key DPAD_CENTER 2; shot 22-annuler; ui 22-annuler
  if grep -q "Quitter FaouziTV" "$OUT/22-annuler.xml"; then echo "::error::Fenêtre Quitter : le focus est parti derrière (Annuler non atteint)"; FAIL=1
  else echo "OK   fenêtre Quitter : focus gardé, Annuler fonctionne"; fi
else
  echo "::warning::Fenêtre Quitter non ouverte (3 x Retour depuis le plein écran)"
fi
step "fenêtre Quitter"
# Accueil → fiche → Retour : on revient sur l'affiche d'où on vient
key DPAD_UP 1; for i in 1 2 3 4 5 6; do key DPAD_LEFT 1; done
key DPAD_DOWN 6; shot 23a-accueil-bas; ui 23a-accueil-bas
key DPAD_RIGHT 2; shot 23-accueil-2e; ui 23-accueil-2e
# Au bout d'une rangée, → ne doit pas sauter sur la barre d'onglets
if [ "$(focus_y 23-accueil-2e)" -lt 100 ]; then echo "::error::→ au bout d'une rangée : le focus saute sur les onglets"; FAIL=1; else echo "OK   → au bout d'une rangée : focus gardé"; fi
key DPAD_CENTER 6; key BACK 4; shot 24-retour-fiche; ui 24-retour-fiche
step "retour de fiche"
# Rangée suivante : elle doit venir se placer en haut, sous la bannière (capture pour vérifier le rendu)
key DPAD_DOWN 2; key DPAD_DOWN 2; shot 24b-accueil-rangees-bas

# Plantage simulé (signal natif) pendant le démarrage sur la dernière chaîne :
# le lancement suivant doit ouvrir l'Accueil (pas de plantage en boucle) et montrer l'écran « Oups » avec la trace
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.ui.MainActivity; sleep 8
LIVE_BEFORE=$(grep -c "GET /live/" "$OUT/mock.log")
adb shell kill -11 "$(adb shell pidof $PKG | tr -d '\r')"; sleep 4
adb shell am start -n $PKG/.ui.MainActivity; sleep 20; shot 13-apres-plantage
step "lancement après un plantage"
LIVE_AFTER=$(grep -c "GET /live/" "$OUT/mock.log")
if [ "$LIVE_AFTER" != "$LIVE_BEFORE" ]; then echo "::error::Après un plantage, l'app a relancé la chaîne (risque de plantage en boucle)"; FAIL=1; else echo "OK   pas de relance de la chaîne après un plantage"; fi
adb shell ls $D/files/crash.txt >/dev/null 2>&1 && echo "OK   trace du plantage enregistrée" || { echo "::error::Pas de trace du plantage natif"; FAIL=1; }
key DPAD_CENTER 3; shot 14-oups-ferme
# Lancement normal suivant : retour sur la dernière chaîne
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.ui.MainActivity; sleep 20; shot 15-relance-normale
step "relance normale"
[ "$(grep -c "GET /live/" "$OUT/mock.log")" != "$LIVE_AFTER" ] && echo "OK   dernière chaîne relancée" || { echo "::error::La dernière chaîne n'est pas relancée"; FAIL=1; }

adb logcat -d > "$OUT/logcat.txt"
adb shell cat $D/files/crash.txt > "$OUT/crash.txt" 2>/dev/null || true
adb shell ls /data/tombstones > "$OUT/tombstones.txt" 2>/dev/null || true
for t in $(adb shell ls /data/tombstones 2>/dev/null | tr -d '\r'); do adb shell cat /data/tombstones/$t > "$OUT/$t.txt"; done
echo "----- Plantages dans le logcat -----"
if grep -vE "Fatal signal 11 \(SIGSEGV\), code 0" "$OUT/logcat.txt" | grep -nE "FATAL EXCEPTION|Fatal signal|Abort message|JNI DETECTED ERROR|ANR in $PKG"; then
  grep -nE -A40 "FATAL EXCEPTION|Abort message|JNI DETECTED ERROR" "$OUT/logcat.txt" | head -150
  FAIL=1
fi
echo "----- Lecture -----"
grep -nE "ExoPlayerImplInternal|Playback error|MediaCodecRenderer|Ffmpeg|AudioTrack: |MediaCodec: |CCodec" "$OUT/logcat.txt" | head -40 || true
echo "----- Focus -----"
grep -nE "Focus " "$OUT/logcat.txt" | head -40 || true
echo "----- Requêtes au faux serveur -----"
grep -vE "player_api" "$OUT/mock.log" | head -30; grep -c player_api "$OUT/mock.log"
[ -s "$OUT/crash.txt" ] && { echo "----- crash.txt -----"; cat "$OUT/crash.txt"; grep -q "SIGSEGV), code 0" "$OUT/crash.txt" || FAIL=1; }
exit $FAIL
