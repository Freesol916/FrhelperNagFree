import re, glob, json, sys

d = json.load(open("resmap2.json", encoding="utf-8"))
res = d["res"]          # id -> [type, name, text]
rmaps = d["rmaps"]      # pkg -> {field: id}

KW = sys.argv[1] if len(sys.argv) > 1 else "会员"
TYPES = ("string",)

# 1) 找出文案命中的字符串资源
targets = {}   # id -> (name, text)
for rid, (typ, name, text) in res.items():
    if typ in TYPES and KW in (text or ""):
        targets[rid] = (name, text)

print(f"命中 {len(targets)} 条字符串资源\n")

# 2) 每个 id 对应的字段名
id2fields = {}
for pkg, f2i in rmaps.items():
    for fld, rid in f2i.items():
        if rid in targets:
            id2fields.setdefault(rid, []).append((pkg, fld))

# 3) 在源码中查找引用（只扫 com/eusoft 与混淆包，跳过三方库）
files = [p for p in glob.glob("src/sources/**/*.java", recursive=True)
         if not re.search(r"/(androidx|com/google|com/umeng|com/chad|org/|okhttp|retrofit|kotlin)", p)]
print("扫描文件数:", len(files))

# 预处理：每个文件的 import R 包
content = {}
for p in files:
    try:
        content[p] = open(p, encoding="utf-8", errors="replace").read()
    except Exception:
        pass

hits = []
for rid, (name, text) in sorted(targets.items(), key=lambda x: x[1][0]):
    flds = id2fields.get(rid, [])
    if not flds:
        continue
    found = []
    for pkg, fld in flds:
        pat = re.compile(r"R\.string\." + re.escape(fld) + r"\b")
        for p, txt in content.items():
            m = re.search(r"^import ([\w.]+)\.R;", txt, re.M)
            ipkg = m.group(1) if m else "com.eusoft.dict"
            if ipkg != pkg:
                continue
            for mm in pat.finditer(txt):
                ln = txt.count("\n", 0, mm.start()) + 1
                found.append(f"{p}:{ln}")
    if found:
        hits.append((name, text, flds, found))

print(f"\n被代码引用的命中项: {len(hits)}\n")
for name, text, flds, found in hits:
    print(f"### {name}  「{text[:60]}」")
    print(f"    字段: {[f'{p}.{f}' for p, f in flds]}")
    for f in found[:8]:
        print(f"    -> {f}")
    print()
