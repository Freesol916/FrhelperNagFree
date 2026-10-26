import struct, zipfile, sys, re

def parse_pool(d, off):
    typ, hsize, size = struct.unpack_from("<HHI", d, off)
    count, style_count, flags, strings_start, styles_start = struct.unpack_from("<IIIII", d, off + 8)
    utf8 = (flags & 0x100) != 0
    offsets = struct.unpack_from("<%dI" % count, d, off + hsize)
    base = off + strings_start
    out = []
    for o in offsets:
        p = base + o
        try:
            if utf8:
                n = d[p]; p += 1
                if n & 0x80:
                    p += 1
                n = d[p]; p += 1
                if n & 0x80:
                    n = ((n & 0x7f) << 8) | d[p]; p += 1
                out.append(d[p:p + n].decode("utf-8", "replace"))
            else:
                n = struct.unpack_from("<H", d, p)[0]; p += 2
                if n & 0x8000:
                    n2 = struct.unpack_from("<H", d, p)[0]; p += 2
                    n = ((n & 0x7fff) << 16) | n2
                out.append(d[p:p + n * 2].decode("utf-16-le", "replace"))
        except Exception:
            out.append("")
    return out

z = zipfile.ZipFile("apk/base.apk")
d = z.read("resources.arsc")
typ, hsize, size, pkgcount = struct.unpack_from("<HHII", d, 0)
print("arsc type=%x hsize=%d size=%d pkgs=%d" % (typ, hsize, size, pkgcount))
pool = parse_pool(d, hsize)
print("global strings:", len(pool))

KW = ["会员", "开通", "试用", "订阅", "特惠", "限时", "升级", "优惠", "折扣", "立即", "解锁", "付费", "购买", "元/"]
hits = [(i, s) for i, s in enumerate(pool) if any(k in s for k in KW)]
print("hits:", len(hits))
for i, s in hits:
    s1 = s.replace("\n", "\\n")
    print("[%5d] %s" % (i, s1[:150]))
