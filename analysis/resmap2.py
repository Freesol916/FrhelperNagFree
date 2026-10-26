import re, glob, json, sys, os

# 解析 aapt2 dump resources: id -> [type, name, default_text]
res = {}
cur = None
with open("res_dump.txt", "r", encoding="utf-8", errors="replace") as f:
    for line in f:
        m = re.match(r"\s*resource (0x[0-9a-f]+) (\w+)/(\S+)", line)
        if m:
            cur = m.group(1)
            res[cur] = [m.group(2), m.group(3), ""]
            continue
        m2 = re.match(r'\s*\(\) "(.*)"\s*$', line)
        if m2 and cur and not res[cur][2]:
            res[cur][2] = m2.group(1)

# 每套 R 类独立建表: package -> {field: id}
rmaps = {}
for path in glob.glob("src/sources/**/R.java", recursive=True):
    txt = open(path, encoding="utf-8", errors="replace").read()
    pkg = re.search(r"^package ([\w.]+);", txt, re.M)
    pkg = pkg.group(1) if pkg else path
    f2i = {}
    for m in re.finditer(r"public static (?:final )?class string \{(.*?)\n    \}", txt, re.S):
        for mm in re.finditer(r"public static (?:final )?int (\w+) = (0x[0-9a-f]+);", m.group(1)):
            f2i[mm.group(1)] = mm.group(2)
    rmaps[pkg] = f2i
    print("R package:", pkg, "fields:", len(f2i))

json.dump({"res": res, "rmaps": rmaps}, open("resmap2.json", "w", encoding="utf-8"), ensure_ascii=False)

def resolve(srcfile, field):
    txt = open(srcfile, encoding="utf-8", errors="replace").read()
    m = re.search(r"^import ([\w.]+)\.R;", txt, re.M)
    pkg = m.group(1) if m else "com.eusoft.dict"
    rid = rmaps.get(pkg, {}).get(field)
    if not rid:
        return pkg, None, None
    r = res.get(rid)
    return pkg, (r[1] if r else "?"), (r[2] if r else "")

if __name__ == "__main__":
    src = sys.argv[1]
    for fld in sys.argv[2:]:
        pkg, name, text = resolve(src, fld)
        print(f"[{pkg}] {fld:5} -> {name} : {text}")
