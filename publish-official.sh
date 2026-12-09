#!/usr/bin/env bash
# 在 LSPosed 官方仓库（Xposed-Modules-Repo/io.github.freesol916.frhelper.nagfree）
# 创建 release 并上传 APK。该仓库的 Actions 被组织策略禁用，只能走 API。
#
# 用法：GITHUB_TOKEN=ghp_xxx bash publish-official.sh [TAG]
#   TAG 形如 3-1.2（默认 3-1.2）
set -euo pipefail

OWNER_REPO="Xposed-Modules-Repo/io.github.freesol916.frhelper.nagfree"
TAG="${1:-3-1.2}"
VER="${TAG#*-}"
APK="/root/workspace/frhelper/dist/NagFree-${VER}.apk"
NOTES="/root/workspace/frrepo/release-notes/${TAG}.md"
: "${GITHUB_TOKEN:?需要 GITHUB_TOKEN（repo 权限）}"
test -f "$APK" || { echo "缺 APK: $APK" >&2; exit 1; }

api() {
  curl -sS --max-time 60 -H "Authorization: Bearer $GITHUB_TOKEN" \
    -H "Accept: application/vnd.github+json" -H "X-GitHub-Api-Version: 2022-11-28" "$@"
}

echo "== 1) 校验 token"
api "https://api.github.com/user" | python3 -c "import json,sys;d=json.load(sys.stdin);print('login:',d.get('login') or d.get('message'))"

echo "== 2) 确认 tag 存在"
api "https://api.github.com/repos/$OWNER_REPO/git/ref/tags/$TAG" \
  | python3 -c "import json,sys;d=json.load(sys.stdin);print('tag object:',d.get('object',{}).get('sha') or d.get('message'))"

echo "== 3) 创建 release $TAG"
if api "https://api.github.com/repos/$OWNER_REPO/releases/tags/$TAG" | grep -q '"tag_name"'; then
  REL_ID=$(api "https://api.github.com/repos/$OWNER_REPO/releases/tags/$TAG" \
    | python3 -c "import json,sys;print(json.load(sys.stdin)['id'])")
  echo "release 已存在 id=$REL_ID，跳过创建"
else
  REL_ID=$(python3 - "$TAG" "$NOTES" <<'PY'
import json, os, subprocess, sys
tag, notes = sys.argv[1], sys.argv[2]
body = open(notes, encoding='utf-8').read() if os.path.exists(notes) else ""
payload = json.dumps({
    "tag_name": tag,
    "name": tag,
    "body": body,
    "draft": False,
    "prerelease": False,
})
out = subprocess.run([
    "curl", "-sS", "--max-time", "90", "-X", "POST",
    "-H", f"Authorization: Bearer {os.environ['GITHUB_TOKEN']}",
    "-H", "Accept: application/vnd.github+json",
    "https://api.github.com/repos/Xposed-Modules-Repo/io.github.freesol916.frhelper.nagfree/releases",
    "-d", payload,
], capture_output=True, text=True).stdout
d = json.loads(out)
print(d.get("id") or ("ERR:" + str(d.get("message"))))
PY
)
  echo "release id = $REL_ID"
fi
case "$REL_ID" in ERR:*|"") echo "创建 release 失败: $REL_ID" >&2; exit 1; esac

echo "== 4) 上传 APK"
python3 - "$REL_ID" "$APK" "$VER" <<'PY'
import json, os, subprocess, sys
rel, apk, ver = sys.argv[1], sys.argv[2], sys.argv[3]
name = f"NagFree-{ver}.apk"
out = subprocess.run([
    "curl", "-sS", "--max-time", "300", "--data-binary", f"@{apk}",
    "-H", f"Authorization: Bearer {os.environ['GITHUB_TOKEN']}",
    "-H", "Content-Type: application/vnd.android.package-archive",
    f"https://uploads.github.com/repos/Xposed-Modules-Repo/io.github.freesol916.frhelper.nagfree/releases/{rel}/assets?name={name}",
], capture_output=True, text=True).stdout
d = json.loads(out)
print("asset:", d.get("name"), d.get("size"), d.get("browser_download_url") or d.get("message"))
PY

echo "== 5) 复核"
api "https://api.github.com/repos/$OWNER_REPO/releases/tags/$TAG" \
  | python3 -c "import json,sys;d=json.load(sys.stdin);print('tag:',d.get('tag_name'));[print(' ',a['name'],a['size'],a['state']) for a in d.get('assets',[])]"
