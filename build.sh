#!/usr/bin/env bash
# 构建 LSPosed 模块 APK（LibXposed API 102），无需 Gradle。
#
# 依赖：JDK 17+、Android build-tools 34（aapt2 / zipalign / d8 / apksigner）、
#       libxposed api-102 的 classes.jar（从 api-102.0.0.aar 里解出来）。
#
# 可用环境变量覆盖：
#   JAVA_HOME  BUILD_TOOLS  ANDROID_JAR  LIBXPOSED_JAR  AAPT2  KS
#
# 版本号：
#   VERSION_CODE=2 VERSION_NAME=1.1 bash build.sh   ->  NagFree-1.1.apk
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

VERSION_CODE="${VERSION_CODE:-2}"
VERSION_NAME="${VERSION_NAME:-1.1}"

SDK="${SDK:-/root/workspace/1dm/build/sdk}"
BUILD_TOOLS="${BUILD_TOOLS:-$SDK/android-14}"
ANDROID_JAR="${ANDROID_JAR:-$SDK/android-34/android.jar}"
LIBXPOSED_JAR="${LIBXPOSED_JAR:-/root/workspace/1dm/build/libs/x/classes.jar}"
AAPT2="${AAPT2:-/usr/bin/aapt2}"
KS="${KS:-$ROOT/release.keystore}"
KS_PASS="${KS_PASS:-nagfree}"
KS_ALIAS="${KS_ALIAS:-nagfree}"

OUT="$ROOT/build"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex"

echo "== 1. javac (api 102, minSdk 24)"
find module/src -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 --release 11 -Xlint:-options -nowarn \
  -cp "$ANDROID_JAR:$LIBXPOSED_JAR" \
  -d "$OUT/classes" \
  @"$OUT/sources.txt"

echo "== 2. aapt2 link (不打包模块代码之外的资源)"
"$AAPT2" link -o "$OUT/base.apk" \
  --manifest module/AndroidManifest.xml \
  -I "$ANDROID_JAR" \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"

echo "== 3. d8"
java -cp "$BUILD_TOOLS/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 24 \
  --lib "$ANDROID_JAR" --lib "$LIBXPOSED_JAR" \
  --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

echo "== 4. 合入 classes.dex 与 META-INF/xposed"
cp "$OUT/base.apk" "$OUT/merged.apk"
(cd "$OUT/dex" && zip -q -X "$OUT/merged.apk" classes.dex)
(cd "$ROOT/module" && zip -q -X -r "$OUT/merged.apk" META-INF/xposed)

echo "== 5. 对齐 + 签名"
command -v zipalign >/dev/null && ZA=zipalign || ZA="$BUILD_TOOLS/zipalign"
"$ZA" -f -p 4 "$OUT/merged.apk" "$OUT/aligned.apk"
APK="$ROOT/NagFree-$VERSION_NAME.apk"
rm -f "$APK"
if command -v apksigner >/dev/null; then AS=apksigner
else AS="java -cp $BUILD_TOOLS/lib/apksigner.jar com.android.apksigner.ApkSignerTool"; fi
$AS sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "$APK" "$OUT/aligned.apk"
$AS verify --print-certs "$APK" | head -3

ls -lh "$APK"
echo "构建完成: $APK  (tag 应为 $VERSION_CODE-$VERSION_NAME)"
