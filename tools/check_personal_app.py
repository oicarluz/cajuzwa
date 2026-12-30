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
