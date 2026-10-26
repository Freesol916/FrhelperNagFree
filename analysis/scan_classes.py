import re, glob, collections

pat = re.compile(rb"L[a-zA-Z0-9_$/]{4,120};")
names = set()
for f in sorted(glob.glob("apk/dex/*.dex")):
    d = open(f, "rb").read()
    for m in pat.finditer(d):
        names.add(m.group(0)[1:-1].decode("utf-8", "ignore"))

print("total class descriptors:", len(names))

groups = {
    "VIP/MEMBER": ["vip", "member", "premium", "pro_", "privilege", "svip"],
    "PAY/PURCHASE": ["pay", "purchase", "billing", "order", "goods", "sku", "subscribe", "subscri"],
    "DIALOG/POPUP": ["dialog", "popup", "popwin", "float", "promot", "advert", "adsdk", "banner", "interstitial", "splash"],
    "UPGRADE/TRIAL": ["upgrade", "trial", "expire", "limit", "quota"],
}
for g, kws in groups.items():
    hits = sorted(n for n in names if any(k in n.lower() for k in kws))
    print(f"\n===== {g} ({len(hits)}) =====")
    for h in hits[:200]:
        print("   ", h)
