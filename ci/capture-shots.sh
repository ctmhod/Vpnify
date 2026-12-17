#!/usr/bin/env bash
# Walks the app once on the emulator and keeps a screenshot of each screen.
set -uo pipefail
mkdir -p shots
apk="$(find . -path '*/build/outputs/apk/debug/*.apk' | head -1)"
[ -n "$apk" ] || { echo "No debug APK"; exit 1; }
adb install -r --no-incremental "$apk"
PKG=app.vpnify
shot() { adb exec-out screencap -p > "shots/$1.png"; echo "shot $1"; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1; }
tap_text() {
  dump
  c=$(python3 - "$1" <<'PY'
import re,sys
x=open('/tmp/ui.xml',encoding='utf-8',errors='ignore').read()
for m in re.finditer(r'<node[^>]*?text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x):
    if sys.argv[1] in m.group(1):
        print((int(m.group(2))+int(m.group(4)))//2,(int(m.group(3))+int(m.group(5)))//2);break
PY
)
  if [ -n "$c" ]; then adb shell input tap $c; echo "tapped '$1' at $c"; return 0; fi
  echo "NOT FOUND '$1'"; return 1
}
tap_desc() {
  dump
  c=$(python3 - "$1" <<'PY'
import re,sys
x=open('/tmp/ui.xml',encoding='utf-8',errors='ignore').read()
for m in re.finditer(r'<node[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x):
    if m.group(1)==sys.argv[1]:
        print((int(m.group(2))+int(m.group(4)))//2,(int(m.group(3))+int(m.group(5)))//2);break
PY
)
  if [ -n "$c" ]; then adb shell input tap $c; echo "tapped desc '$1'"; return 0; fi
  echo "NOT FOUND desc '$1'"; return 1
}
adb shell am start -n "$PKG/be.mygod.vpnhotspot.MainActivity" >/dev/null
sleep 10
shot 01-main
# The "No server yet" card opens the servers sheet.
tap_text "Tap to add your server" || tap_text "No server yet"
sleep 3
shot 02-servers
tap_text "Add a server"
sleep 3
shot 03-add-server
tap_text "Paste a link"
sleep 3
shot 04-paste
# A fresh launch returns to the main screen whatever sheet or dialog is open.
adb shell am force-stop "$PKG"
sleep 2
adb shell am start -n "$PKG/be.mygod.vpnhotspot.MainActivity" >/dev/null
sleep 8
tap_desc "Settings" || tap_text "Settings"
sleep 4
shot 05-settings
adb shell input swipe 540 1900 540 700 400
sleep 2
adb shell input swipe 540 1900 540 800 400
sleep 3
shot 06-about
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml shots/ui.xml >/dev/null 2>&1
echo DONE
