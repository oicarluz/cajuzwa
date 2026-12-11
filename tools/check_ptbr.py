#!/usr/bin/env python3
"""Check localized resource keys and placeholder consistency; report coverage."""
from pathlib import Path
from collections import Counter
import re
import xml.etree.ElementTree as ET

ROOT = Path("app/src/main/res")
FMT = re.compile(r"%(?:\d+\$)?(?:[-#+ 0,(]*\d*(?:\.\d+)?)?[a-zA-Z%]")

def load(directory):
    result = {}
    for p in sorted(directory.glob("*.xml")):
        root = ET.parse(p).getroot()
        for e in root:
            if e.tag not in ("string", "plurals") or e.get("translatable") == "false":
                continue
            key = (e.tag, e.get("name"))
            if key in result:
                raise SystemExit(f"Duplicate {key} in {p}")
            result[key] = e
    return result

def formats(e):
    return Counter(FMT.findall("".join(e.itertext())))

base = load(ROOT / "values")
pt = load(ROOT / "values-pt-rBR")
errors = []
for key, value in pt.items():
    source = base.get(key)
    if source is None:
        errors.append(f"Unknown key {key}")
        continue
    if value.tag == "string":
        if formats(value) != formats(source):
            errors.append(f"Format mismatch: {key}")
    else:
        src = {e.get("quantity"): e for e in source}
        for item in value:
            q = item.get("quantity")
            target = src.get(q, src.get("other"))
            if target is None or formats(item) != formats(target):
                errors.append(f"Plural format mismatch: {key}/{q}")
        if not any(e.get("quantity") == "other" for e in value):
            errors.append(f"Missing other: {key}")
missing = base.keys() - pt.keys()
for key in sorted(missing):
    errors.append(f"Missing pt-BR resource: {key}")
covered = len(base.keys() & pt.keys())
print(f"pt-BR: {covered}/{len(base)} resources ({100*covered/len(base):.1f}%)")
if errors:
    raise SystemExit("\n".join(errors))
