#!/usr/bin/env bash
# The older version updates itself to the newer one on GitHub's Android phone: first a false installer, then the real one by hand, then by itself. The ticket must be there every time.
set -u
P=io.github.vikramma27.railcomet; O=update-out; W=web/releases; mkdir -p $O "$W/latest/download"; BAD=0; API=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); OLD=$W/download/v1.0.90000/railcomet-1.0.90000.apk; NEW=$W/download/v1.0.90001
# Now and then this Android starts without its memory setting and gives every app 16 MB, which no real phone does. Then Android itself is started once more with the right one.
h=$(adb shell getprop dalvik.vm.heapsize | tr -d '\r'); echo "memory for an app: ${h:-not set}"
case "$h" in ""|?m|??m) adb root; adb wait-for-device; adb shell "setprop dalvik.vm.heapsize 512m; setprop dalvik.vm.heapgrowthlimit 192m; setprop sys.boot_completed 0; stop; start"; for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 15; adb unroot; sleep 3; adb wait-for-device; adb shell input keyevent 82; echo "memory for an app: $(adb shell getprop dalvik.vm.heapsize)";; esac
mv $NEW real; mkdir $NEW; (cd web && exec python3 -m http.server 8099 --bind 127.0.0.1) > $O/asked.txt 2>&1 & WEB=$!
adb reverse tcp:8099 tcp:8099; adb shell settings put global hide_error_dialogs 1
# Three-dimensional pictures that move bring this phone down to one picture a second. How they look is tested elsewhere.
for k in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $k 0; done; adb shell svc power stayon true
words() { adb shell uiautomator dump /sdcard/w.xml >/dev/null 2>&1; adb exec-out cat /sdcard/w.xml; }
pic() { adb exec-out screencap -p > "$O/$1.png"; }
bad() { echo "PROBLEM: $1"; pic "problem-$RANDOM"; BAD=1; }
# GitHub's phone itself now and then stops drawing. Then even Android's own clock at the top stands still, nothing here can be judged, and everything starts anew on a restarted phone, once.
top() { adb exec-out screencap | head -c 500000 | md5sum; }
frozen() { local a i; a=$(top); for i in $(seq 1 13); do sleep 10; [ "$a" = "$(top)" ] || return 1; done; }
again() { [ -n "${AGAIN:-}" ] && return; frozen || return; echo "the phone itself stands still: once more from the start"; kill $WEB; rm -rf "$NEW"; cp -r real "$NEW"; rm -rf real; adb reboot; adb wait-for-device; until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 2; done; sleep 15; AGAIN=1 exec bash "$0"; }
seen() { for i in $(seq 1 ${2:-25}); do words | grep -qE "$1" && return 0; sleep 2; done; again; bad "\"$1\" did not appear"; words | grep -oE '(text|content-desc)="[^"]+"' | head -40; return 1; }
tap() { local b; b=$(words | tr '>' '\n' | grep -E "(text|content-desc)=\"$1\"" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE "[0-9]+" | tr '\n' ' '); set -- $b; [ $# = 4 ] || { echo "nothing to tap"; return 1; }; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
version() { adb shell dumpsys package $P | grep -oE "versionCode=[0-9]+" | head -1 | cut -d= -f2; }
becomes() { for i in $(seq 1 $2); do [ "$(version)" = "$1" ] && { echo "it is $1 after about $((i*3)) s"; return 0; }; sleep 3; done; bad "the version is still $(version), not $1"; return 1; }
page() { adb shell am start -W -n $P/.MainActivity --es go "$1" >/dev/null; }
# Right after it has started, a phone may not take anything yet.
put() { for i in $(seq 1 10); do adb install -g "$1" && return 0; sleep 6; done; echo "PROBLEM: the phone takes no app"; exit 1; }
fresh() { adb uninstall $P >/dev/null 2>&1; put $OLD; adb shell am start -W -n $P/.MainActivity >/dev/null; seen "Not now" 40; for i in 1 2 3 4 5; do tap "Not now"; sleep 3; words | grep -q "Not now" || break; done
  adb shell am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 42,Fare:220'" -n $P/.MainActivity >/dev/null; seen "This ticket is locked"; }
# Right after an installation Android works through the new app. An owner opens it some moments later.
calm() { for i in $(seq 1 20); do adb shell cat /proc/loadavg | awk '{exit !($1<6)}' && break; sleep 3; done; }
kept() { calm; page tickets; seen "Your tickets are locked" 40 && echo "the ticket is still there ($1)"; words | grep -q "Not now" && bad "it greets its owner like a new app ($1)"; pic "kept-$1"; }
say() { adb shell dumpsys notification --noredact | tr -d '\r' | grep -E "android.title=" | sort -u; }
offer() { rm -rf "$NEW"; cp -r "$1" "$NEW"; cp "$1/update.json" "$W/latest/download/update.json"; }
adb shell cmd notification allow_listener x/x >/dev/null 2>&1; adb logcat -c

echo "--- a false installer"; cp $W/download/v1.0.90000/update.json $W/latest/download/; fresh; born=$(adb shell dumpsys package $P | grep -m1 firstInstallTime | tr -d '\r'); page update; seen "Railcomet is up to date"; pic 1-none
offer web/false; tap "Look again"; seen "Railcomet 1.0.90001 is here"; tap "Update now, [0-9]+ MB"; seen "not a genuine Railcomet" 60; pic 2-false; [ "$(version)" = 90000 ] || bad "a false installer got in"
echo "--- by hand"; offer real; seen "Update now"; tap "Update now, [0-9]+ MB"; seen "ready to install" 60; pic 3-ready; tap "Allow and install"; sleep 4; pic 4-settings
tap "Allow from this source" || tap "Allow from this source.*" || bad "the switch of the phone was not found"; sleep 2; adb shell input keyevent BACK; sleep 3
# Android 10 shows its own question. From Android 12 on there is none.
if [ "$API" -lt 31 ]; then for i in $(seq 1 20); do pic 5-question; tap "(INSTALL|Install|UPDATE|Update)" && break; sleep 2; done; fi
becomes 90001 100; sleep 12; say | tee $O/told.txt; grep -q "updated to 1.0.90001" $O/told.txt || bad "nobody was told that it was updated"
[ "$born" = "$(adb shell dumpsys package $P | grep -m1 firstInstallTime | tr -d '\r')" ] || bad "it was not updated but installed anew"
kept by-hand; page update; seen "Railcomet is up to date"; seen "New in 1.0.90001"; pic 6-after; adb shell dumpsys jobscheduler | grep -q "$P" || bad "nothing is planned any more after the update"
echo "--- the same version again"; for i in $(seq 1 12); do words | tr ">" "\n" | grep "Install this version again" | grep -qE "bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,(1[0-9]{3}|[0-9]{3})\]" && break; adb shell input swipe 500 1600 500 1000 700; sleep 2; done; was=$(adb shell dumpsys package $P | grep -m1 lastUpdateTime | tr -d '\r'); tap "Install this version again"
[ "$API" -lt 31 ] && for i in $(seq 1 30); do tap "(INSTALL|Install|UPDATE|Update)" && break; sleep 2; done
for i in $(seq 1 40); do [ "$was" != "$(adb shell dumpsys package $P | grep -m1 lastUpdateTime | tr -d '\r')" ] && break; sleep 3; done; [ "$was" != "$(adb shell dumpsys package $P | grep -m1 lastUpdateTime | tr -d '\r')" ] || bad "it was not put in place again"; sleep 8; kept again

# The app rightly waits for Wi-Fi, which GitHub's phone loses now and then.
wifi() { for i in $(seq 1 30); do adb shell ip route | grep -q wlan0 && return; adb shell svc wifi disable; sleep 2; adb shell svc wifi enable; sleep 12; done; echo "the phone has no Wi-Fi: it uses mobile data"; adb shell ip route; }
echo "--- by itself"; wifi; cp $W/download/v1.0.90000/update.json $W/latest/download/; fresh; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; offer real; page update; seen "Railcomet 1.0.90001 is here|Railcomet is up to date|ready to install"; words | grep -q "up to date" && tap "Look again"
# Opening it is what any owner does now and then. After that nobody touches the phone.
sleep 3; adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity >/dev/null; for i in $(seq 1 40); do adb shell run-as $P ls no_backup/update 2>/dev/null | tr -d '\r' | grep -q '\.apk$' && break; sleep 3; done; adb shell run-as $P ls -l no_backup/update; sleep 5; adb shell input keyevent HOME; date
if [ "$API" -ge 31 ]; then becomes 90001 120; date; sleep 12; say | tee $O/told-by-itself.txt; grep -q "updated to 1.0.90001" $O/told-by-itself.txt || bad "nobody was told"; adb shell dumpsys activity activities | grep ResumedActivity | grep -q "$P" && bad "it opened itself"
else for i in $(seq 1 10); do J=$(adb shell dumpsys jobscheduler | grep -oE "JOB #u0a[0-9]+/[0-9]+: [0-9a-f]+ $P" | grep -oE "/[0-9]+" | tr -d / | sort -u); for j in $J; do adb shell cmd jobscheduler run -f $P $j >/dev/null 2>&1; done; sleep 3; done; [ "$(version)" = 90000 ] || bad "Android $API should have asked first"; fi
kept by-itself

echo "--- uninstalled with the data kept, and installed again"; adb shell cmd package uninstall -k $P || adb shell pm uninstall -k $P; put "$NEW/railcomet-1.0.90001.apk"; sleep 3; kept reinstalled
adb logcat -d > $O/logcat.txt; grep -E "FATAL EXCEPTION" -A 12 $O/logcat.txt | grep -B2 -A12 "$P" && BAD=1; grep -E " Railcomet" $O/logcat.txt | cut -c1-220 | sort -u -k6 | head -40; grep -oE '"GET [^"]+" [0-9]+' $O/asked.txt | sort | uniq -c; n=$(grep -c "GET .*\.apk" $O/asked.txt); [ "$n" -le 12 ] || { echo "PROBLEM: the installer was fetched $n times"; BAD=1; }; n=$(grep -c "ANR in $P" $O/logcat.txt); [ "$n" = 0 ] || { echo "PROBLEM: it stood still $n times"; BAD=1; }; kill $WEB; exit $BAD
