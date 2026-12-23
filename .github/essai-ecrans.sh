#!/usr/bin/env bash
# Ouvre l'appli sur un telephone simule, parcourt les onglets, photographie, echoue si elle plante
set -u
P=io.github.philouelchapo.nabplus
mkdir -p captures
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
  [ -n "$xy" ] && adb shell input tap $xy || echo "::warning title=Essai::texte introuvable : $1"
  sleep 4
}
photo() { adb exec-out screencap -p > captures/$1.png; }
photo 1-lapin
adb shell input swipe 500 1500 500 500 400; sleep 2; photo 2-lapin-suite
toucher Accueil; photo 3-accueil
toucher Radio; photo 4-radio
toucher Corps; photo 5-corps
adb shell cmd uimode night yes; sleep 4; toucher Accueil; photo 6-accueil-sombre
if adb logcat -d -b crash | grep -A12 "$P" | head -20 | tee plantage.txt | grep -q .; then
  while IFS= read -r l; do echo "::error title=Plantage::$l"; done < plantage.txt; exit 1
fi
adb shell pidof $P >/dev/null || { echo "::error title=Essai::l'appli n'est plus ouverte"; exit 1; }
echo "::notice title=Essai::l'appli s'ouvre, 6 captures"
