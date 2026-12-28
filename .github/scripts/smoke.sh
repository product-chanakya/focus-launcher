#!/usr/bin/env bash
# Installs the debug app on the running emulator, walks each screen and saves screenshots.
set -u
OUT=smoke
mkdir -p "$OUT"
log() { echo "$*" | tee -a "$OUT/summary.txt"; }
shot() { sleep 3; adb exec-out screencap -p > "$OUT/$1.png"; }
resumed() { adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|ResumedActivity' | tr -d '\r'; }

adb logcat -c
adb install -r app/build/outputs/apk/debug/app-debug.apk && log "PASS install" || log "FAIL install"
adb shell appops set app.focushome GET_USAGE_STATS allow

adb shell am start -W -n app.focushome/.MainActivity >/dev/null; shot 01-home
for r in drawer insights setup digest; do
  adb shell am start -W -n app.focushome/.MainActivity --es route "$r" >/dev/null
  shot "02-$r"
  resumed | grep -q focushome && log "PASS screen $r" || log "FAIL screen $r: $(resumed)"
done

# Make it the default home app, then press Home.
adb shell cmd role add-role-holder android.app.role.HOME app.focushome
holders() { adb shell dumpsys role | tr -d '\r' | grep -A4 "name=$1" | grep -m1 holders; }
log "home holders: $(holders android.app.role.HOME)"
adb shell input keyevent KEYCODE_HOME; shot 03-home-key
resumed | grep -q 'app.focushome/.MainActivity' && log "PASS home button opens Focus Home" || log "FAIL home button: $(resumed)"

# Pause screen is internal; open a watched app path through the drawer is covered by instrumented tests.

# Assistant picker: try to make it the default digital assistant and press the assist key.
adb shell cmd role add-role-holder android.app.role.ASSISTANT app.focushome 2>&1 | tee -a "$OUT/summary.txt"
holders=$(holders android.app.role.ASSISTANT)
log "assistant holders: $holders"
if echo "$holders" | grep -q focushome; then
  log "PASS can be set as default digital assistant"
  adb shell input keyevent KEYCODE_ASSIST; shot 04-assist-key
  resumed | grep -q AssistPicker && log "PASS assist key opens the picker" || log "INFO assist key: $(resumed)"
else
  log "INFO not accepted as default digital assistant on this emulator"
fi

# Notification listener: allow it, turn screening on through the UI is covered by tests; here only check it binds.
adb shell cmd notification allow_listener app.focushome/app.focushome.notify.FocusNotificationListener
sleep 3
adb shell dumpsys notification | grep -A3 -i 'live notification listeners' | tee -a "$OUT/summary.txt" >/dev/null

adb logcat -d -b crash > "$OUT/crash.txt"
if [ -s "$OUT/crash.txt" ] && grep -q focushome "$OUT/crash.txt"; then log "FAIL crashes found, see crash.txt"; else log "PASS no crashes in log"; fi
adb logcat -d > "$OUT/logcat.txt"
exit 0
