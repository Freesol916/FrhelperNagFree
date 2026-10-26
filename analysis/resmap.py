import re, glob, json, os, sys

# 1) 解析 aapt2 dump resources 输出，建立 id -> (type/name, 默认文案)
res = {}
cur = None
with open("res_dump.txt", "r", encoding="utf-8", errors="replace") as f:
    for line in f:
        m = re.match(r"\s*resource (0x[0-9a-f]+) (\w+)/(\S+)", line)
        if m:
            cur = (m.group(2), m.group(3))
            res[m.group(1)] = [cur[0], cur[1], ""]
            continue
        m2 = re.match(r'\s*\(\) "(.*)"\s*$', line)
        if m2 and cur:
            for k, v in res.items():
                if v[0] == cur[0] and v[1] == cur[1] and not v[2]:
                    res[k][2] = m2.group(1)
                    break

# 2) 解析各 R.java，建立 字段名 -> 资源 id（仅 string 内部类）
field2id = {}
for path in glob.glob("src/sources/**/R.java", recursive=True):
    txt = open(path, encoding="utf-8", errors="replace").read()
    # 定位 class string { ... }
    for m in re.finditer(r"public static (?:final )?class string \{(.*?)\n    \}", txt, re.S):
        body = m.group(1)
        for mm in re.finditer(r"public static (?:final )?int (\w+) = (0x[0-9a-f]+);", body):
            field2id.setdefault(mm.group(1), mm.group(2))

out = {}
for fld, rid in field2id.items():
    if rid in res:
        out[fld] = {"id": rid, "name": res[rid][1], "text": res[rid][2][:200]}

json.dump(out, open("resmap.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
print("string fields mapped:", len(out), " total resources:", len(res))

for k in sys.argv[1:]:
    v = out.get(k)
    print(f"{k:6} -> {v['name'] if v else '??'} : {v['text'] if v else ''}")
