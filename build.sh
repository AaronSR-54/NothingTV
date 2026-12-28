#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk=${PUNTO_SDK:-$HOME/android-sdk}
bt=$sdk/build-tools/35.0.0
jar=$sdk/platforms/android-35/android.jar
mkdir -p out
tmp=$(mktemp -d out/tmp.XXXXXX)
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/classes" "$tmp/dex"
cp -R assets "$tmp/assets"
./icons/render.sh "$tmp/assets/icons"
cp icons/LICENSE.md "$tmp/assets/icons/LICENSE.md"
"$bt/aapt2" compile --dir res -o "$tmp/res.zip"
"$bt/aapt2" link -I "$jar" --manifest AndroidManifest.xml -A "$tmp/assets" --java "$tmp/generated" -o "$tmp/app.apk" "$tmp/res.zip"
javac --release 8 -encoding UTF-8 -cp "$jar" -d "$tmp/classes" \
    "$tmp/generated/com/aaronsr/nothingtv/R.java" src/com/aaronsr/nothingtv/*.java
"$bt/d8" --min-api 26 --lib "$jar" --output "$tmp/dex" "$tmp"/classes/com/aaronsr/nothingtv/*.class
(cd "$tmp/dex" && zip -q ../app.apk classes.dex)
"$bt/zipalign" -f 4 "$tmp/app.apk" "$tmp/aligned.apk"
umask 077
if [[ ! -f .local.jks ]]; then
    openssl rand -hex 20 > .local.pass
    keytool -genkeypair -keystore .local.jks -storepass:file .local.pass -alias punto -keyalg RSA -keysize 2048 -validity 10000 -dname CN=Punto
fi
"$bt/apksigner" sign --ks .local.jks --ks-pass file:.local.pass --out out/NothingTV.apk "$tmp/aligned.apk"
"$bt/apksigner" verify --verbose out/NothingTV.apk
"$bt/aapt" dump badging out/NothingTV.apk | grep -E 'package:|sdkVersion|targetSdk|leanback-launchable'
