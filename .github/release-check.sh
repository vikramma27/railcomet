#!/usr/bin/env bash
# Opens the signed, shrunk app once, because shrinking can break what the test build does not show.
set -u
P=io.github.vikramma27.railcomet; mkdir -p release-out; BAD=0
adb shell settings put global hide_error_dialogs 1
words() { adb shell uiautomator dump /sdcard/w.xml >/dev/null 2>&1; adb exec-out cat /sdcard/w.xml; }
# until_seen <words>: this phone is slow, so it gets up to a minute
until_seen() { for i in $(seq 1 20); do words | grep -q "$1" && return 0; sleep 3; done; echo "PROBLEM: \"$1\" did not appear"; adb exec-out screencap -p > release-out/problem-$RANDOM.png; BAD=1; return 1; }
share() { adb shell am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'$1'" -n $P/.MainActivity; }

# First over the version people have now: its ticket must still be there.
if curl -sfL -o old.apk "$(curl -s https://api.github.com/repos/$GITHUB_REPOSITORY/releases/latest | grep -oE 'https://[^"]*/railcomet-[0-9.]+\.apk' | head -1)" && adb install -g old.apk; then
  share "PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 42,Fare:220"; until_seen "This ticket is locked"; adb shell am force-stop $P
  adb install -r -g out/railcomet-1*.apk || { echo "PROBLEM: it does not install over the version before"; BAD=1; }
  adb shell am start -W -n $P/.MainActivity --es go tickets; until_seen "Your tickets are locked"; adb exec-out screencap -p > release-out/0-updated.png; adb uninstall $P
else echo "No earlier version to update from"; fi

adb install -r -g out/railcomet-1*.apk || exit 1
adb logcat -c; adb shell am start -W -n $P/.MainActivity; sleep 25; adb exec-out screencap -p > release-out/1-home.png
share "PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 42,Fare:220"; until_seen "This ticket is locked"; sleep 4; adb exec-out screencap -p > release-out/2-ticket.png
# Shrinking must not break the two ways in that only Android itself uses.
adb shell input keyevent HOME; bash .github/send-sms.sh "PNR:4512345680,TRN:12636,DOJ:06-01-27,2S,MDU-MS,DP:06:40,A KUMAR+0,D4 43,Fare:220"; sleep 8
adb shell cmd notification allow_listener $P/$P.trip.PostListener; sleep 4; adb shell dumpsys notification | grep -A12 "Live notification listeners" | tee release-out/listener.txt; grep -q "$P" release-out/listener.txt || { echo "PROBLEM: Android could not start the reader for posts"; BAD=1; }
adb shell am start -W -n $P/.MainActivity --es go auto; until_seen "Last one read"; adb exec-out screencap -p > release-out/3-auto.png
adb shell pidof $P > /dev/null || { echo "PROBLEM: the app is not running any more"; BAD=1; }
adb logcat -d > release-out/logcat.txt; if grep -E "FATAL EXCEPTION" -A 12 release-out/logcat.txt | grep -B2 -A12 "$P"; then BAD=1; fi; grep "Railcomet" release-out/logcat.txt | cut -c1-250 | head -20
exit $BAD
