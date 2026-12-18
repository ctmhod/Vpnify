#!/usr/bin/env bash
# One run on a real Android device: install Vpnify, hand it a server, connect, and read what it wrote.
set -uo pipefail
mkdir -p shots
apk="$(find . -path '*/build/outputs/apk/debug/*.apk' | head -1)"
[ -n "$apk" ] || { echo "No debug APK"; exit 1; }
adb install -r --no-incremental "$apk" || exit 1
PKG=app.vpnify
echo "---- where the install keeps its files ----"
adb shell pm path "$PKG"
adb shell ls -l /data/app 2>/dev/null | head -3
adb shell run-as "$PKG" ls -l 2>/dev/null | head -10
shot() { adb exec-out screencap -p > "shots/$1.png"; echo "shot $1"; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1; }
find_center() { # $1 = attribute (text|content-desc), $2 = value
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
  # The link goes into an XML string, so its own & and " have to be escaped first.
  local esc
  esc="$(printf '%s' "$1" | sed -e 's/&/\&amp;/g' -e 's/"/\&quot;/g')"
  cat > /tmp/prefs.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="links">[&quot;$esc&quot;]</string>
    <int name="selected" value="0" />
</map>
XML
  # The app's own user must write the file: /data/local/tmp is not readable by it.
  adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs; cat > shared_prefs/routify_xray.xml'" < /tmp/prefs.xml
  echo "prefs now:"; adb shell run-as "$PKG" cat shared_prefs/routify_xray.xml | head -6
}
run_one() { # $1 = name, $2 = link
  local name="$1"
  echo "================ $name ================"
  adb shell am force-stop "$PKG"
  # Take the battery question off the table before it is asked, so only the VPN consent remains.
  adb shell dumpsys deviceidle whitelist +$PKG >/dev/null 2>&1
  prefs "$2"
  adb shell am start -n "$PKG/be.mygod.vpnhotspot.MainActivity" >/dev/null
  sleep 8
  shot "$name-1-open"
  # The power circle is the only way in: its label "Not connected" also contains "connect", so tap the circle.
  adb shell input tap 540 1303
  sleep 5
  # Android puts up its own questions here: the VPN consent, then the background one. Answer every one of them.
  for i in 1 2 3 4; do
    if tap text "OK" || tap text "ALLOW" || tap text "Allow" || tap text "Got it" || tap text "DENY" || tap text "Don't allow"; then sleep 3; else break; fi
  done
  sleep 30
  tap text "ALLOW" || tap text "Allow" || true
  sleep 3
  shot "$name-2-after"
  dump
  echo "---- on-screen text ----"
  grep -o 'text="[^"]*"' /tmp/ui.xml | sort -u | head -20
  echo "---- diagnostics ----"
  adb shell run-as "$PKG" cat files/vpnify-diagnose.log 2>/dev/null | tail -20
  echo "---- app log ----"
  adb shell run-as "$PKG" cat files/routify-error.log 2>/dev/null | tail -20
  echo "---- the config the engine was actually given ----"
  adb shell run-as "$PKG" cat app_xray/phone.json 2>/dev/null | head -c 2000; echo
  echo "---- the tunnel interface ----"
  adb shell ip addr show tun0 2>/dev/null | head -4
  echo "---- browse: a small page first, then a big one ----"
  adb shell am start -a android.intent.action.VIEW -d "https://example.com" >/dev/null 2>&1
  sleep 20
  shot "$name-3-example"
  adb shell am start -a android.intent.action.VIEW -d "https://github.com" >/dev/null 2>&1
  sleep 22
  shot "$name-4-browser"
  echo "---- the tunnel measured from here: a download with two pages at the same time ----"
  adb forward tcp:18081 tcp:1081 >/dev/null 2>&1 || echo "adb forward failed"
  python3 ci/socks-tcp-test.py 127.0.0.1 18081 || true
  echo "---- UDP and QUIC from the phone itself ----"
  # The phone's shell is inside the VPN like every other app, so a datagram sent here takes the tunnel. The first
  # target is the tunnel's own resolver, 198.18.0.2: no answer can come from it except through the tunnel, which
  # proves both that this traffic is captured and that UDP comes back. The second is a real QUIC handshake attempt.
  NC=$(timeout 20 adb shell 'command -v nc 2>/dev/null || echo toybox nc' | tr -d '\r')
  echo "netcat on the device: $NC"
  timeout 30 adb shell "printf '%b' '\\022\\064\\001\\000\\000\\001\\000\\000\\000\\000\\000\\000\\007example\\003com\\000\\000\\001\\000\\001' > /data/local/tmp/dnsq.bin"
  echo "query bytes: $(timeout 20 adb shell 'wc -c < /data/local/tmp/dnsq.bin' | tr -d '\r')"
  echo "DNS over UDP to the tunnel's resolver 198.18.0.2:53:"
  # Every one of these is bounded: a netcat that never returns must not hold the run.
  timeout 40 adb shell "cat /data/local/tmp/dnsq.bin | $NC -u -w 6 198.18.0.2 53 | od -An -tx1 | head -4" | tr -d '\r'
  # IPv4 on purpose: the tunnel carries IPv4 only, so an IPv6 literal here would say nothing about it.
  # A QUIC server answers an unknown version with a Version Negotiation packet, which needs no keys. It only does so
  # for a datagram of at least 1200 bytes, so the probe is built at exactly that size.
  timeout 30 adb shell "printf '%b' '\\300\\032\\052\\072\\01012345678\\010abcdefgh' > /data/local/tmp/qh.bin; head -c 1200 /dev/zero > /data/local/tmp/quic.bin; dd if=/data/local/tmp/qh.bin of=/data/local/tmp/quic.bin conv=notrunc 2>/dev/null; wc -c < /data/local/tmp/quic.bin"
  for target in www.youtube.com speed.cloudflare.com; do
    IP=$(getent ahostsv4 "$target" | awk '{print $1; exit}')
    echo "QUIC version-negotiation probe to $target ($IP):443:"
    timeout 40 adb shell "cat /data/local/tmp/quic.bin | $NC -u -w 8 $IP 443 | od -An -tx1 | head -4" | tr -d '\r'
  done
  echo "---- youtube, then github, then a 5 MB file while another page opens ----"
  adb shell am start -a android.intent.action.VIEW -d "https://www.youtube.com" >/dev/null 2>&1
  sleep 25
  shot "$name-5-youtube"
  dump; echo "youtube on screen:"; grep -o 'text="[^"]*"' /tmp/ui.xml | sort -u | head -12
  adb shell am start -a android.intent.action.VIEW -d "https://speed.cloudflare.com/__down?bytes=5000000" >/dev/null 2>&1
  sleep 4
  adb shell am start -a android.intent.action.VIEW -d "https://github.com/ctmhod/Vpnify" >/dev/null 2>&1
  sleep 25
  shot "$name-6-download-and-page"
  dump; echo "download then page on screen:"; grep -o 'text="[^"]*"' /tmp/ui.xml | sort -u | head -12
  echo "---- tunnel counters ----"
  adb shell run-as "$PKG" cat files/routify-error.log 2>/dev/null | grep 'Tunnel check' | tail -4
  adb shell am force-stop com.android.browser >/dev/null 2>&1 || true
}

