#!/bin/bash
# Records the foreground service demo for Play Console with the real app on an emulator.
PKG=com.trigsoft.juicebuddies
T0=0
mark() { echo "MARK $(python3 -c "import time;print(round(time.time()-$T0,2))") $*"; }
# find TEXT_OR_ID: prints the centre of the first match on screen
find_ui() {
  for try in 1 2 3 4; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > ui.xml 2>/dev/null
    python3 - "$1" <<'PY' && return 0
import re, sys
try: s = open('ui.xml', encoding='utf8').read()
except OSError: sys.exit(1)
for n in re.findall(r'<node [^>]*>', s):
    if sys.argv[1].lower() in ' '.join(re.findall(r'(?:text|content-desc|resource-id)="([^"]*)"', n)).lower():
        a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        if c > a and d > b: print((a+c)//2, (b+d)//2); sys.exit(0)
sys.exit(1)
PY
    sleep 1
  done
  echo "MISSING $1" >&2; return 1
}
tap() { local p; p=$(find_ui "$1") && adb shell input tap $p; }
shade() { adb shell input swipe 540 5 540 1500 350; sleep 2; }

adb emu power ac off; adb emu power status discharging; adb emu power capacity 60
adb install -r app.apk
adb shell settings put system show_touches 1
adb shell settings put global heads_up_notifications_enabled 0
adb shell input keyevent HOME; sleep 25
adb shell "screenrecord --bit-rate 6000000 --size 720x1600 --time-limit 175 /sdcard/demo.mp4" &
REC=$!
sleep 2; T0=$(python3 -c "import time;print(time.time())")
mark open; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 7
mark turn_on; adb shell input tap 720 2140; sleep 3
mark allow_notifications; tap permission_allow_button || tap "Allow"; sleep 4
mark overlay
if find_ui "Allow display over" >/dev/null; then :; else
  for i in 1 2 3 4; do tap "Juice Buddies" && break; adb shell input swipe 540 1900 540 900 300; sleep 1; done; sleep 2
fi
tap "Allow display over"; sleep 3
adb shell input keyevent BACK; sleep 1
adb shell dumpsys activity activities | grep ResumedActivity | grep -q $PKG || { adb shell input keyevent BACK; sleep 1; }
adb shell dumpsys activity activities | grep ResumedActivity | grep -q $PKG || adb shell am start -n $PKG/.MainActivity >/dev/null
sleep 4
mark notification; adb shell input keyevent HOME; sleep 2; shade; cp ui.xml /dev/null; find_ui "Waiting for a cable"; cp ui.xml ui-shade.xml; sleep 3
adb shell cmd statusbar collapse; sleep 2
mark plug; adb emu power ac on; adb emu power status charging
for i in $(seq 25); do sleep 0.5; adb shell dumpsys activity activities | grep ResumedActivity | grep -q $PKG && break; done
mark popped; sleep 12
mark unplug; adb emu power ac off; adb emu power status discharging; sleep 5
adb shell input keyevent HOME; sleep 2
mark stop; shade
P=$(find_ui "Waiting for a cable") && { set -- $P; adb shell input swipe $1 $2 $1 $(($2+450)) 500; sleep 2; }
tap "Stop until" ; sleep 3
adb shell cmd statusbar collapse; sleep 2
echo "SERVICE after stop: $(adb shell dumpsys activity services $PKG | grep -c isForeground=true)"
mark replug; adb emu power ac on; adb emu power status charging; sleep 9
echo "FRONT after replug: $(adb shell dumpsys activity activities | grep ResumedActivity | grep -c $PKG)"
mark end; sleep 1
adb shell pkill -INT screenrecord; wait $REC; sleep 3
adb pull /sdcard/demo.mp4 demo.mp4; ls -l demo.mp4
grep -oE 'text="[^"]+"' ui-shade.xml | head -20
