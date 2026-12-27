#!/usr/bin/env bash
# send-sms.sh <text>: puts a real SMS on GitHub's Android phone, the way a network would. It comes from 139, the railway's own number.
# "[5556767] text" comes from that number instead.
from=139; text=$1; if [[ "$text" =~ ^\[([0-9]+)\]\ (.*)$ ]]; then from=${BASH_REMATCH[1]}; text=${BASH_REMATCH[2]}; fi
for n in 1 2 3 4 5; do
  r=$(timeout 15 adb -s emulator-5554 emu sms send "$from" "$text" 2>&1 < /dev/null | tr -d '\r'); echo "try $n: $r"
  case "$r" in *OK*) exit 0 ;; esac; sleep 2
done
exit 1
