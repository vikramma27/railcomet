#!/usr/bin/env bash
# Opens the signed, shrunk app once, because shrinking can break what the test build does not show.
set -u
P=io.github.vikramma27.railcomet; mkdir -p release-out; BAD=0
adb shell settings put global hide_error_dialogs 1
words() { adb shell uiautomator dump /sdcard/w.xml >/dev/null 2>&1; adb exec-out cat /sdcard/w.xml; }
# until_seen <words>: this phone is slow, so it gets up to a minute
until_seen() { for i in $(seq 1 20); do words | grep -q "$1" && return 0; sleep 3; done; echo "PROBLEM: \"$1\" did not appear"; adb exec-out screencap -p > release-out/problem-$RANDOM.png; BAD=1; return 1; }
# tap <words>: taps the middle of what carries these words
tap() { local b; b=$(words | tr '>' '\n' | grep -E "(text|content-desc)=\"$1\"" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE "[0-9]+" | tr '\n' ' '); set -- $b; [ $# = 4 ] || return 1; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
# past_start: the page that greets everybody once
past_start() { until_seen "Not now" || return 1; adb exec-out screencap -p > "release-out/start-$1.png"; for i in 1 2 3 4 5; do tap "Not now"; sleep 3; words | grep -q "Not now" || return 0; done; echo "PROBLEM: the start page does not close"; BAD=1; }
share() { adb shell am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'$1'" -n $P/.MainActivity; }

# First over the version people have now: its ticket must still be there.
if curl -sfL -o old.apk "$(curl -s https://api.github.com/repos/$GITHUB_REPOSITORY/releases/latest | grep -oE 'https://[^"]*/railcomet-[0-9.]+\.apk' | head -1)" && adb install -g old.apk; then
  adb shell am start -W -n $P/.MainActivity; sleep 25; words | grep -q "Not now" && past_start before
  share "PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 42,Fare:220"; until_seen "This ticket is locked"; adb shell am force-stop $P
  adb install -r -g out/railcomet-1*.apk || { echo "PROBLEM: it does not install over the version before"; BAD=1; }
  adb shell am start -W -n $P/.MainActivity; sleep 12; words | grep -q "Not now" && past_start updated; adb shell am start -W -n $P/.MainActivity --es go tickets; until_seen "Your tickets are locked"; adb exec-out screencap -p > release-out/0-updated.png; adb uninstall $P
else echo "No earlier version to update from"; fi

adb install -r -g out/railcomet-1*.apk || exit 1
# Somebody installs it and shares a booking message at once, before ever opening it. The ticket waits behind the start page.
adb logcat -c
share "PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 42,Fare:220"; past_start new; until_seen "This ticket is locked"; sleep 4; adb exec-out screencap -p > release-out/2-ticket.png
# Shrinking must not break the two ways in that only Android itself uses.
adb shell input keyevent HOME; bash .github/send-sms.sh "PNR:4512345680,TRN:12636,DOJ:06-01-27,2S,MDU-MS,DP:06:40,A KUMAR+0,D4 43,Fare:220"; sleep 8
adb shell cmd notification allow_listener $P/$P.trip.PostListener; sleep 4; adb shell dumpsys notification | grep -A12 "Live notification listeners" | tee release-out/listener.txt; grep -q "$P" release-out/listener.txt || { echo "PROBLEM: Android could not start the reader for posts"; BAD=1; }
adb shell am start -W -n $P/.MainActivity --es go auto; until_seen "Last one read"; adb exec-out screencap -p > release-out/3-auto.png
# The alert for a new special train, with the app closed and the screen dark. Its sound is found by name, so shrinking must have left it there.
adb root >/dev/null 2>&1; adb wait-for-device; adb shell input keyevent HOME; adb shell input keyevent 223; sleep 3; adb shell am kill $P; adb shell am broadcast -f 0x10000020 -a trial -n $P/.alerts.SpecialReceiver
for i in $(seq 1 30); do adb shell dumpsys activity activities | grep ResumedActivity | grep -q SpecialActivity && break; sleep 1; done; sleep 4; adb exec-out screencap -p > release-out/4-special.png
adb shell dumpsys activity activities | grep ResumedActivity | grep -q SpecialActivity || { echo "PROBLEM: the alert for a new special train does not fill the dark screen"; BAD=1; }
adb shell dumpsys notification --noredact | tr -d '\r' | grep "mId='special'" | grep -oE "mImportance=[0-9]|mSound=[^,]*" | sort -u | tee release-out/special.txt; grep -q "mSound=android.resource://$P/raw/special" release-out/special.txt || { echo "PROBLEM: its sound is missing"; BAD=1; }
T=$(ls -d $ANDROID_HOME/build-tools/*/ | sort -V | tail -1); F=$("$T/aapt2" dump resources out/railcomet-1*.apk | grep -A1 "raw/special" | grep -oE "res/[^ ]+" | head -1); N=$(unzip -p out/railcomet-1*.apk "$F" | wc -c); echo "sound in the installer: $F, $N bytes"; [ "$N" -gt 200000 ] || { echo "PROBLEM: the sound is not in the installer"; BAD=1; }
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 5
adb shell pidof $P > /dev/null || { echo "PROBLEM: the app is not running any more"; BAD=1; }
adb logcat -d > release-out/logcat.txt; if grep -E "FATAL EXCEPTION" -A 12 release-out/logcat.txt | grep -B2 -A12 "$P"; then BAD=1; fi; grep "Railcomet" release-out/logcat.txt | cut -c1-250 | head -20
exit $BAD
