#!/usr/bin/env bash
# 不依赖 Gradle 的构建脚本：直接使用 Android build-tools 34 + android-34 平台。
# 可用环境变量覆盖 SDK_BT / ANDROID_JAR / JAVA_HOME。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK_BT="${SDK_BT:-/d/soft/android-14}"
ANDROID_JAR="${ANDROID_JAR:-/d/soft/platform34b/android-34/android.jar}"
JAVA_HOME="${JAVA_HOME:-/c/Program Files/Zulu/zulu-21}"
# d8 默认用 build-tools 34 自带的（R8 8.2.2-dev，需要先剥离 MethodParameters）；
# 如果换用 R8 8.5+ 的 jar（如 r8-9.6.3.jar），可以直接：D8_JAR=/path/to/r8.jar bash tools/build_apk.sh
D8_JAR="${D8_JAR:-D:/soft/android-14/lib/d8.jar}"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
export PYTHONUTF8=1
export PYTHONUTF8=1

VERSION_NAME="0.11.6"
VERSION_CODE="22"
APK_ASCII="businfo-${VERSION_NAME}.apk"

BUILD="$ROOT/build"
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$ROOT/dist"

echo "[1/7] aapt2 compile"
"$SDK_BT/aapt2.exe" compile --dir "$ROOT/app/src/main/res" -o "$BUILD/res.zip"

echo "[2/7] aapt2 link"
"$SDK_BT/aapt2.exe" link -o "$BUILD/base.apk" -I "$ANDROID_JAR" \
  --manifest "$ROOT/app/src/main/AndroidManifest.xml" -R "$BUILD/res.zip" \
  -A "$ROOT/app/src/main/assets" \
  --java "$BUILD/gen" --min-sdk-version 19 --target-sdk-version 26 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" --auto-add-overlay

echo "[3/7] javac"
cd "$ROOT"
find app/src/main/java build/gen -name "*.java" > build/sources.txt
javac -encoding UTF-8 --release 8 -Xlint:-options \
  -cp "$ANDROID_JAR" -d "$BUILD/classes" @build/sources.txt

echo "[4/7] d8"
python "$ROOT/tools/strip_method_parameters.py" "$BUILD/classes"
jar cf "$BUILD/classes.jar" -C "$BUILD/classes" .
"$JAVA_HOME/bin/java" -cp "$D8_JAR" com.android.tools.r8.D8 \
  --release --lib "$ANDROID_JAR" --min-api 19 --output "$BUILD/dex" "$BUILD/classes.jar"

echo "[5/7] package dex"
python - "$BUILD/base.apk" "$BUILD/dex/classes.dex" "$BUILD/unaligned.apk" <<'PY'
import sys, zipfile
apk, dex, out = sys.argv[1], sys.argv[2], sys.argv[3]
zin = zipfile.ZipFile(apk, 'r')
zout = zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED)
for item in zin.infolist():
    zout.writestr(item, zin.read(item.filename))
zout.write(dex, 'classes.dex')
zout.close()
PY

echo "[6/7] zipalign"
"$SDK_BT/zipalign.exe" -f -p 4 "$BUILD/unaligned.apk" "$BUILD/aligned.apk"

echo "[7/7] sign"
KS="$ROOT/tools/debug.keystore"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias androiddebugkey -storepass android -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$JAVA_HOME/bin/java" -jar "D:/soft/android-14/lib/apksigner.jar" sign \
  --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out "$ROOT/dist/$APK_ASCII" "$BUILD/aligned.apk"

# 复制一份中文文件名（tools/copy_cn_name.py 内部用 ASCII 转义写中文，避免编码问题）
python "$ROOT/tools/copy_cn_name.py" "$ROOT/dist" "$VERSION_NAME"
ls -la "$ROOT/dist"
