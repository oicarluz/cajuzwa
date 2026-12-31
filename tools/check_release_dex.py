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
retired = {
    b"Lcom/wa/beastclient/ui/screens/CajuzMailScreenKt;",
    b"Lcom/wa/beastclient/ui/screens/CajuzInboxLaterMailKt;",
    b"Lcom/wa/beastclient/ui/screens/GoogleNewDraftDialogKt;",
    b"Lcom/wa/beastclient/domain/google/GoogleGmailSource;",
    b"Lcom/wa/beastclient/domain/mail/ImapMailSource;",
    b"Lcom/wa/beastclient/domain/mail/GmailSmtpReplySender;",
    b"Lcom/wa/beastclient/domain/google/SocialDriveTransport;",
    b"Lcom/wa/beastclient/domain/google/TravelMapPoint;",
    b"Lcom/wa/beastclient/domain/google/TravelMediaRemote;",
}
# Deprecated mail and Instagram libraries and disabled emoji customization must not ship.
retired_prefixes = (
    b"Landroidx/webkit/", b"Ljavax/mail/", b"Ljavax/activation/", b"Lcom/sun/mail/", b"Lorg/jsoup/",
    b"Lcom/wa/beastclient/ui/screens/CajuzInstagramDirectPane",
    b"Lcom/wa/beastclient/data/emoji/EmojiFontManager", b"Lcom/wa/beastclient/ui/components/EmojiStyleDialog",
    b"Lcom/wa/beastclient/domain/google/TravelSummary", b"Lcom/wa/beastclient/domain/google/TravelSchedule",
)
expected.update({
    b"Lcom/wa/beastclient/ui/screens/CajuzLegacyMailDraftRecoveryKt;",
    b"Lcom/wa/beastclient/domain/mail/OfflineMailCache;",
    b"Lcom/wa/beastclient/domain/google/DriveNamespace;",
})
with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(apk) as archive:
    names = sorted(n for n in archive.namelist() if re.fullmatch(r"classes(?:[0-9]+)?\.dex", n))
    assert names, "Release APK lacks DEX"
    for name in names:
        path = pathlib.Path(temp) / name
        data = archive.read(name)
        path.write_bytes(data)
        subprocess.run([str(dexdump), "-f", str(path)], check=True, stdout=subprocess.DEVNULL)
        expected = {item for item in expected if item not in data}
        assert not any(item in data for item in retired), "Retired implementation remains in DEX"
        assert not any(item in data for item in retired_prefixes), "Retired library or component remains in DEX"
    assert not expected, f"Missing unminified app descriptors: {expected}"
    print(f"Checked {len(names)} release DEX headers; app class names retained; non-minified build confirmed.")
    print("Android runtime startup verification remains necessary.")
