#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
sdk=${PUNTO_SDK:-$HOME/android-sdk}
jar=$sdk/platforms/android-35/android.jar
mkdir -p out/tests
javac -encoding UTF-8 -cp "$jar" -d out/tests src/com/aaronsr/nothingtv/{G,Ui,Navigation,Order}.java preview/*.java
java -ea -cp "out/tests:$jar" com.aaronsr.nothingtv.NavigationTest
java -ea -Djava.awt.headless=true -cp out/tests RenderTest
java -Djava.awt.headless=true -cp out/tests Preview
