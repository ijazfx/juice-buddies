#!/bin/bash
# Drives the real APK on an emulator: opens it, then checks it comes back by itself on plug-in.
set -e
PKG=com.ijazfx.juicebuddies
mkdir -p shots
shot() { sleep "${2:-6}"; adb exec-out screencap -p > "shots/$1.png"; }
front() { adb shell dumpsys activity activities | grep -E 'ResumedActivity' ; }
adb emu power ac off
adb emu power status discharging
adb emu power capacity 60
adb install -r usb-controller.apk
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity
shot 1-first-run 10
front | grep $PKG
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell input keyevent HOME; sleep 2
adb shell am start -W -n $PKG/.MainActivity
shot 2-asleep
adb shell dumpsys activity services $PKG | grep -q 'isForeground=true'
# Plug in ten times; the screen must come up by itself every time.
for i in $(seq 10); do
  adb emu power ac off; adb emu power status discharging
  adb shell input keyevent HOME; sleep 7
  if front | grep $PKG; then echo "should be in the background"; exit 1; fi
  adb logcat -c
  adb emu power ac on; adb emu power status charging
  up=no
  for s in $(seq 20); do sleep 1; if front | grep -q $PKG; then up=yes; break; fi; done
  echo "PLUG $i: up=$up after ${s}s"
  if [ $up = no ]; then
    adb logcat -d | grep -iE "ActivityTaskManager|ActivityManager|BroadcastQueue|juicebuddies|POWER_CONNECTED|BatteryService" | tail -60
    adb shell dumpsys activity services $PKG | head -40
    adb shell dumpsys battery
    FAILED=1
  fi
done
[ -z "$FAILED" ]
shot 3-popped-up 5
adb shell dumpsys battery set temp 460
shot 4-hot
adb shell dumpsys battery set temp 40
shot 5-cold
adb shell dumpsys battery reset
if adb logcat -d | grep -E "FATAL EXCEPTION|chromium.*(Uncaught|SyntaxError)"; then exit 1; fi
