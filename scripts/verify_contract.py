"""Check API label codes against guidance and Android translations without extra packages."""

import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path
from urllib.parse import urlparse

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "api"))
from labels import ALLOWED_LABELS  # noqa: E402


def main():
    guidance = json.loads((ROOT / "guidance" / "content.json").read_text(encoding="utf-8"))
    conditions = guidance["conditions"]
    expected = {f"{crop}.{label}" for crop, labels in ALLOWED_LABELS.items() for label in labels if label != "unsupported"}
    assert set(conditions) == expected, f"Condition codes mismatch: {set(conditions) ^ expected}"
    for code, entry in conditions.items():
        assert urlparse(entry["source"]).scheme == "https", code
        for lang in ("en", "si", "ta"):
            for key in ("title", "symptoms", "next"):
                assert entry[lang][key].strip(), f"Missing {lang}.{key} for {code}"

    resource_root = ROOT / "android" / "app" / "src" / "main" / "res"
    resources = {}
    for locale in ("values", "values-si", "values-ta"):
        tree = ET.parse(resource_root / locale / "strings.xml")
        resources[locale] = {node.attrib["name"] for node in tree.getroot()}
    assert resources["values"] == resources["values-si"] == resources["values-ta"], "Locale resource keys differ"
    kotlin = "\n".join(p.read_text(encoding="utf-8") for p in (ROOT / "android").rglob("*.kt"))
    used = set(re.findall(r"R\.string\.([A-Za-z_][A-Za-z_0-9]*)", kotlin))
    assert used <= resources["values"], f"Missing Android strings: {used - resources['values']}"
    print(f"OK: {len(conditions)} condition entries, 3 complete locales, {len(used)} Android string references")


if __name__ == "__main__":
    main()
