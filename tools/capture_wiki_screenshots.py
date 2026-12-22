#!/usr/bin/env python3
"""
Automated multi-language screenshot generator for Antigravity for Android wiki.

Captures cleanly cropped (status bar & nav bar removed) WebP screenshots across all
9 app languages using the local Redroid Android 13 lab (/opt/redroid-lab).

Usage:
    python3 tools/capture_wiki_screenshots.py
    python3 tools/capture_wiki_screenshots.py --langs en fa ar
    python3 tools/capture_wiki_screenshots.py --out docs/wiki/assets --format webp
"""

import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image

REDROID_SH = "/opt/redroid-lab/redroid.sh"
PREFS_PATH = "/data/user/0/com.agy.os/shared_prefs/antigravity_prefs.xml"
PKG_ACTIVITY = "com.agy.os/com.termux.app.AntigravityMainActivity"
TMP_DIR = Path("/opt/redroid-lab/shots/wiki-auto")

# Redroid 720x1600 chrome heights
TOP_CROP_PX = 48
BOTTOM_CROP_PX = 96

LANGS = ["en", "fa", "ar", "he", "es", "ru", "tr", "hi", "zh-CN"]
# Header control button labels per language (injected by AntigravityJsBridge)
RES_DIR_FOR_LANG = {
    "en": "values",
    "fa": "values-fa",
    "ar": "values-ar",
    "he": "values-iw",
    "es": "values-es",
    "ru": "values-ru",
    "tr": "values-tr",
    "hi": "values-hi",
    "zh-CN": "values-zh-rCN",
}

REPO_ROOT = Path(__file__).resolve().parent.parent


def run(cmd: list[str], check: bool = True) -> str:
    res = subprocess.run(cmd, capture_output=True, text=True)
    if check and res.returncode != 0:
        raise RuntimeError(f"Command failed ({res.returncode}): {' '.join(cmd)}\n{res.stderr}")
    return res.stdout


def adb(*args: str, check: bool = True) -> str:
    return run([REDROID_SH, "adb", *args], check=check)


def dump_ui() -> ET.Element:
    TMP_DIR.mkdir(parents=True, exist_ok=True)
    xml_path = TMP_DIR / "ui.xml"
    run([REDROID_SH, "ui", str(xml_path)])
    return ET.parse(xml_path).getroot()


def parse_bounds(bounds: str) -> tuple[int, int, int, int] | None:
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds or "")
    if not m:
        return None
    return tuple(int(x) for x in m.groups())  # type: ignore[return-value]


def tap_bounds(bounds: str) -> None:
    b = parse_bounds(bounds)
    if not b:
        raise ValueError(f"Invalid bounds: {bounds}")
    cx = (b[0] + b[2]) // 2
    cy = (b[1] + b[3]) // 2
    adb("shell", "input", "tap", str(cx), str(cy))


def find_node_by_id(root: ET.Element, short_id: str) -> ET.Element | None:
    suffix = f":id/{short_id}"
    for n in root.iter("node"):
        rid = n.attrib.get("resource-id", "")
        if rid.endswith(suffix) or rid == short_id:
            return n
    return None


def tap_id(short_id: str, wait: float = 0.8, scroll_if_missing: bool = True) -> bool:
    for attempt in range(4 if scroll_if_missing else 1):
        root = dump_ui()
        node = find_node_by_id(root, short_id)
        if node is not None:
            b = parse_bounds(node.attrib.get("bounds", ""))
            if b and b[3] > b[1] and 60 <= (b[1] + b[3]) // 2 <= 1480:
                tap_bounds(node.attrib["bounds"])
                time.sleep(wait)
                return True
        if scroll_if_missing and attempt < 3:
            # Scroll down inside bottom sheet
            adb("shell", "input", "swipe", "360", "1180", "360", "460", "280")
            time.sleep(0.6)
    return False


def capture_clean(out_path: Path, fmt: str = "webp", quality: int = 82) -> None:
    TMP_DIR.mkdir(parents=True, exist_ok=True)
    raw_png = TMP_DIR / "raw.png"
    run([REDROID_SH, "shot", str(raw_png)])
    img = Image.open(raw_png).convert("RGB")
    w, h = img.size
    cropped = img.crop((0, TOP_CROP_PX, w, h - BOTTOM_CROP_PX))
    out_path.parent.mkdir(parents=True, exist_ok=True)
    if fmt == "webp":
        cropped.save(out_path, "WEBP", quality=quality, method=6)
    else:
        cropped.save(out_path, "PNG", optimize=True)


