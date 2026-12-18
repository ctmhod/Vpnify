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

# One saved server, so the card, the sheet and the row's share icon are all on screen.
# A demo link, never a real server: nothing here connects.
adb shell am start -n "$PKG/be.mygod.vpnhotspot.MainActivity" >/dev/null
sleep 6
adb shell am force-stop "$PKG"
adb shell "run-as $PKG mkdir -p /data/data/$PKG/shared_prefs"
B64=$(printf '%s' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="links">["vless://11111111-2222-3333-4444-555555555555@example.com:443#Demo%20server"]</string></map>' | base64 -w0)
adb shell "run-as $PKG sh -c 'echo $B64 | base64 -d > /data/data/$PKG/shared_prefs/routify_xray.xml'"
adb shell "run-as $PKG cat /data/data/$PKG/shared_prefs/routify_xray.xml" | head -2

adb shell am start -n "$PKG/be.mygod.vpnhotspot.MainActivity" >/dev/null
sleep 10
shot 01-main
# The server card opens the servers sheet.
tap_text "Demo server" || tap_text "Tap to choose another server" || tap_text "No server yet"
sleep 3
shot 02-servers
# The round + beside the title opens the add sheet.
tap_desc "Add a server"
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
# The share icon on a saved server row opens the share screen for that server.
adb shell am force-stop "$PKG"
sleep 2
adb shell am start -n "$PKG/be.mygod.vpnhotspot.MainActivity" >/dev/null
sleep 8
tap_text "Demo server" || tap_text "Tap to choose another server"
sleep 3
shot 02b-servers-saved
tap_desc "Share this server"
sleep 4
shot 07-share
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml shots/ui.xml >/dev/null 2>&1
echo DONE
