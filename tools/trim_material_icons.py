#!/usr/bin/env python3
"""Retain the exact compiled Material vector classes referenced by any packaged class.

Used only via the opt-in release ScopedArtifact.CLASSES transform, before D8.
No re-encoding or optimization of class bytecode; no change to vector drawings.
"""
import argparse
from collections import deque
from pathlib import Path
import re
import zipfile

PREFIX = b"androidx/compose/material/icons/"
VECTOR = re.compile(rb"androidx/compose/material/icons/(?:automirrored/)?(?:filled|outlined|rounded|sharp|twotone)/[A-Za-z0-9_]+Kt(?:\$[A-Za-z0-9_$]+)?")
DOTTED_VECTOR = re.compile(rb"androidx\.compose\.material\.icons\.(?:automirrored\.)?(?:filled|outlined|rounded|sharp|twotone)\.[A-Za-z0-9_]+Kt(?:\$[A-Za-z0-9_$]+)?")

def candidate(name):
    return name.endswith(".class") and bool(VECTOR.fullmatch(name[:-6].encode("utf-8")))

def family(name):
    return name.split("$", 1)[0] + ".class" if "$" in name else name

def references(data, candidates):
    # Constant pool class/descriptors, annotations and string-based exact class names
    # are all retained; scan the unchanged bytes conservatively.
    names = {m.decode("ascii") + ".class" for m in VECTOR.findall(data)}
    names.update(m.decode("ascii").replace(".", "/") + ".class" for m in DOTTED_VECTOR.findall(data))
    return names & candidates

def read_entries(paths):
    entries = {}
    def add(name, data):
        if name in entries:
            if entries[name] != data and name.endswith(".class"):
                raise ValueError(f"Conflicting duplicate class: {name}")
            if entries[name] != data and not name.startswith("META-INF/"):
                raise ValueError(f"Conflicting duplicate resource: {name}")
            # Java resources are packaged separately by AGP; preserve the first
            # metadata entry here, as in AGP's transformAllClasses recipe.
            return
        entries[name] = data
    for path in paths:
        if path.is_dir():
            for f in sorted(path.rglob("*")):
                if f.is_file():
                    add(f.relative_to(path).as_posix(), f.read_bytes())
        else:
            with zipfile.ZipFile(path) as z:
                for f in z.infolist():
                    if not f.is_dir():
                        add(f.filename, z.read(f))
    return entries

def select(entries):
    candidates = {name for name in entries if candidate(name)}
    keep = set(entries) - candidates
    families = {}
    for name in candidates:
        families.setdefault(family(name), set()).add(name)
    roots = set()
    for name in keep:
        if name.endswith(".class"):
            roots.update(references(entries[name], candidates))
    queue = deque(roots)
    while queue:
        name = queue.popleft()
        if name in keep:
            continue
        keep.add(name)
        queue.extend(families[family(name)] - keep)
        queue.extend(references(entries[name], candidates) - keep)
    # Verify reference closure independently before writing.
    for name in keep:
        if name.endswith(".class"):
            missing = references(entries[name], candidates) - keep
            if missing:
                raise ValueError(f"Icon reference closure failed: {name}: {sorted(missing)}")
    return keep, candidates

def run(paths, output, require_reduction=False):
    entries = read_entries(paths)
    keep, candidates = select(entries)
    remaining = candidates & keep
    if require_reduction and (len(candidates) < 1000 or not remaining or len(remaining) >= len(candidates)):
        raise ValueError(f"Unexpected Material class inventory: {len(candidates)} -> {len(remaining)}")
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED) as z:
        for name in sorted(keep):
            info = zipfile.ZipInfo(name)
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, entries[name])
    with zipfile.ZipFile(output) as z:
        assert set(z.namelist()) == keep
        assert all(z.read(name) == entries[name] for name in keep), "Class/resource bytes changed"
    print(f"Material vector classes retained verbatim: {len(candidates)} -> {len(remaining)} ({len(candidates - keep)} removed)")
    print(f"All {len(keep - candidates)} non-vector entries preserved")

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--inputs", type=Path, required=True)
    p.add_argument("--output", type=Path, required=True)
    p.add_argument("--require-reduction", action="store_true")
    a = p.parse_args()
    paths = [Path(line) for line in a.inputs.read_text(encoding="utf-8").splitlines() if line]
    run(paths, a.output, a.require_reduction)