def set_app_locale(lang: str) -> None:
    py = f"""
import re, pathlib
p = pathlib.Path("{PREFS_PATH}")
txt = p.read_text(encoding="utf-8")
if 'name="app_locale"' in txt:
    txt = re.sub(r'<string name="app_locale">.*?</string>', '<string name="app_locale">{lang}</string>', txt)
else:
    txt = txt.replace("</map>", '    <string name="app_locale">{lang}</string>\\n</map>')
if 'name="floating_pill_mode"' in txt:
    txt = re.sub(r'<boolean name="floating_pill_mode" value="[^"]*"\\s*/>', '<boolean name="floating_pill_mode" value="false" />', txt)
else:
    txt = txt.replace("</map>", '    <boolean name="floating_pill_mode" value="false" />\\n</map>')
p.write_text(txt, encoding="utf-8")
"""
    run(["docker", "exec", "redroid-lab", "sh", "-c", f"chmod 660 {PREFS_PATH}"], check=False)
    # Use python on host via docker exec stdin so escaping is trivial
    res = subprocess.run(
        ["docker", "exec", "-i", "redroid-lab", "sh", "-c", "cat > /data/local/tmp/agy_prefs_new.xml && mv /data/local/tmp/agy_prefs_new.xml " + PREFS_PATH],
        input=update_prefs_xml(lang),
        text=True,
        capture_output=True,
    )
    if res.returncode != 0:
        raise RuntimeError(f"Failed updating prefs: {res.stderr}")
    owner = run(["docker", "exec", "redroid-lab", "stat", "-c", "%u:%g", "/data/user/0/com.agy.os"]).strip()
    run(["docker", "exec", "redroid-lab", "chown", owner, PREFS_PATH])
    run(["docker", "exec", "redroid-lab", "chmod", "660", PREFS_PATH])


def update_prefs_xml(lang: str) -> str:
    txt = run(["docker", "exec", "redroid-lab", "cat", PREFS_PATH])
    if 'name="app_locale"' in txt:
        txt = re.sub(r'<string name="app_locale">.*?</string>', f'<string name="app_locale">{lang}</string>', txt)
    else:
        txt = txt.replace("</map>", f'    <string name="app_locale">{lang}</string>\n</map>')
    if 'name="floating_pill_mode"' in txt:
        txt = re.sub(
            r'<boolean name="floating_pill_mode" value="[^"]*"\s*/>',
            '<boolean name="floating_pill_mode" value="false" />',
            txt,
        )
    else:
        txt = txt.replace("</map>", '    <boolean name="floating_pill_mode" value="false" />\n</map>')
    return txt


def restart_app(wait_hub: float = 5.5) -> None:
    adb("shell", "am", "force-stop", "com.agy.os")
    time.sleep(0.8)
    adb("shell", "am", "start", "-W", "-n", PKG_ACTIVITY)
    time.sleep(wait_hub)


def open_control_center() -> bool:
    root = dump_ui()
    # Try floating pill button first if visible
    pill = find_node_by_id(root, "pill_btn_controls")
    if pill is not None and parse_bounds(pill.attrib.get("bounds", "")):
        tap_bounds(pill.attrib["bounds"])
        time.sleep(1.0)
        return find_node_by_id(dump_ui(), "sheet_scroll_view") is not None

    # Otherwise tap the Control Center button injected into the Hub header (top bar y: 48..148)
    candidates = []
    for n in root.iter("node"):
        b = parse_bounds(n.attrib.get("bounds", ""))
        if not b:
            continue
        x1, y1, x2, y2 = b
        w, h = x2 - x1, y2 - y1
        if 48 <= y1 <= 100 and y2 <= 160 and 45 <= w <= 120 and 45 <= h <= 120:
            candidates.append((x2, n.attrib.get("text", ""), n.attrib["bounds"]))
    if candidates:
        # Control Center button sits at the rightmost slot in the Hub header
        candidates.sort(key=lambda item: item[0], reverse=True)
        tap_bounds(candidates[0][2])
        time.sleep(1.1)
        if find_node_by_id(dump_ui(), "sheet_scroll_view") is not None:
            return True

    # Fallback: known top-right coordinate on 720x1600
    adb("shell", "input", "tap", "644", "95")
    time.sleep(1.1)
    return find_node_by_id(dump_ui(), "sheet_scroll_view") is not None


def dismiss_dialog() -> None:
    adb("shell", "input", "keyevent", "4")
    time.sleep(0.7)


