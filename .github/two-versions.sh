#!/usr/bin/env bash
# Builds the app twice, as 1.0.90000 and 1.0.90001, and lays both out like GitHub does, in the folder "web". The newer one is there a second time, signed by a stranger.
set -eu; export UPDATES=http://127.0.0.1:8099/releases; R=web/releases
for n in 90000 90001; do v=1.0.$n; GITHUB_RUN_NUMBER=$n gradle :app:assembleDebug; mkdir -p $R/download/v$v; cp app/build/outputs/apk/debug/app-debug.apk $R/download/v$v/railcomet-$v.apk; NOTES="**Made up for a test.** This is $v." bash .github/describe.sh $R/download/v$v/railcomet-$v.apk $v $R/download/v$v/update.json; cat $R/download/v$v/update.json; done
T=$(ls -d $ANDROID_HOME/build-tools/*/ | sort -V | tail -1); keytool -genkeypair -keystore other.p12 -storepass stranger -alias x -keyalg RSA -validity 30 -dname CN=Stranger; mkdir -p web/false
"$T/apksigner" sign --ks other.p12 --ks-pass pass:stranger --out web/false/railcomet-1.0.90001.apk $R/download/v1.0.90001/railcomet-1.0.90001.apk; NOTES="Not ours." bash .github/describe.sh web/false/railcomet-1.0.90001.apk 1.0.90001 web/false/update.json
