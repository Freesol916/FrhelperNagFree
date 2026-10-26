import re, sys, glob, os

KW = ["开通会员", "会员", "升级", "立即开通", "试用", "特惠", "限时", "订阅", "续费", "付费", "购买", "解锁", "PRO", "VIP"]

def extract_strings(data):
    # 提取可打印 ASCII 与 UTF-8 CJK 片段（dex 字符串池为 MUTF-8）
    out = []
    buf = bytearray()
    for b in data:
        if 0x20 <= b < 0x7f or b >= 0x80:
            buf.append(b)
        else:
            if len(buf) >= 3:
                out.append(buf.decode("utf-8", "ignore"))
            buf = bytearray()
    if len(buf) >= 3:
        out.append(buf.decode("utf-8", "ignore"))
    return out

files = sorted(glob.glob("dex/*.dex"))
for f in files:
    data = open(f, "rb").read()
    strs = extract_strings(data)
    hits = []
    for i, s in enumerate(strs):
        if any(k in s for k in KW):
            lo = max(0, i - 4); hi = min(len(strs), i + 5)
            hits.append((i, strs[lo:hi]))
    if hits:
        print(f"\n########## {f}  hits={len(hits)} ##########")
        for i, ctx in hits[:120]:
            print(f"--[{i}]--")
            for c in ctx:
                mark = ">>" if any(k in c for k in KW) else "  "
                print(f"  {mark} {c[:160]}")
