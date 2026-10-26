#!/usr/bin/env bash
# 构建 LSPosed 模块 APK
#
# 依赖：JDK 21（javac / keytool）+ Android build-tools 34（aapt2 / zipalign / d8 / apksigner）
# 默认按仓库内 tools/ 目录查找；也可用环境变量覆盖：
#   JAVA_HOME  BUILD_TOOLS  ANDROID_JAR  PYTHON
#
# 版本号通过环境变量传入，与官方仓库要求的 tag 格式（VersionCode-VersionName）对应：
#   VERSION_CODE=1 VERSION_NAME=1.0 bash build.sh   ->  NagFree-1.0.apk
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-1.0}"

JAVA_HOME="${JAVA_HOME:-tools/jdk-21.0.12.1+1}"
BUILD_TOOLS="${BUILD_TOOLS:-tools/sdk/build-tools/34.0.0}"
ANDROID_JAR="${ANDROID_JAR:-tools/sdk/platforms/android-34/android.jar}"
PYTHON="${PYTHON:-python3}"

JAVA="$JAVA_HOME/bin/java"
JAVAC="$JAVA_HOME/bin/javac"
BT="$BUILD_TOOLS"

# javac / aapt2 是 Windows 程序，不认 MSYS 风格路径（/c/...），统一转成 Windows 形式
to_win() {
  if command -v cygpath >/dev/null 2>&1; then cygpath -w "$1"; else printf '%s' "$1"; fi
}
AJ="$(to_win "$ANDROID_JAR")"

OUT="build"
rm -rf "$OUT"
mkdir -p "$OUT/stubs" "$OUT/classes" "$OUT/dex"

echo "[1/7] 编译 Xposed API 桩代码"
find module/stubs -name "*.java" -print0 | xargs -0 "$JAVAC" -encoding UTF-8 -source 8 -target 8 \
  -Xlint:-options -nowarn -classpath "$AJ" -d "$OUT/stubs"

echo "[2/7] 编译模块源码"
find module/src -name "*.java" -print0 | xargs -0 "$JAVAC" -encoding UTF-8 -source 8 -target 8 \
  -Xlint:-options -nowarn -classpath "$AJ;$OUT/stubs" -d "$OUT/classes"

echo "[3/7] dex 转换"
find "$OUT/classes" -name "*.class" -print0 | xargs -0 "$JAVA" -cp "$BT/lib/d8.jar" \
  com.android.tools.r8.D8 --release --min-api 23 --lib "$AJ" --lib "$OUT/stubs" --output "$OUT/dex"

echo "[4/7] 链接资源与清单 (versionCode=$VERSION_CODE, versionName=$VERSION_NAME)"
"$BT/aapt2.exe" link -o "$OUT/base.apk" \
  --manifest module/AndroidManifest.xml \
  -I "$AJ" \
  -A module/assets \
  --min-sdk-version 23 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"

echo "[5/7] 合入 classes.dex"
"$PYTHON" - "$OUT" <<'PY'
import sys, zipfile, os
out = sys.argv[1]
base = os.path.join(out, "base.apk")
merged = os.path.join(out, "merged.apk")
dex = os.path.join(out, "dex", "classes.dex")
assert os.path.exists(dex), "classes.dex 未生成"
with zipfile.ZipFile(base, "r") as zin, zipfile.ZipFile(merged, "w", zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        zout.writestr(item, zin.read(item.filename))
    zout.write(dex, "classes.dex")
print("merged:", os.path.getsize(merged), "bytes")
PY

echo "[6/7] 对齐"
"$BT/zipalign.exe" -p -f 4 "$OUT/merged.apk" "$OUT/aligned.apk"

echo "[7/7] 签名"
APK="NagFree-$VERSION_NAME.apk"
"$JAVA" -cp "$BT/lib/apksigner.jar" com.android.apksigner.ApkSignerTool sign \
  --ks release.keystore --ks-pass pass:nagfree --key-pass pass:nagfree \
  --out "$APK" "$OUT/aligned.apk"

"$JAVA" -cp "$BT/lib/apksigner.jar" com.android.apksigner.ApkSignerTool verify --print-certs \
  "$APK" | head -3

ls -lh "$APK"
echo "构建完成: $ROOT/$APK  (tag 应为 $VERSION_CODE-$VERSION_NAME)"
