#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
bt="${BUILD_TOOLS:-$sdk/build-tools/35.0.0}"
api="${ANDROID_JAR:-$sdk/platforms/android-35/android.jar}"
out=build/local
main=app/src/main
mkdir -p "$out"
scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch"/{classes,dex,gen}
bash generate-owner.sh >"$scratch/gen/OutlookTarget.java"
"$bt/aapt2" compile --dir "$main/res" -o "$scratch/res.zip"
"$bt/aapt2" link -A "$main/assets" --manifest "$main/AndroidManifest.xml" -I "$api" -o "$scratch/unsigned.apk" --java "$scratch/gen" "$scratch/res.zip"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options -classpath "$api:libs/core-3.5.3.jar" -d "$scratch/classes" $(find "$main/java" "$scratch/gen" -name '*.java' |sort)
java -m jdk.jartool/sun.tools.jar.Main cf "$scratch/classes.jar" -C "$scratch/classes" .
"$bt/d8" --min-api 26 --lib "$api" --output "$scratch/dex" "$scratch/classes.jar" libs/core-3.5.3.jar
(cd "$scratch/dex"; zip -q -0 ../unsigned.apk classes*.dex)
"$bt/zipalign" -f -p 4 "$scratch/unsigned.apk" "$scratch/aligned.apk"
if [[ -n "${SIGNING_KEY:-}" && -n "${PASSWORD_FILE:-}" ]]; then
    "$bt/apksigner" sign --ks "$SIGNING_KEY" --ks-pass "file:$PASSWORD_FILE" --out "$out/Foldnote.apk" "$scratch/aligned.apk"
    "$bt/apksigner" verify --verbose --print-certs "$out/Foldnote.apk"
else
    cp "$scratch/aligned.apk" "$out/Foldnote-unsigned.apk"
    echo 'Unsigned APK. Set SIGNING_KEY and PASSWORD_FILE to sign with your own keystore.'
fi