def capture_language(lang: str, out_root: Path, fmt: str, quality: int) -> list[Path]:
    out_dir = out_root / lang
    saved: list[Path] = []
    ext = fmt
    print(f"=== Capturing [{lang}] ===", flush=True)

    set_app_locale(lang)
    restart_app(wait_hub=6.0)

    # 1) Hub Web UI
    p = out_dir / f"01-hub.{ext}"
    capture_clean(p, fmt, quality)
    saved.append(p)
    print(f"  saved {p.name} ({p.stat().st_size // 1024} KB)", flush=True)

    # 2) Control Center overview
    if not open_control_center():
        print(f"  [WARN] Could not open Control Center for {lang}", flush=True)
        return saved
    p = out_dir / f"02-control-center.{ext}"
    capture_clean(p, fmt, quality)
    saved.append(p)
    print(f"  saved {p.name} ({p.stat().st_size // 1024} KB)", flush=True)

    # 3) V2Ray / Proxy section expanded
    if tap_id("header_proxy", wait=0.9):
        adb("shell", "input", "swipe", "360", "1150", "360", "550", "260")
        time.sleep(0.6)
        p = out_dir / f"03-proxy.{ext}"
        capture_clean(p, fmt, quality)
        saved.append(p)
        print(f"  saved {p.name} ({p.stat().st_size // 1024} KB)", flush=True)
        # Collapse back
        dismiss_dialog()
        open_control_center()

    # 4) Remote / Custom Hub dialog
    if tap_id("header_hub_tools", wait=0.7) and tap_id("sheet_btn_remote_hub", wait=0.9):
        p = out_dir / f"04-remote-hub.{ext}"
        capture_clean(p, fmt, quality)
        saved.append(p)
        print(f"  saved {p.name} ({p.stat().st_size // 1024} KB)", flush=True)
        dismiss_dialog()

    # 5) Backup & Updates section expanded
    dismiss_dialog()
    if open_control_center():
        adb("shell", "input", "swipe", "360", "1180", "360", "380", "300")
        time.sleep(0.5)
        if tap_id("header_backup", wait=0.8):
            adb("shell", "input", "swipe", "360", "1180", "360", "520", "260")
            time.sleep(0.5)
            p = out_dir / f"05-backup-updates.{ext}"
            capture_clean(p, fmt, quality)
            saved.append(p)
            print(f"  saved {p.name} ({p.stat().st_size // 1024} KB)", flush=True)

    # 6) Bug Report preview dialog (inside Hub, Logs & Updates — with LTR JSON!)
    dismiss_dialog()
    if open_control_center() and tap_id("header_hub_tools", wait=0.8):
        if tap_id("sheet_btn_report_bug", wait=1.4):
            p = out_dir / f"06-bug-report.{ext}"
            capture_clean(p, fmt, quality)
            saved.append(p)
            print(f"  saved {p.name} ({p.stat().st_size // 1024} KB)", flush=True)
            dismiss_dialog()

    # 7) Built-in multi-tab Terminal (top Quick Actions bar in Control Center)
    dismiss_dialog()
    if open_control_center():
        if tap_id("sheet_btn_terminal", wait=1.2):
            p = out_dir / f"07-terminal.{ext}"
            capture_clean(p, fmt, quality)
            saved.append(p)
            print(f"  saved {p.name} ({p.stat().st_size // 1024} KB)", flush=True)
            dismiss_dialog()

    return saved


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--langs", nargs="+", default=LANGS)
    ap.add_argument("--out", default=str(REPO_ROOT / "docs" / "wiki" / "assets"))
    ap.add_argument("--format", choices=["webp", "png"], default="webp")
    ap.add_argument("--quality", type=int, default=82)
    ap.add_argument("--restore-lang", default="en")
    args = ap.parse_args()

    out_root = Path(args.out)
    orig_prefs = run(["docker", "exec", "redroid-lab", "cat", PREFS_PATH])
    all_saved: list[Path] = []
    try:
        for lang in args.langs:
            all_saved.extend(capture_language(lang, out_root, args.format, args.quality))
    finally:
        # Restore original app_locale cleanly
        if args.restore_lang:
            set_app_locale(args.restore_lang)
        # Re-save exact original prefs if possible
        m = re.search(r'<string name="app_locale">(.*?)</string>', orig_prefs)
        if m and not args.restore_lang:
            set_app_locale(m.group(1))
        print(f"Done: {len(all_saved)} screenshots saved under {out_root}", flush=True)
        total_kb = sum(p.stat().st_size for p in all_saved) // 1024
        print(f"Total size: {total_kb / 1024:.2f} MB", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
