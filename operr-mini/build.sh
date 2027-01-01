#!/bin/bash
# Operr Mini manual APK build: aapt2 + javac + d8 (no Gradle)
set -e
export JAVA_HOME=/home/hatch/workspace/tools/jdk17
export PATH=$JAVA_HOME/bin:$PATH
SDK=/home/hatch/workspace/tools/android-sdk
BT=$SDK/build-tools/35.0.0
PROJ=/home/hatch/workspace/operr-mini
B=$PROJ/build
ZXING=/home/hatch/workspace/tools/zxing/zxing-core-3.5.3.jar
rm -rf $B/compiled $B/gen $B/classes $B/dex $B/base.apk $B/aligned.apk
mkdir -p $B/compiled $B/gen $B/classes $B/dex
echo "== aapt2 compile =="
$BT/aapt2 compile --dir $PROJ/res -o $B/compiled/app.zip
$BT/aapt2 compile --dir $PROJ/libs/cleanads/res -o $B/compiled/cleanads.zip
echo "== aapt2 link =="
$BT/aapt2 link -o $B/base.apk --manifest $PROJ/AndroidManifest.xml \
  -I $SDK/platforms/android-35/android.jar \
  --min-sdk-version 26 --target-sdk-version 35 \
  --version-code 11 --version-name 2.0 \
  --java $B/gen --auto-add-overlay --extra-packages ai.cleanads.sdk -A $PROJ/assets -R $B/compiled/cleanads.zip $B/compiled/app.zip
echo "== javac =="
find $PROJ/src $B/gen -name "*.java" > $B/sources.txt
javac -nowarn -encoding UTF-8 --release 17 \
  -cp $SDK/platforms/android-35/android.jar:$ZXING:$PROJ/libs/cleanads/classes.jar \
  -d $B/classes @$B/sources.txt
echo "classes: $(find $B/classes -name '*.class' | wc -l)"
echo "== d8 =="
jar cf $B/app-classes.jar -C $B/classes .
$BT/d8 --output $B/dex --lib $SDK/platforms/android-35/android.jar --min-api 26 --release $B/app-classes.jar $ZXING $PROJ/libs/cleanads/classes.jar $PROJ/libs/kotlin-stdlib-1.9.25.jar
ls -la $B/dex
python3 - "$B/base.apk" "$B/dex" << 'PYEOF'
import sys, zipfile, os
apk, dexdir = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    for fn in sorted(os.listdir(dexdir)):
        if fn.endswith('.dex'):
            z.write(os.path.join(dexdir, fn), fn, compress_type=zipfile.ZIP_STORED)
print('dex added')
PYEOF
$BT/zipalign -f 4 $B/base.apk $B/aligned.apk
if [ ! -f $B/operrmini.keystore ]; then
  keytool -genkeypair -keystore $B/operrmini.keystore -storepass operrmini -alias operrmini \
    -keypass operrmini -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Operr Mini, O=Deba, C=BD" 2>/dev/null
fi
$BT/apksigner sign --ks $B/operrmini.keystore --ks-pass pass:operrmini --key-pass pass:operrmini \
  --out $B/OperrMini.apk $B/aligned.apk
$BT/apksigner verify --verbose $B/OperrMini.apk | head -8
$BT/aapt2 dump badging $B/OperrMini.apk | head -6
ls -la $B/OperrMini.apk
echo "BUILD OK"
