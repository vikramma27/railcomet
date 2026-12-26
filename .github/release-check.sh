#!/usr/bin/env bash
# Opens the signed, shrunk app and the add-on once, because shrinking can break what the test build does not show.
set -u
P=io.github.vikramma27.railcomet; mkdir -p release-out; BAD=0
adb install -r -g out/railcomet-1*.apk && adb install -r -g out/railcomet-addon-*.apk || exit 1
adb shell dumpsys package $P.addon | grep "permission.ADDON" | head -3 | tee release-out/addon.txt; grep -q "ADDON: granted=true" release-out/addon.txt || { echo "PROBLEM: the add-on may not talk to the app"; BAD=1; }
adb logcat -c; adb shell am start -W -n $P/.MainActivity; sleep 25; adb exec-out screencap -p > release-out/1-home.png
adb shell am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 42,Fare:220'" -n $P/.MainActivity; sleep 8; adb exec-out screencap -p > release-out/2-ticket.png
adb shell am start -W -n $P.addon/.AddonActivity; sleep 4; adb exec-out screencap -p > release-out/3-addon.png
adb shell pidof $P > /dev/null || { echo "PROBLEM: the app is not running any more"; BAD=1; }
adb logcat -d > release-out/logcat.txt; if grep -E "FATAL EXCEPTION" -A 12 release-out/logcat.txt | grep -B2 -A12 "$P"; then BAD=1; fi; grep "Railcomet" release-out/logcat.txt | cut -c1-250 | head -20
exit $BAD
