# Part of phone-tests.sh. The app is closed, the phone is locked with a PIN and asleep, and Southern Railway announces a special train.
# Nothing here touches the app itself: only the message that Google's service would deliver.
SRV=$(mktemp -d); LOG=$OUT/closed.txt; say() { echo "$*" | tee -a "$LOG"; }; bad() { say "PROBLEM: $*"; BAD=1; }
phone() { adb shell date +%s | tr -d '\r'; }; ahead() { echo $(( $(phone) - $(date +%s) )) > "$SRV/ahead"; }
notes() { adb shell dumpsys notification --noredact | tr -d '\r' | awk "/NotificationRecord\(/{p=/pkg=$PKG /} p"; }
gone() { adb shell am kill $PKG; for i in $(seq 1 15); do [ -z "$(adb shell pidof $PKG)" ] && return 0; sleep 1; adb shell am kill $PKG; done; adb shell "kill -9 \$(pidof $PKG)"; sleep 1; }
# What Google Play services sends when the server's message arrives.
push() { adb shell am broadcast -f 0x10000020 -a com.google.android.c2dm.intent.RECEIVE -n $PKG/com.google.firebase.iid.FirebaseInstanceIdReceiver --es google.message_id "m$RANDOM$RANDOM" --es from 1 --es google.delivered_priority high --es google.original_priority high --es type news 2>&1 | tail -1; }
on_top() { adb shell dumpsys activity activities | grep -E "ResumedActivity" | grep -q SpecialActivity; }
pic() { adb exec-out screencap -p > "$OUT/closed-$1.png"; }
run before-closed $P.BeforeClosed
ahead; python3 .github/pretend-server.py "$SRV" > $OUT/closed-server.txt 2>&1 & PY=$!; sleep 1; adb reverse tcp:8099 tcp:8099
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 12; adb shell input keyevent 3; sleep 2; adb shell locksettings set-pin 1234 >/dev/null
adb shell input keyevent 223; sleep 3; gone; say "the app is running: $(adb shell pidof $PKG | tr -d '\r')."; say "the screen before: $(adb shell dumpsys power | grep -m1 mWakefulness= | tr -d '\r')"
printf '🎉🚆 Pongal Special Trains between Tambaram and Madurai!\n\nTo clear the extra rush of passengers, Southern Railway has notified the following Express Special Trains:\n\n🚆 Train No. 06019\nTambaram – Madurai\n📅 08 January 2027\n\n🚆 Train No. 06020\nMadurai – Tambaram\n📅 10 January 2027\n\n🎟️ Advance reservation opens at 08:00 hrs on 05.01.2027 from all counters.\n' > "$SRV/1.txt"
A=$(date +%s%3N); say "message: $(push)"; for i in $(seq 1 120); do on_top && break; sleep .4; done; B=$(date +%s%3N)
if on_top; then say "the locked screen shows the special train $((B-A)) ms after the message, with the app closed before"; else bad "the locked screen does not show the special train"; adb shell dumpsys activity activities | grep -E "ResumedActivity|topResumed" | head -3; fi
pic locked-1; pic locked-2; pic locked-3; sleep 3; pic locked-4; adb shell dumpsys power | grep -m1 mWakefulness= | tee -a "$LOG"; adb shell dumpsys power | grep -q "mWakefulness=Awake" || bad "the screen stayed dark"
notes > $OUT/closed-notes.txt; grep -q "channel=special" $OUT/closed-notes.txt || bad "no notification of its own kind"; grep -qE "fullscreenIntent=PendingIntent" $OUT/closed-notes.txt || bad "no whole screen asked for"; grep -oE "importance=[0-9]" $OUT/closed-notes.txt | sort | uniq -c | tee -a "$LOG"; grep -oE "sound=[^ ]*special|vibrat[a-zA-Z]*=\[[^]]*\]" $OUT/closed-notes.txt | sort -u | head -4 | tee -a "$LOG"
# "See it" leads through the phone's own lock to the alert.
XY=$(adb shell wm size | sed -nE 's/.*: ([0-9]+)x([0-9]+).*/\1 \2/p' | tail -1 | awk '{print int($1*.7), int($2*.92)}'); adb shell input tap $XY; sleep 3; pic pin; adb shell input text 1234; adb shell input keyevent 66; for i in 1 2 3 4 5 6 7 8; do sleep 5; pic opened; [ $(stat -c %s "$OUT/closed-opened.png") -gt 300000 ] && break; done; [ $(stat -c %s "$OUT/closed-opened.png") -gt 300000 ] || bad "the alert stays dark"
adb shell dumpsys activity activities | grep -E "ResumedActivity" | grep -q MainActivity || bad "\"See it\" does not lead to the alert"; adb shell dumpsys alarm | grep -A4 "$PKG" | grep -qE "SpecialReceiver|look" || bad "no reminder set for the day of booking"
# The same while somebody uses another app: a card at the top, and nobody is torn away.
adb shell locksettings clear --old 1234 >/dev/null; adb shell input keyevent 3; sleep 2; gone; printf 'Special Trains between Chennai Egmore and Madurai for Pongal!\n\n🚆 Train No. 06041\nChennai Egmore – Madurai\n📅 12 January 2027\n\nBooking NOW OPEN\n' > "$SRV/2.txt"; ahead
push >/dev/null; for i in $(seq 1 60); do notes | grep -q "06041" && break; sleep .5; done; notes | grep -q "06041" || bad "nothing came while the phone was in use"; sleep 1; pic card-1; sleep .8; pic card-2; on_top && bad "it tore somebody out of another app"
# Its owner pushes the card up into the list. It is not seen yet, and its next reminder would come while the phone is off.
adb shell input swipe 540 330 540 10 150; sleep 2; pic card-gone
# In the night it waits without a sound, and the phone's own clock lets it ring in the morning, still with the app closed.
gone; at 1799085600; ahead; printf 'Special Train between Madurai and Chennai Egmore after Pongal!\n\n🚆 Train No. 06042\nMadurai – Chennai Egmore\n📅 17 January 2027\n' > "$SRV/3.txt"; adb shell input keyevent 223; sleep 2; push >/dev/null; for i in $(seq 1 60); do notes | grep -q "06042" && break; sleep .5; done
notes > $OUT/closed-night.txt; grep -q "06042" $OUT/closed-night.txt || bad "nothing in the list at night"; on_top && bad "it lit up the bedroom at night"; grep -q "Not seen yet" $OUT/closed-night.txt && bad "a reminder rang in the night"; grep -c "channel=hush" $OUT/closed-night.txt | sed "s/^/silent notes at night: /" | tee -a "$LOG"; grep -q "channel=hush" $OUT/closed-night.txt || bad "the note of the night is not a silent one"; gone; say "at night: $(adb shell date | tr -d '\r'), alarm: $(adb shell dumpsys alarm | grep -B1 -A3 "tag=\*walarm\*:look" | grep -oE "when=[^ ]*|origWhen=[^ ]*( [0-9:.]*)?|tag=[^ ]*" | tr '\n' ' ')"
at 1799109005; ahead; adb shell input keyevent 223; A=$(date +%s); for i in $(seq 1 90); do on_top && break; sleep 1; done; on_top && say "in the morning it fills the screen by itself after $(( $(date +%s) - A )) s, $(adb shell date | tr -d '\r')" || bad "it did not ring in the morning"
for i in 1 2 3 4 5 6; do sleep 3; pic morning; [ $(stat -c %s "$OUT/closed-morning.png") -gt 300000 ] && break; done; [ $(stat -c %s "$OUT/closed-morning.png") -gt 300000 ] || bad "the alert of the morning stays dark"
kill $PY 2>/dev/null; adb reverse --remove-all; clock