run_one vpnjantit-ea "vless://f6848150-fa0b-11f1-898e-530183eb025f@sp2.vpnjantit.com:10002?encryption=none&security=tls&type=ws&path=%2fvpnjantit&sni=ea.com&host=ea.com&alpn=http%2F1.1#ttut6hhh-vpnjantit.com"
run_one vpnjantit "vless://f6848150-fa0b-11f1-898e-530183eb025f@sp2.vpnjantit.com:10002?encryption=none&security=tls&type=ws&path=%2fvpnjantit#ttut6hhh-vpnjantit.com"
run_one reality-cf "vless://07a4351f-f5c8-4739-b70a-f76c08c9c9a0@38.145.220.193:443?security=reality&encryption=none&pbk=vVI2d7f6Kor_qq5G9dj9Mgl3uzN0aN9EVndPbP3y5GY&headerType=none&type=tcp&flow=xtls-rprx-vision&sni=www.cloudflare.com&sid=446efed1ff571486"
run_one reality-sos "vless://04812b68-47ad-48ee-b96d-ab9127679634@147.45.61.144:443?security=reality&encryption=none&pbk=tmiOsPsVgiWU7usQWetCpVdEp3ZTWl9tPY-r399JdCs&headerType=none&type=tcp&flow=xtls-rprx-vision&sni=s2.frenchymyrsep.click&sid=b725584749527b07"
echo DONE
