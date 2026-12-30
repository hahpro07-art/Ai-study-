import json, os, sys
os.environ["HF_HUB_DISABLE_XET"] = "1"
from pathlib import Path
import re
for path in sorted(Path("app/src/main/java/com/example").rglob("*.kt")):
    data=path.read_text()
    arabic=sum(1 for line in data.splitlines() if re.search(r'"[^"]*[ء-ي]', line))
    if arabic or ("ui/" in str(path) and re.search(r'(?:Text|title|label|contentDescription)\s*[=(]\s*"[a-zA-Z]',data)):
        print("KFILE",str(path).split("example/")[1],arabic)
