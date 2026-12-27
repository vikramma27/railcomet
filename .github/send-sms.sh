#!/usr/bin/env bash
# send-sms.sh <text>: puts a real SMS on GitHub's Android phone, the way a network would. Tries again, because the phone's control port does not always answer at once.
for n in $(seq 1 15); do
  r=$(adb -s emulator-5554 emu sms send 5556767 "$1" 2>&1 < /dev/null | tr -d '\r'); echo "try $n: $r"
  case "$r" in *OK*) exit 0 ;; esac
  # The same request without the phone tool in between.
  r=$( { exec 3<>/dev/tcp/127.0.0.1/5554 && printf 'auth %s\nsms send 5556767 %s\nquit\n' "$(cat ~/.emulator_console_auth_token)" "$1" >&3 && timeout 5 cat <&3; } 2>&1 | tr -d '\r'); echo "direct: $(echo "$r" | tail -3 | paste -sd'|' -)"
  case "$(echo "$r" | tail -1)" in OK*) exit 0 ;; esac
  sleep 2
done
echo "not sent"; ss -ltn | grep -E ":555" ; exit 1
