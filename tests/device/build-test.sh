#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${SIGNING_KEY:?Use a dedicated test signing key also used by your app build}"
: "${PASSWORD_FILE:?Provide the key password in a private file}"
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
bt="${BUILD_TOOLS:-$sdk/build-tools/35.0.0}"
api="${ANDROID_JAR:-$sdk/platforms/android-35/android.jar}"
out=build/instrumentation
mkdir -p "$out"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp"/{classes,dex,assets}
bash generate-owner.sh >"$tmp/OutlookTarget.java"
cp tests/shared.xlsx "$tmp"/assets/
"$bt"/aapt2 link --manifest tests/device/AndroidManifest.xml -I "$api" -A "$tmp"/assets -o "$tmp"/base.apk
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options -classpath "$api:libs/core-3.5.3.jar" -d "$tmp"/classes $(find app/src/main/java -name '*.java') "$tmp/OutlookTarget.java" tests/device/*.java
"$bt"/d8 --min-api 26 --lib "$api" --classpath "$tmp"/classes --classpath libs/core-3.5.3.jar --output "$tmp"/dex "$tmp"/classes/io/qyh/wxbook/{DeviceChecks*,UpgradeSeed*,WireChecks*,ConsoleUi*,DayDialogs*,BackupChecks*,BackupFlow*,TestDocument*}.class
(cd "$tmp"/dex && zip -q -0 ../base.apk classes.dex)
"$bt"/apksigner sign --ks "$SIGNING_KEY" --ks-pass "file:$PASSWORD_FILE" --out "$out"/check.apk "$tmp"/base.apk
