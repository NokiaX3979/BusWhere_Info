#!/usr/bin/env python3
"""删除 class 文件里方法上的 MethodParameters 属性。

build-tools 34 自带的 D8(8.2.2-dev) 解析 javac 21 为桥接方法生成的
"<no name> mandated" MethodParameters 时会 NPE，这里把该属性剥掉即可。
"""
import os
import struct
import sys


def parse_cp(data, off):
    """返回 (cp 结束偏移, {index: utf8 字符串})"""
    count = struct.unpack_from(">H", data, off)[0]
    off += 2
    utf8 = {}
    i = 1
    while i < count:
        tag = data[off]
        off += 1
        if tag == 1:
            ln = struct.unpack_from(">H", data, off)[0]
            off += 2
            utf8[i] = data[off:off + ln].decode("utf-8", "replace")
            off += ln
        elif tag in (3, 4):
            off += 4
        elif tag in (5, 6):
            off += 8
            i += 1
        elif tag in (7, 8, 16, 19, 20):
            off += 2
        elif tag in (9, 10, 11, 12, 17, 18):
            off += 4
        elif tag == 15:
            off += 3
        else:
            raise ValueError("unknown cp tag %d" % tag)
        i += 1
    return off, utf8


def strip_attr_table(data, off, utf8, drop_name):
    """跳过并复制属性表，返回 (新字节, 新偏移)"""
    count = struct.unpack_from(">H", data, off)[0]
    off += 2
    out = bytearray(struct.pack(">H", count))
    kept = 0
    for _ in range(count):
        name_idx, ln = struct.unpack_from(">HI", data, off)
        end = off + 6 + ln
        if utf8.get(name_idx) == drop_name:
            off = end
            continue
        out += data[off:end]
        kept += 1
        off = end
    struct.pack_into(">H", out, 0, kept)
    return out, off


def strip_class(data):
    magic, minor, major, cp_count = struct.unpack_from(">IHHH", data, 0)
    if magic != 0xCAFEBABE:
        raise ValueError("not a class file")
    off, utf8 = parse_cp(data, 8)
    out = bytearray(data[:off])
    # access_flags, this_class, super_class, interfaces
    out += data[off:off + 6]
    off += 6
    ifc = struct.unpack_from(">H", data, off)[0]
    out += data[off:off + 2 + 2 * ifc]
    off += 2 + 2 * ifc

    # fields
    fc = struct.unpack_from(">H", data, off)[0]
    out += data[off:off + 2]
    off += 2
    for _ in range(fc):
        out += data[off:off + 6]
        off += 6
        attrs, off = strip_attr_table(data, off, utf8, "MethodParameters")
        out += attrs

    # methods
    mc = struct.unpack_from(">H", data, off)[0]
    out += data[off:off + 2]
    off += 2
    for _ in range(mc):
        out += data[off:off + 6]
        off += 6
        attrs, off = strip_attr_table(data, off, utf8, "MethodParameters")
        out += attrs

    # class attributes
    attrs, off = strip_attr_table(data, off, utf8, "MethodParameters")
    out += attrs
    if off != len(data):
        raise ValueError("trailing bytes")
    return bytes(out)


def main(root):
    changed = 0
    for dirpath, _dirs, files in os.walk(root):
        for fn in files:
            if not fn.endswith(".class"):
                continue
            p = os.path.join(dirpath, fn)
            with open(p, "rb") as f:
                data = f.read()
            if b"MethodParameters" not in data:
                continue
            new = strip_class(data)
            with open(p, "wb") as f:
                f.write(new)
            changed += 1
    print("stripped MethodParameters from %d class files" % changed)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "build/classes")
