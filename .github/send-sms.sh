#!/usr/bin/env bash
# send-sms.sh <text>: puts a real SMS on GitHub's Android phone, the way a network would.
for n in 1 2 3 4 5; do
  r=$(timeout 15 adb -s emulator-5554 emu sms send 5556767 "$1" 2>&1 < /dev/null | tr -d '\r'); echo "try $n: $r"
  case "$r" in *OK*) exit 0 ;; esac; sleep 2
done
exit 1
