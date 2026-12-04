#!/bin/sh
# Build the native Android app and install + launch it on the connected phone (or emulator).
# Usage: ./run.sh [adb device serial]
set -e
cd "$(dirname "$0")"
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
ADB="$ANDROID_HOME/platform-tools/adb"
[ -n "$1" ] && export ANDROID_SERIAL="$1"
./gradlew -q assembleDebug
"$ADB" install -r app/build/outputs/apk/debug/app-debug.apk
"$ADB" shell am start -n io.github.alexknight0.notes/.MainActivity
