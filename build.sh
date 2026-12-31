#!/usr/bin/env bash
# Runs the safety tests, then builds and signs build/Handroid.apk.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK folder}"
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
command -v javac >/dev/null || { echo "JDK 17 or newer is required" >&2; exit 1; }
BT="$ANDROID_HOME/build-tools/34.0.0"; JAR="$ANDROID_HOME/platforms/android-34/android.jar"
[ -f "$JAR" ] && [ -d "$BT" ] || { echo "Run: sdkmanager 'platforms;android-34' 'build-tools;34.0.0'" >&2; exit 1; }
rm -rf build; mkdir -p build/{classes,dex,test}
S=src/com/phoneagent/app
# Speech library (sherpa-onnx, Apache-2.0): fetched once and checked.
L=libs; V=v2.0.4; U="https://github.com/k2-fsa/sherpa-onnx/releases/download/$V"; mkdir -p $L
get() { [ -f "$L/$1" ] || curl -sfL -o "$L/$1" "$U/$2"; echo "$3  $L/$1" | sha256sum -c --quiet; }
get sherpa.jar sherpa-onnx-jvm-2.0.4.jar fcafcfc2f038d3b6837f6169fb1a1ff58fa67d75dc1461b0045a9f40669df899
get android.tar.bz2 sherpa-onnx-$V-android-static-link-onnxruntime.tar.bz2 f2959b88ede92654116c19da10b0acc25022bbe399c289c257e080be3b15d77b
# Text recognition (Tesseract4Android and its language files, Apache-2.0)
part() { [ -f "$L/$1" ] || curl -sfL -o "$L/$1" "$2"; echo "$3  $L/$1" | sha256sum -c --quiet; }
part ocr.aar https://jitpack.io/com/github/adaptech-cz/Tesseract4Android/tesseract4android/4.8.0/tesseract4android-4.8.0.aar 5bcff63c12baf46bfad9776292c93df62421cec3fe52eb62f03202f49bda8c34
T=https://github.com/tesseract-ocr/tessdata_fast/raw/main
part eng.traineddata $T/eng.traineddata 7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2
part urd.traineddata $T/urd.traineddata 62e8250ce2a994106e313a82e26a516a39e2cf159d0ce3c5b5008387fd0d555f
python3 -I -c 'import zipfile;z=zipfile.ZipFile("libs/ocr.aar");open("libs/ocr.jar","wb").write(z.read("classes.jar"))'
[ -f $L/libsherpa-onnx-jni.so ] || python3 -I -c 'import tarfile;t=tarfile.open("libs/android.tar.bz2");open("libs/libsherpa-onnx-jni.so","wb").write(t.extractfile("./jniLibs/arm64-v8a/libsherpa-onnx-jni.so").read())'
javac -encoding UTF-8 -d build/test $S/Gate.java $S/Provider.java $S/Speech.java $S/Recall.java $S/Times.java $S/VoiceGate.java $S/Bunzip.java $S/Untar.java $S/Strokes.java $S/Keys.java $S/Roman.java $S/FileNames.java $S/ServiceList.java $S/ShellGuard.java $S/DocTools.java $S/Stuck.java $S/WebText.java $S/ScreenGraph.java $S/TaskApps.java $S/Blobs.java $S/Kit.java $S/Pick.java $S/NoAsk.java $S/Limits.java tests/KitTest.java tests/BlobsTest.java tests/DrawTest.java tests/ScreenGraphTest.java tests/ReliableTest.java tests/DocToolsTest.java tests/ShellGuardTest.java tests/ServiceListTest.java tests/TimesTest.java tests/VoiceGateTest.java tests/UnpackTest.java tests/HandTest.java tests/RomanTest.java tests/FileNamesTest.java tests/GateTest.java tests/SpeechTest.java tests/RecallTest.java
java -cp build/test com.phoneagent.app.ScreenGraphTest
java -cp build/test com.phoneagent.app.GateTest
java -cp build/test com.phoneagent.app.DrawTest
java -cp build/test com.phoneagent.app.BlobsTest
java -cp build/test com.phoneagent.app.KitTest
java -cp build/test com.phoneagent.app.ShellGuardTest
java -cp build/test com.phoneagent.app.DocToolsTest
java -cp build/test com.phoneagent.app.ReliableTest
java -cp build/test com.phoneagent.app.SpeechTest
java -cp build/test com.phoneagent.app.RecallTest
java -cp build/test com.phoneagent.app.TimesTest
java -cp build/test com.phoneagent.app.VoiceGateTest
java -cp build/test com.phoneagent.app.UnpackTest
java -cp build/test com.phoneagent.app.HandTest
java -cp build/test com.phoneagent.app.RomanTest
java -cp build/test com.phoneagent.app.FileNamesTest
java -cp build/test com.phoneagent.app.ServiceListTest
# Optional: set JSON_JAR to an org.json jar to also test streamed replies and saved chats.
if [ -n "${JSON_JAR:-}" ]; then
  javac -encoding UTF-8 -cp "$JSON_JAR" -d build/test $S/StreamReply.java $S/Chats.java $S/Sequence.java $S/Sketch.java $S/Strokes.java tests/SketchTest.java tests/SequenceTest.java tests/StreamTest.java tests/ChatsTest.java
  java -cp "build/test:$JSON_JAR" com.phoneagent.app.StreamTest
  java -cp "build/test:$JSON_JAR" com.phoneagent.app.SketchTest
  java -cp "build/test:$JSON_JAR" com.phoneagent.app.ChatsTest
  java -cp "build/test:$JSON_JAR" com.phoneagent.app.SequenceTest
