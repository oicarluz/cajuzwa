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
