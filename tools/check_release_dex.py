#!/usr/bin/env python3
"""Structural verification of the release DEX; does not claim a device ART verification."""
import pathlib
import re
import subprocess
import sys
import tempfile
import zipfile

apk, dexdump = map(pathlib.Path, sys.argv[1:3])
expected = {
    b"Lcom/wa/beastclient/ui/screens/HomeScreenKt;",
    b"Lcom/wa/beastclient/ui/screens/ChatScreenKt;",
    b"Lcom/wa/beastclient/ui/screens/CajuzConversationChromeKt;",
    b"Lcom/wa/beastclient/ui/screens/CajuzConversationTabsKt;",
}
with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(apk) as archive:
    names = sorted(n for n in archive.namelist() if re.fullmatch(r"classes(?:[0-9]+)?\.dex", n))
    assert names, "Release APK lacks DEX"
    for name in names:
        path = pathlib.Path(temp) / name
        data = archive.read(name)
        path.write_bytes(data)
        subprocess.run([str(dexdump), "-f", str(path)], check=True, stdout=subprocess.DEVNULL)
        expected = {item for item in expected if item not in data}
    assert not expected, f"Missing unminified app descriptors: {expected}"
    print(f"Checked {len(names)} release DEX headers; app class names retained; non-minified build confirmed.")
    print("Android runtime startup verification remains necessary.")
