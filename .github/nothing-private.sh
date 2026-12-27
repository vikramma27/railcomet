#!/usr/bin/env bash
# Nothing private may be inside an installer. Takes the folder of an unpacked one.
# The address of the server is public: the app connects by itself, and site/server.json names it too. Only that one may be there.
set -u; X=$1; BAD=0; OWN=$(sed -nE 's#.*"server": *"https://([^"/]+)".*#\1#p' site/server.json)
[ -n "$OWN" ] || { echo "site/server.json names no server"; exit 1; }
other=$(grep -rhaoE "[a-zA-Z0-9.-]+\.workers\.dev" "$X" | sort -u | grep -vxF "$OWN"); [ -z "$other" ] || { echo "Another server's address: $other"; BAD=1; }
for what in "BEGIN [A-Z ]*PRIVATE KEY" "\"private_key\"" "tag2026:[0-9]" "firebase-adminsdk"; do f=$(grep -rlaE -- "$what" "$X"); [ -z "$f" ] || { echo "\"$what\" is in: $f"; BAD=1; }; done
[ ! -e "$X/assets/rail/trains.json" ] || { echo "The printed timetable is inside"; BAD=1; }
exit $BAD
