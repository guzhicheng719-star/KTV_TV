#!/bin/bash
set -e
cd /root/ktv-tv
SDK=/usr/lib/android-sdk
BT=$SDK/build-tools/29.0.3
AJAR=$SDK/platforms/android-23/android.jar
D8=/root/android-sdk/android-14/d8
APKSIGN=/root/android-sdk/android-14/apksigner
rm -rf gen classes dex out && mkdir -p gen classes dex out

$BT/aapt package -f -m -J gen -M app/AndroidManifest.xml -S app/res -I $AJAR
$BT/aapt package -f -M app/AndroidManifest.xml -S app/res -A app/assets -I $AJAR -F out/base.apk

find gen app/src -name "*.java" > out/srcs.txt
javac -source 8 -target 8 -bootclasspath $AJAR -encoding UTF-8 -d classes @out/srcs.txt 2>&1 | grep -v "bootstrap class path" || true

$D8 --lib $AJAR --min-api 23 --output dex $(find classes -name "*.class") 2>&1 | tail -3

cd dex && $BT/aapt add ../out/base.apk classes.dex >/dev/null && cd ..
$BT/zipalign -f 4 out/base.apk out/aligned.apk
if [ ! -f ktv.keystore ]; then
  keytool -genkeypair -keystore ktv.keystore -alias ktv -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass 123456 -keypass 123456 -dname "CN=KTV, O=DSH, C=CN" >/dev/null 2>&1
fi
$APKSIGN sign --ks ktv.keystore --ks-pass pass:123456 --key-pass pass:123456 \
  --out out/KTV.apk out/aligned.apk
ls -l out/KTV.apk
