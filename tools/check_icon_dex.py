#!/usr/bin/env python3
"""Verify generated vector references in all APK DEX files resolve."""
import re
import struct
import sys
import zipfile
from trim_material_icons import candidate

def definitions(path):
    defined = set()
    types = set()
    with zipfile.ZipFile(path) as z:
        for n in z.namelist():
            if not re.fullmatch(r"classes\d*\.dex", n): continue
            b = z.read(n)
            u = lambda i: struct.unpack_from("<I", b, i)[0]
            so, nt, to, nc, co = u(60), u(64), u(68), u(96), u(100)
            names = []
            for i in range(nt):
                pos = u(so + 4*u(to + 4*i))
                while b[pos] & 128: pos += 1
                pos += 1
                name = b[pos:b.index(0, pos)].decode("utf-8", "replace")
                names.append(name)
            types.update(names)
            defined.update(names[u(co + 32*i)] for i in range(nc))
    return defined, types

def vector(n):
    return n.startswith("L") and n.endswith(";") and candidate(n[1:-1] + ".class")

if __name__ == "__main__":
    defined, types = definitions(sys.argv[1])
    refs = {n for n in types if vector(n)}
    icons = {n for n in defined if vector(n)}
    assert not refs - icons, f"Missing vector class refs: {refs-icons}"
    assert 0 < len(icons) < 2000, f"Unexpected filtered vector count {len(icons)}"
    print(f"{len(icons)} vector classes, all DEX type references resolve")
    if len(sys.argv) > 2:
        old, _ = definitions(sys.argv[2])
        assert icons <= old, "Unexpected new vector definition"
        print(f"Original vector classes: {sum(map(vector,old))}; new: {len(icons)}")
        lost = {n for n in old-defined if not vector(n)}
        assert not lost, f"Unexpected non-vector definitions removed: {lost}"
        print("All previous non-vector classes retained")
