#!/usr/bin/env bash
# Installs the app on GitHub's Android phone, runs every phone test and collects screenshots.
set -u
PKG=io.github.vikramma27.railcomet
mkdir -p phone-out
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w -r "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee phone-out/instrument.txt
adb logcat -d > phone-out/logcat.txt
adb pull "/sdcard/Android/data/$PKG/files/shots" phone-out/ || true
grep -q "^OK (" phone-out/instrument.txt && ! grep -qE "FAILURES!!!|Process crashed|INSTRUMENTATION_FAILED" phone-out/instrument.txt
