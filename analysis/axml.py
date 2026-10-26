import struct, sys, zipfile

# 最小化 AXML(binary XML) 解析器
ANDROID_ATTRS = {
    0x01010003: "name", 0x01010000: "theme", 0x01010001: "label",
    0x01010010: "screenOrientation", 0x01010018: "authorities",
    0x01010024: "value", 0x01010025: "resource", 0x01010026: "mimeType",
    0x01010027: "scheme", 0x01010028: "host", 0x01010029: "port",
    0x0101002a: "path", 0x0101002b: "pathPrefix", 0x0101002c: "pathPattern",
    0x0101020c: "minSdkVersion", 0x0101021b: "versionCode", 0x0101021c: "versionName",
    0x01010270: "targetSdkVersion", 0x01010271: "maxSdkVersion",
    0x0101021e: "debuggable", 0x0101021f: "exported",
    0x01010225: "process", 0x0101020a: "permission",
    0x0101021d: "sharedUserId", 0x01010572: "usesCleartextTraffic",
    0x0101001e: "configChanges", 0x0101001f: "windowSoftInputMode",
    0x01010232: "allowBackup", 0x0101000f: "enabled", 0x0101000e: "excludeFromRecents",
    0x01010020: "launchMode", 0x0101020b: "taskAffinity",
}


def parse_pool(d, off):
    typ, hsize, size = struct.unpack_from("<HHI", d, off)
    count, style_count, flags, strings_start, styles_start = struct.unpack_from("<IIIII", d, off + 8)
    utf8 = (flags & 0x100) != 0
    offsets = struct.unpack_from("<%dI" % count, d, off + hsize)
    base = off + strings_start
    out = []
    for o in offsets:
        p = base + o
        if utf8:
            # u16len, u8len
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
    return out, size


def main(path):
    z = zipfile.ZipFile(path)
    d = z.read("AndroidManifest.xml")
    pool = []
    depth = 0
    i = 8
    while i < len(d):
        typ, hsize, size = struct.unpack_from("<HHI", d, i)
        if size == 0:
            break
        if typ == 0x0001:
            pool, _ = parse_pool(d, i)
        elif typ == 0x0102:  # START_ELEMENT
            ns, name = struct.unpack_from("<iI", d, i + 16)
            attr_start, attr_size, attr_count = struct.unpack_from("<HHH", d, i + 24)
            attrs = []
            ap = i + 16 + attr_start
            for _ in range(attr_count):
                a_ns, a_name, a_raw, a_type, a_data = struct.unpack_from("<iIHBB", d, ap)
                # 实际布局: ns(4) name(4) rawValue(4) typedValue(size2,res0 1,dataType 1,data 4)
                a_ns, a_name, a_raw = struct.unpack_from("<iii", d, ap)
                a_size, a_res0, a_type, a_data = struct.unpack_from("<HBBI", d, ap + 12)
                aname = pool[a_name] if a_name >= 0 else ""
                if a_raw >= 0:
                    val = pool[a_raw]
                elif a_type == 0x12:
                    val = "true" if a_data else "false"
                elif a_type == 0x10:
                    val = str(a_data)
                elif a_type == 0x01:
                    val = "#%08x" % a_data
                else:
                    val = "@0x%08x" % a_data
                key = ANDROID_ATTRS.get(a_name, aname)
                attrs.append((key, val))
                ap += 20
            nm = pool[name] if name >= 0 else "?"
            if nm not in ("manifest",):
                print("  " * depth + "<" + nm + " " + " ".join('%s="%s"' % a for a in attrs) + ">")
            else:
                print("<manifest " + " ".join('%s="%s"' % a for a in attrs) + ">")
            depth += 1
        elif typ == 0x0103:
            depth -= 1
        i += size


if __name__ == "__main__":
    main(sys.argv[1])
