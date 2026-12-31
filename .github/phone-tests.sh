#!/usr/bin/env bash
# Installs the app on GitHub's Android phone, runs the phone tests given in $PART and collects screenshots.
set -u
PKG=io.github.vikramma27.railcomet; OUT=phone-out; mkdir -p $OUT; BAD=0
clock() { adb root >/dev/null 2>&1; adb wait-for-device; adb shell settings put global auto_time 0; adb shell settings put global auto_time_zone 0; adb shell setprop persist.sys.timezone Asia/Kolkata; adb shell cmd alarm set-timezone Asia/Kolkata >/dev/null 2>&1; at 1799062200; adb shell date; }
# Now and then Android has already asked the network for the time and sets it a little later, after "auto_time 0". So the date is looked at once more right before the tests.
still() { local n; n=$(adb shell date +%s | tr -d '\r'); [ "${n:-0}" -ge 1799062200 ] && return 0; echo "Android had put its own date back"; clock; }
# Right after "adb root" the phone may still refuse a new time. The tests are worth nothing on another day, so it is asked until it has taken it.
at() { for i in $(seq 1 20); do adb shell date @$1 >/dev/null 2>&1; n=$(adb shell date +%s | tr -d '\r'); [ "${n:-0}" -ge "$1" ] && [ "${n:-0}" -lt $(($1 + 60)) ] && return 0; sleep 2; adb root >/dev/null 2>&1; adb wait-for-device; done; echo "The phone does not take the test's date"; exit 1; }
# run <name> <class>: one round of tests; fails unless Android says OK. If a test takes the app down, the tests after it still run.
run() {
  local f="$OUT/$1.txt" skip="" again=0 t; : > "$f"
  while :; do
    still; timeout 1500 adb shell am instrument -w -r -e class "$2" ${SHARD:-} ${skip:+-e notClass "$skip"} "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | stdbuf -oL tr -d '\r' > "$f.now"; cat "$f.now" >> "$f"
    grep -qE "Process crashed|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED" "$f.now" || break
    t=$(sed -n 's/^INSTRUMENTATION_STATUS: test=//p' "$f.now" | awk '!s[$0]++' | sed "s/^/$2#/" | paste -sd, -); again=$((again+1)); [ -n "$t" ] && [ $again -lt 9 ] || break; skip="${skip:+$skip,}$t"
  done
  grep -E "^OK \(|^Tests run|INSTRUMENTATION_STATUS: stack|^There (was|were)|Error|shortMsg" "$f" | cut -c1-700 | awk '!s[$0]++' | head -60
  { grep -q "^OK (" "$f" && ! grep -qE "Process crashed|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|^FAILURES" "$f"; } || { echo "PROBLEM in $1"; BAD=1; }; rm -f "$f.now"
}
P=io.github.vikramma27.railcomet
restarted() { adb reboot; sleep 5; adb wait-for-device; until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 2; done; clock; }
clock; adb shell wm dismiss-keyguard; adb shell settings put global hide_error_dialogs 1
adb install -r -g app/build/outputs/apk/debug/app-debug.apk && adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb logcat -G 8M; adb logcat -c
# look-1 and look-2 are the two halves of one set of tests, shared out by Android itself. The longest set is cut in four.
case "${PART:-look}" in use-*) SHARD="-e numShards 4 -e shardIndex $((${PART#use-}-1))" ;; *-1) SHARD="-e numShards 2 -e shardIndex 0" ;; *-2) SHARD="-e numShards 2 -e shardIndex 1" ;; esac
case "${PART:-look}" in
  special) run announce $P.AnnounceTest ;;
  closed) source .github/closed-test.sh ;;
  look*) run look $P.LookTest ;;
  edge*) run edge $P.EdgeTest ;;
  odd*) run odd $P.OddTest ;;
  use*) run use $P.UseTest ;;
  plan*) run plan $P.PlanTest ;;
  bring) run bring $P.BringTest ;;
  update) run update $P.UpdateTest ;;
  city*) run city $P.CityTest ;;
  trip)
    # One test needs real SMS. It writes each one to the log, and this sends it to the phone the way a network would.
    # Nothing may stand between the log and the loop: a filter would hold short lines back until the phone is switched off.
    ( while :; do adb logcat -v raw -s RailcometSms:I < /dev/null | while IFS= read -r l; do l=${l%$'\r'}; case "$l" in ---*|"") ;; *) bash .github/send-sms.sh "$l" < /dev/null ;; esac; done; sleep 1; done ) > $OUT/sms.txt 2>&1 & SMS=$!
    run trip $P.TripTest; kill $SMS 2>/dev/null ;;
  restart)
    # The same tests that ran on the computer. Android reads text patterns with another engine.
    K=railcomet.core; run core $(ls core/src/test/kotlin/railcomet/core/*Test.kt | sed "s|.*/|$K.|; s|\.kt$||" | paste -sd, -)
    # A real restart with a journey running
    run before $P.BeforeRestart
    restarted; adb shell wm dismiss-keyguard
    # Android tells apps about the restart one after another, and this phone is slow.
    for i in $(seq 1 60); do adb shell dumpsys alarm | grep -q "$PKG" && break; sleep 3; done; echo "alarm seen after about $((i*3)) s"
    for i in $(seq 1 30); do adb shell dumpsys notification --noredact | grep -q "Continue your journey" && break; sleep 2; done
    adb shell dumpsys alarm | grep -A3 "$PKG" | head -20 > $OUT/alarms-after-restart.txt; adb shell dumpsys notification --noredact | grep -c "Continue your journey" | sed 's/^/asked to continue: /' | tee -a $OUT/alarms-after-restart.txt
    grep -q "asked to continue: 0" $OUT/alarms-after-restart.txt && { echo "PROBLEM: nobody asked whether to follow the train again"; adb shell dumpsys notification --noredact | grep -A3 "pkg=$PKG" | head -30; BAD=1; }
    adb shell dumpsys alarm | grep -qF "walarm*:ahead" || { echo "PROBLEM: the reminders before a journey were not set again after the restart"; BAD=1; }
    grep -q "$PKG" $OUT/alarms-after-restart.txt || { echo "PROBLEM: no alarm after the restart, before anyone opened the app"; BAD=1; }
    # The special train nobody has looked at lies in the list again, without a sound.
    adb shell dumpsys notification --noredact | tr -d '\r' | awk "/NotificationRecord\(/{p=/pkg=$PKG /} p" | grep -E "NotificationRecord\(|android.text|android.title" > $OUT/list-after-restart.txt; grep -q "06041" $OUT/list-after-restart.txt || { echo "PROBLEM: the unseen special train is gone after the restart"; cat $OUT/list-after-restart.txt | cut -c1-200; BAD=1; }; grep "NotificationRecord" $OUT/list-after-restart.txt | grep -q "channel=special" && { echo "PROBLEM: it rang again because of the restart"; BAD=1; }
    run after $P.AfterRestart
    # The same with a PIN. Until it is typed, nothing the app has saved can be read, and the alarm must ring all the same.
    run before-pin $P.BeforeRestart
    adb shell locksettings set-pin 1234; restarted; sleep 10; adb shell dumpsys user | grep -iE "State:|unlock" | head -5
    for i in $(seq 1 40); do adb shell dumpsys alarm | grep -qF "walarm*:early" && break; sleep 3; done
    adb shell dumpsys alarm | grep -E "$PKG|walarm\*:early" | head -20 | tee $OUT/alarms-while-locked.txt; grep -qF "walarm*:early" $OUT/alarms-while-locked.txt || { echo "PROBLEM: no alarm while the phone is still locked"; BAD=1; }
    # Four hours later, a few minutes before Madurai.
    at 1799076600; for i in $(seq 1 30); do adb shell dumpsys activity services $PKG | grep -q RingService && break; sleep 2; done
    adb shell dumpsys activity services $PKG | grep -E "ServiceRecord|isForeground" | head -6 | tee $OUT/ringing-while-locked.txt; grep -q RingService $OUT/ringing-while-locked.txt || { echo "PROBLEM: the alarm did not ring on the locked phone"; BAD=1; }
    sleep 4; adb exec-out screencap -p > $OUT/ringing-while-locked.png
    # Whoever is awake must be able to stop it without typing the PIN first.
    adb shell dumpsys activity activities | grep -E "ResumedActivity|WakeActivity" | head -4 | tee $OUT/wake-page.txt; grep -q WakeActivity $OUT/wake-page.txt || { echo "PROBLEM: the alarm does not fill the screen of the locked phone"; BAD=1; }
    # Android does not say what is on the screen before the first unlock, so the big button is pressed where it is drawn.
    XY=$(adb shell wm size | sed -nE 's/.*: ([0-9]+)x([0-9]+).*/\1 \2/p' | tail -1 | awk '{print int($1/2), int($2*.87)}'); adb shell input tap $XY; sleep 3
    adb shell dumpsys activity services $PKG | grep -q "ServiceRecord.*RingService" && { echo "PROBLEM: the alarm cannot be stopped on the locked phone (pressed at: $XY)"; BAD=1; }
    adb exec-out screencap -p > $OUT/stopped-while-locked.png
    adb shell input keyevent 82; sleep 2; adb shell input text 1234; sleep 1; adb shell input keyevent 66; sleep 12; adb shell dumpsys user | grep -i "State:" | head -2; adb shell locksettings clear --old 1234
    run after-pin $P.AfterLockedRing; clock; run muted $P.MutedTest
    adb shell pm revoke $PKG android.permission.RECEIVE_SMS; adb shell pm revoke $PKG android.permission.READ_SMS; adb shell pm revoke $PKG android.permission.POST_NOTIFICATIONS; adb shell pm revoke $PKG android.permission.ACCESS_BACKGROUND_LOCATION; adb shell pm revoke $PKG android.permission.ACCESS_FINE_LOCATION; adb shell pm revoke $PKG android.permission.ACCESS_COARSE_LOCATION
    run denied $P.DeniedTest ;;
esac
adb logcat -d > $OUT/logcat.txt; grep -E "FATAL EXCEPTION|AndroidRuntime: |RailcometTest|Railcomet:" $OUT/logcat.txt | cut -c1-300 | head -40
adb pull "/sdcard/Android/data/$PKG/files/shots" $OUT/ >/dev/null || true
exit $BAD
