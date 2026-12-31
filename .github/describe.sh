#!/usr/bin/env bash
# describe.sh <installer> <version> <file>: writes the small file by which the app learns of a new version. $NOTES and $NOTES_TA say what is new.
set -eu; F=$1; V=$2; T=$(ls -d $ANDROID_HOME/build-tools/*/ | sort -V | tail -1); B=$("$T/aapt2" dump badging "$F")
code=$(sed -nE "s/^package:.* versionCode='([0-9]+)'.*/\1/p" <<< "$B"); min=$(sed -nE "s/^(minSdkVersion|sdkVersion):'([0-9]+)'.*/\2/p" <<< "$B" | head -1)
jq -n --argjson code "$code" --arg version "$V" --arg apk "railcomet-$V.apk" --argjson size "$(stat -c %s "$F")" --arg sha "$(sha256sum "$F" | cut -d' ' -f1)" --argjson min "$min" --arg at "$(date -u +%Y-%m-%dT%H:%M:%SZ)" --arg notes "${NOTES:-A new version of Railcomet.}" --arg ta "${NOTES_TA:-}" \
  '{code:$code,version:$version,apk:$apk,size:$size,sha256:$sha,minSdk:$min,at:$at,notes:$notes,ta:$ta}' > "$3"
