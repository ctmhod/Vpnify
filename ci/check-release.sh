#!/usr/bin/env bash
# The published APK, on a real Android device: install it, give it one server, connect, and keep everything it says.
set -uo pipefail
mkdir -p shots
PKG=app.vpnify
APK="${1:-/tmp/Vpnify.apk}"
echo "== installing $APK =="
adb install -r --no-incremental "$APK" || exit 1
adb root >/dev/null 2>&1
sleep 3
adb wait-for-device
shot() { adb exec-out screencap -p > "shots/$1.png"; echo "shot $1"; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1; }
find_center() {
  python3 - "$1" "$2" <<'PY'
import re, sys
attr, want = sys.argv[1], sys.argv[2]
x = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'<node[^>]*?%s="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % attr, x):
    if want.lower() in m.group(1).lower():
        print((int(m.group(2)) + int(m.group(4))) // 2, (int(m.group(3)) + int(m.group(5))) // 2)
        break
PY
}
tap() { local c; c="$(dump; find_center "$1" "$2")"; if [ -n "$c" ]; then adb shell input tap $c; echo "tapped $1='$2' at $c"; return 0; fi; echo "not found $1='$2'"; return 1; }
prefs() { # $1 = link
  local esc
  esc="$(printf '%s' "$1" | sed -e 's/&/\&amp;/g' -e 's/"/\&quot;/g')"
  cat > /tmp/prefs.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="links">[&quot;$esc&quot;]</string>
    <int name="selected" value="0" />
</map>
XML
  adb push /tmp/prefs.xml /data/local/tmp/prefs.xml >/dev/null
  local uid; uid="$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')"
  echo "app uid=$uid"
  adb shell "mkdir -p /data/data/$PKG/shared_prefs && cp /data/local/tmp/prefs.xml /data/data/$PKG/shared_prefs/routify_xray.xml && chown $uid:$uid /data/data/$PKG/shared_prefs/routify_xray.xml && chmod 660 /data/data/$PKG/shared_prefs/routify_xray.xml"
  adb shell cat /data/data/$PKG/shared_prefs/routify_xray.xml | head -5
}
run_one() { # $1 = name, $2 = link
  local name="$1"
  echo "================ $name ================"
  adb shell am force-stop "$PKG"
  adb shell pm clear "$PKG" >/dev/null 2>&1
  # Keep Android's battery question out of the way so only the VPN consent remains.
  adb shell dumpsys deviceidle whitelist +$PKG >/dev/null 2>&1
  prefs "$2"
  adb logcat -c
  adb shell am start -n "$PKG/be.mygod.vpnhotspot.MainActivity" >/dev/null
  sleep 8
  shot "$name-1-open"
  adb shell input tap 540 1303
  sleep 5
  for i in 1 2 3 4; do
    if tap text "OK" || tap text "ALLOW" || tap text "Allow" || tap text "Got it" || tap text "DENY"; then sleep 3; else break; fi
  done
  # If a system question is still up, back out of it: the app must be the thing on screen.
  if dump && grep -q 'Let app always run in background' /tmp/ui.xml; then adb shell input keyevent 4; sleep 2; fi
  if dump && grep -q 'Let app always run in background' /tmp/ui.xml; then adb shell input tap 300 1178; sleep 2; fi
  sleep 30
  shot "$name-2-after"
  dump
  echo "---- on-screen ----"
  grep -o 'text="[^"]*"' /tmp/ui.xml | sort -u | head -15
  echo "---- logcat (vpnify + xray) ----"
  adb logcat -d -v time | grep -iE 'vpnify|xray|AndroidRuntime|VpnService|tunnel' | tail -60
  echo "---- app log ----"
  adb shell cat /data/data/$PKG/files/routify-error.log 2>/dev/null | tail -25
  echo "---- diagnostics ----"
  adb shell cat /data/data/$PKG/files/vpnify-diagnose.log 2>/dev/null | tail -12
  echo "---- engine log ----"
  adb shell cat /data/data/$PKG/app_xray/phone.log 2>/dev/null | tail -25
  echo "---- browse ----"
  adb shell am start -a android.intent.action.VIEW -d "https://github.com" >/dev/null 2>&1
  sleep 12
  shot "$name-3-browser"
}

run_one vpnjantit "vless://f6848150-fa0b-11f1-898e-530183eb025f@sp2.vpnjantit.com:10002?encryption=none&security=tls&type=ws&path=%2fvpnjantit#ttut6hhh-vpnjantit.com"
run_one reality "vless://07a4351f-f5c8-4739-b70a-f76c08c9c9a0@38.145.220.193:443?security=reality&encryption=none&pbk=vVI2d7f6Kor_qq5G9dj9Mgl3uzN0aN9EVndPbP3y5GY&headerType=none&type=tcp&flow=xtls-rprx-vision&sni=www.cloudflare.com&sid=446efed1ff571486"
echo DONE