fi
# Python and its libraries for the sandbox: fetched once and checked.
python3 python/pack.py
libs/py-dl/host/python/bin/python3.13 tests/test_vfs.py
libs/py-dl/host/python/bin/python3.13 tests/test_handdocs.py libs/py-dl/tree
"$BT/aapt2" compile --dir res -o build/res.zip
mkdir -p build/gen; "$BT/aapt2" link --java build/gen -o build/raw.apk -I "$JAR" --manifest AndroidManifest.xml build/res.zip
javac -encoding UTF-8 -Xlint:-options -source 17 -target 17 -classpath "$JAR:$L/sherpa.jar:$L/ocr.jar" -d build/classes src/com/phoneagent/app/*.java build/gen/com/phoneagent/app/R.java
"$BT/d8" --release --min-api 30 --lib "$JAR" --output build/dex $(find build/classes -name '*.class') $L/sherpa.jar $L/ocr.jar
python3 -I -c 'import zipfile;z=zipfile.ZipFile("build/raw.apk","a",zipfile.ZIP_DEFLATED);z.write("build/dex/classes.dex","classes.dex");z.write("libs/libsherpa-onnx-jni.so","lib/arm64-v8a/libsherpa-onnx-jni.so");a=zipfile.ZipFile("libs/ocr.aar");[z.writestr("lib/arm64-v8a/"+n.rsplit("/",1)[1],a.read(n)) for n in sorted(a.namelist()) if n.startswith("jni/arm64-v8a/lib")];[z.write("libs/%s.traineddata"%l,"assets/ocr/%s.traineddata"%l) for l in ("eng","urd")];import glob,os;[z.write(f,"lib/arm64-v8a/"+os.path.basename(f)) for f in sorted(glob.glob("libs/py/*.so"))];z.close()'
"$BT/zipalign" -f -p 4 build/raw.apk build/aligned.apk
# Keep signing/ safe and private: updates must be signed with the same key.
if [ ! -f signing/key.p12 ]; then
  mkdir -p signing; chmod 700 signing; (umask 077; head -c 24 /dev/urandom | base64 > signing/pass)
  keytool -genkeypair -keystore signing/key.p12 -storetype PKCS12 -storepass:file signing/pass -alias app \
    -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Handroid" 2>/dev/null
fi
"$BT/apksigner" sign --ks signing/key.p12 --ks-pass file:signing/pass --out build/Handroid.apk build/aligned.apk
"$BT/apksigner" verify --verbose build/Handroid.apk | head -5
ls -l build/Handroid.apk
