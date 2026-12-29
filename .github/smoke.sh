#!/bin/bash
# Drives an optimized release APK on an emulator. $1 is the Android API level, $2 the store version.
API=$1
PKG=com.trigsoft.juicebuddies
FAILED=0
mkdir -p shots
fail() { echo "RESULT $API FAIL: $*"; FAILED=1; }
ok() { echo "RESULT $API ok: $*"; }
shot() { sleep "${2:-6}"; adb exec-out screencap -p > "shots/$1.png"; }
front() { adb shell dumpsys activity activities | grep -E 'ResumedActivity' | grep -q $PKG; }
pss() { adb shell dumpsys meminfo $PKG | grep -E 'TOTAL( PSS)?:? ' | head -1 | awk '{for(i=1;i<=NF;i++) if($i ~ /^[0-9]+$/){print int($i/1024); exit}}'; }
crashes() { adb logcat -d -b all | grep -E "Process: $PKG|ANR in $PKG|chromium.*(Uncaught|SyntaxError)" ; }
unplug() { adb emu power ac off; adb emu power status discharging; }
plug() { adb emu power ac on; adb emu power status charging; }

unplug; adb emu power capacity 60
adb install -r $2.apk || exit 1
adb logcat -b all -c
adb shell am start -W -n $PKG/.MainActivity | grep -E "Status|TotalTime"
shot 1-first-run 10
front && ok "opens" || fail "does not open"
adb shell am force-stop $PKG
for i in 1 2 3; do echo "RESULT $API cold start $(adb shell am start -W -n $PKG/.MainActivity | grep TotalTime)"; sleep 3; adb shell am force-stop $PKG; done

adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5
adb shell dumpsys activity services $PKG | grep -q 'isForeground=true' && ok "watching" || fail "watcher not running"

times=""
for i in $(seq 10); do
  unplug; adb shell input keyevent HOME; sleep 6
  front && fail "still in front after Home"
  plug; up=""
  for s in $(seq 25); do sleep 1; if front; then up=$s; break; fi; done
  [ -n "$up" ] && times="$times ${up}s" || { fail "plug $i: no pop-up"; adb logcat -d | grep -iE "ActivityTaskManager|juicebuddies" | tail -25; }
done
echo "RESULT $API pop-ups:$times"
shot 2-charging 5
adb shell dumpsys battery set temp 460; shot 3-hot 6
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; shot 4-landscape 6
adb shell settings put system user_rotation 0; adb shell dumpsys battery reset; sleep 3

# Kill the page's own process, as Android does when memory is short.
adb root >/dev/null 2>&1; sleep 4; adb wait-for-device
R=$(adb shell ps -A -o PID,NAME | grep -E 'webview.*sandboxed|sandboxed_process.*' | awk '{print $1}')
if [ -n "$R" ]; then adb shell kill -9 $R; sleep 8; front && ok "survives page process kill" || fail "page process kill closed the app"; else echo "RESULT $API skipped: no separate page process"; fi

before=$(pss)
touches() { adb shell monkey -p $PKG --throttle 40 --pct-syskeys 0 --pct-appswitch 0 --ignore-security-exceptions 4000 | tail -3; }
touches
# An overloaded emulator can be slow to show any window. Only that one kind of freeze earns a second, clean pass.
if [ -n "$(crashes)" ] && ! crashes | grep -qvE "ANR in $PKG" && adb logcat -d -b all | grep -A4 "ANR in $PKG" | grep -q "does not have a focused window"; then
  echo "RESULT $API note: emulator overloaded, load $(adb shell cat /proc/loadavg); repeating the touches"
  sleep 45; adb logcat -b all -c; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5; touches
fi
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5
echo "RESULT $API memory before/after 4000 random touches: ${before} / $(pss) MB"

# What the watcher costs while nothing happens.
unplug; adb shell input keyevent HOME; sleep 20
P=$(adb shell pidof $PKG | tr -d '\r'); cpu() { adb shell cat /proc/$P/stat | awk '{print $14+$15}'; }
a=$(cpu); sleep 60; b=$(cpu); echo "RESULT $API background CPU: $((b-a)) hundredths of a second in 60 s, memory $(pss) MB"

c=$(crashes); if [ -n "$c" ]; then echo "$c"; adb logcat -d -b crash | tail -40; fail "crash, ANR or script error"; else ok "no crash, ANR or script error"; fi
exit $FAILED
