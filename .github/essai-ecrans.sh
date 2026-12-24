#!/usr/bin/env bash
# Ouvre l'appli sur un telephone simule, parcourt les onglets, photographie, echoue si elle plante
set -u
P=io.github.philouelchapo.nabplus
mkdir -p captures
# 1) regle « rien de coupe » : petit ecran, police agrandie, paysage, clair et sombre
adb shell settings put global hide_error_dialogs 1   # l'accueil d'Android se fige parfois sur ce telephone simule
adb logcat -c
(cd android && timeout 25m gradle --no-daemon connectedGithubDebugAndroidTest > essais.log 2>&1); r=$?
for f in $(adb shell ls /sdcard/ | tr -d "\r" | grep "^nab_"); do adb pull -q "/sdcard/$f" captures/ >/dev/null 2>&1 || true; done
adb logcat -d -s NabTronque:* | sed 's/^.*NabTronque: //' | tee tronques.txt | tail -5
if [ $r -ne 0 ]; then
  grep -v 'beginning of' tronques.txt | head -40 | while IFS= read -r l; do echo "::error title=Rien de coupe::$l"; done
  grep -E "FAILED|^e: |Exception|AssertionError|What went wrong" -A2 android/essais.log | head -12 | cut -c1-300 | while IFS= read -r l; do echo "::error title=Essai::$l"; done
fi
echo "::notice title=Rien de coupe::$(tail -1 tronques.txt)"
adb uninstall $P >/dev/null 2>&1
# 2) la version publiee s'ouvre, et ses ecrans sont photographies
adb install -r sortie/NabaztagPlus.apk || exit 1
adb logcat -c
adb shell am start -W -n $P/.MainActivity
sleep 12
toucher() { # touche le texte $1 trouve a l'ecran
  adb shell uiautomator dump /sdcard/v.xml >/dev/null 2>&1; adb pull /sdcard/v.xml v.xml >/dev/null 2>&1
  xy=$(python3 -c "
import re,sys
m=[x for x in re.findall(r'<node [^>]*>',open('v.xml').read()) if 'text=\"$1\"' in x]
if m:
    a,b,c,d=map(int,re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',m[-1]).groups()); print((a+c)//2,(b+d)//2)")
  [ -n "$xy" ] && adb shell input tap $xy || { echo "::error title=Essai::bouton introuvable : $1"; r=1; }
  sleep 4
}
photo() { adb exec-out screencap -p > captures/$1.png; }
photo 0-notifications
toucher Allow      # la question d'Android, posee des l'ouverture
adb shell dumpsys package $P | grep -q "POST_NOTIFICATIONS: granted=true" || { echo "::error title=Essai::la question des notifications n'est pas posee a l'ouverture"; r=1; }
photo 1-lapin
adb shell input swipe 500 1500 500 500 400; sleep 2; photo 2-lapin-suite
monter() { adb shell input swipe 500 1800 500 500 500; sleep 2; }
monter; photo 2b-lapin-suite; monter; photo 2c-lapin-suite
toucher Accueil; photo 3-accueil; monter; photo 3b-accueil
toucher Radio; photo 4-radio
toucher Corps; photo 5-corps; monter; photo 5b-lumieres
toucher Lapin; toucher Sombre; photo 6-lapin-sombre
toucher Accueil; photo 7-accueil-sombre
toucher Lapin; adb shell cmd uimode night yes; sleep 4; toucher Clair; photo 8-clair-force
if adb logcat -d -b crash | grep -A12 "$P" | head -20 | tee plantage.txt | grep -q .; then
  while IFS= read -r l; do echo "::error title=Plantage::$l"; done < plantage.txt; exit 1
fi
adb shell pidof $P >/dev/null || { echo "::error title=Essai::l'appli n'est plus ouverte"; exit 1; }
[ $r -eq 0 ] || exit 1
echo "::notice title=Essai::l'appli s'ouvre, 13 captures"
