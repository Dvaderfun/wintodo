"""Refresh the small, pinned Material Symbols Rounded set used by Wintodo. No font runtime."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.request import urlopen
import json
import xml.etree.ElementTree as ET
from xml.sax.saxutils import quoteattr

MOBILE = Path(__file__).resolve().parents[1]
ANDROID = MOBILE / "androidApp/src/main"
IOS = MOBILE / "iosApp/Assets.xcassets"
REV = "10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7"
BASE = f"https://raw.githubusercontent.com/google/material-design-icons/{REV}"
SYMBOLS = {
    "back": "arrow_back", "calendar": "calendar_month",
    "day": "light_mode", "done": "check_circle", "lists": "format_list_bulleted",
    "plus": "add", "settings": "settings", "star": "star_fill1", "star_outline": "star",
    "close": "close", "check": "check", "search": "search", "more": "more_horiz",
    "note": "notes", "steps": "checklist", "circle": "radio_button_unchecked",
    "up": "arrow_upward", "down": "arrow_downward", "edit": "edit", "delete": "delete",
    "move_to": "drive_file_move", "sort": "sort", "bulb": "lightbulb", "expand": "expand_more",
    "remind": "notifications", "repeat": "repeat",
    "all": "all_inclusive", "home": "home", "new_group": "create_new_folder",
    "account_manage": "manage_accounts", "contrast": "contrast", "palette": "palette",
    "week": "date_range", "files": "file_open", "license": "description", "forward": "chevron_right",
}
INFO = {"version": 1, "author": "xcode"}

def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data if isinstance(data, bytes) else data.encode("utf-8"))

def symbol(item):
    alias, variant = item
    name = variant.removesuffix("_fill1")
    with urlopen(f"{BASE}/symbols/web/{name}/materialsymbolsrounded/{variant}_24px.svg", timeout=35) as response:
        svg = response.read()
    root = ET.fromstring(svg)
    assert root.get("viewBox") == "0 -960 960 960", name
    assert all(p.tag.endswith("}path") and p.get("d") and not p.get("transform") for p in root), name
    mirror = ' android:autoMirrored="true"' if alias in ("back", "move_to", "forward") else ""
    paths = "\n".join('        <path android:fillColor="#FF000000" android:pathData='+quoteattr(p.attrib["d"])+' />' for p in root)
    write(ANDROID / f"res/drawable/ic_{alias}.xml", f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Google Material Symbols Rounded: {variant}, Apache-2.0. Converted from SVG; see mobile/tools/update-material-symbols.py. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp" android:viewportWidth="960" android:viewportHeight="960"{mirror}>
    <group android:translateY="960">
{paths}
    </group>
</vector>
''')
    if alias not in {"day", "calendar", "done", "lists", "plus", "settings", "star", "star_outline", "close", "search", "more", "note", "steps", "circle", "bulb", "expand"}:
        return  # SwiftUI provides its own navigation and menu affordances.
    assets = IOS / f"ic_{alias}.imageset"
    write(assets / "symbol.svg", svg)
    write(assets / "Contents.json", json.dumps({"images": [{"filename":"symbol.svg","idiom":"universal"}], "info": INFO,
          "properties":{"preserves-vector-representation":True,"template-rendering-intent":"template"}}, indent=2)+"\n")

if __name__ == "__main__":
    with ThreadPoolExecutor(max_workers=6) as pool:
        list(pool.map(symbol, SYMBOLS.items()))
    write(IOS / "Contents.json", json.dumps({"info": INFO}, indent=2)+"\n")
    with urlopen(BASE + "/LICENSE", timeout=35) as response:
        license_bytes = response.read()
    write(MOBILE / "licenses/MaterialSymbols-LICENSE.txt", license_bytes)
