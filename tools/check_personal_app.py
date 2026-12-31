from pathlib import Path
import re
root = Path("app/src/main")
pattern = re.compile(r"cajuz\s+for\s+schools|/cfs/v1(?:/|\b)|schools\.cajuz\.tech|domain\.cfs|cajuz_cfs_|cajuz_school_", re.I)
hits = []
for path in root.rglob("*"):
    if path.suffix in (".kt", ".java", ".xml", ".json", ".html", ".js", ".txt"):
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            if pattern.search(line):
                hits.append(f"{path}:{number}")
if hits:
    raise SystemExit("Retired integration references:\n" + "\n".join(hits))
print("No retired integration references matched in app/src/main text files.")

# Travel is retired from the app; compatibility wire data remains untouched.
ui = root / "java/com/wa/beastclient/ui"
assert not list((ui / "screens").glob("*Travel*.kt"))
assert "CAJUZ_TRAVEL_TAB_ID" not in (ui / "screens/HomeScreen.kt").read_text()
assert "TravelDrivePane" not in (ui / "screens/GoogleDriveEntry.kt").read_text()
assert "BrazilianDateButton" in (ui / "screens/CajuzFinanceScreen.kt").read_text()

# Removed UI/network implementations cannot be revived by legacy preferences.
# Local draft recovery, parsers and immutable Drive history must remain.
sources = "\n".join(p.read_text(encoding="utf-8") for p in (root / "java").rglob("*.kt"))
for name in (
    "CajuzMailScreen", "CajuzInboxLaterMail", "CajuzMailFolderTabs",
    "GmailReplyBar", "GoogleMailTaskDialog", "GoogleNewDraftDialog",
    "GoogleGmailSource", "GoogleMailContacts", "ImapMailSource",
    "CachedImapMailSource", "GmailSmtpReplySender", "TravelMapPoint",
    "TravelMediaRemote", "TravelMediaRepository", "SocialDriveTransport",
    "requestSocial",
):
    assert not re.search(r"\b" + name + r"\b", sources), "Retired symbol: " + name
for name in ("CajuzLegacyMailDraftRecovery", "LegacyMailReplyDraft", "legacyReplyDrafts",
             "DriveNamespace", "SocialDriveContract", "TravelMediaInfo",
             "CajuzFeedStatusStrip", "ChannelsTabContent"):
    assert re.search(r"\b" + name + r"\b", sources), "Required preservation: " + name
assert "require(module in visibleCarluzGoogleModules)" in (root / "java/com/wa/beastclient/domain/google/GoogleAccess.kt").read_text()
print("Retired interfaces and live transports absent; recovery and native feed preserved.")

for name in ("CajuzInstagramDirectPane", "EmojiStyleDialog", "EmojiFontManager", "TravelSummary",
             "TravelScheduleConflictException", "resolveTravelConflict", "editTripCover", "WuppBrandMark"):
    assert not re.search(r"\b" + name + r"\b", sources), "Retired residue: " + name
for name in ("androidx.webkit:webkit", "com.sun.mail:", "org.jsoup:jsoup"):
    assert name not in Path("app/build.gradle.kts").read_text(), "Retired dependency: " + name
for name in ("javax.mail", "javax.activation", "org.jsoup", "androidx.webkit"):
    assert name not in sources, "Retired library import: " + name
assert "CajuzLegacyMailDraftRecovery" in sources and "legacyReplyDrafts" in sources
print("Residue cleanup checked: disabled Direct, mail transports and emoji customization absent.")
