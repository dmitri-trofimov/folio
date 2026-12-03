#!/usr/bin/env python3
"""
ADB UI Visual & Layout Bounds Verifier for Folio.
Handles Wireless ADB startup retry, optional per-app locale switching (en/ru),
optional deep-link/activity launch, screenshot capture, and uiautomator bounds auditing.
"""

import argparse
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path


BOUNDS_RE = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def find_adb() -> str:
    sdk_adb = os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe")
    return sdk_adb if os.path.exists(sdk_adb) else "adb"


def resolve_device(adb: str, preferred_serial: str | None, preferred_model: str = "SM_S916B") -> str:
    res = subprocess.run([adb, "devices", "-l"], capture_output=True, text=True)
    combined = res.stdout + res.stderr
    if "daemon not running" in combined or "\ndevice " not in combined:
        time.sleep(2)
        res = subprocess.run([adb, "devices", "-l"], capture_output=True, text=True)

    devices: list[tuple[str, str]] = []
    for line in res.stdout.splitlines()[1:]:
        parts = line.strip().split()
        if len(parts) >= 2 and parts[1] == "device":
            devices.append((parts[0], line))

    if not devices:
        raise RuntimeError("No connected ADB devices found even after 2s wireless mDNS retry.")
    if preferred_serial:
        return preferred_serial
    for serial, full_line in devices:
        if f"model:{preferred_model}" in full_line:
            return serial
    return devices[0][0]


def parse_bounds(b_str: str) -> tuple[int, int, int, int] | None:
    m = BOUNDS_RE.match(b_str or "")
    if not m:
        return None
    return int(m.group(1)), int(m.group(2)), int(m.group(3)), int(m.group(4))


def audit_hierarchy(xml_path: Path, screen_w: int, screen_h: int, density_dpi: int) -> dict:
    tree = ET.parse(xml_path)
    min_touch_px = int(round(40 * (density_dpi / 160.0)))  # Warn below 40dp (Material target is 48dp)
    warnings: list[str] = []
    errors: list[str] = []
    visible_texts: list[str] = []

    for node in tree.iter("node"):
        bounds = parse_bounds(node.attrib.get("bounds", ""))
        if not bounds:
            continue
        x1, y1, x2, y2 = bounds
        w, h = x2 - x1, y2 - y1
        text = node.attrib.get("text", "").strip()
        desc = node.attrib.get("content-desc", "").strip()
        rid = node.attrib.get("resource-id", "")
        clickable = node.attrib.get("clickable") == "true"
        pkg = node.attrib.get("package", "")

        if "systemui" in pkg:
            continue

        if text:
            visible_texts.append(text)
            if w <= 0 or h <= 0:
                errors.append(f"Zero-area visible text node: {text!r} bounds={bounds}")
            if x1 < 0 or x2 > screen_w:
                errors.append(f"Horizontally clipped text node: {text!r} bounds={bounds} (screen_w={screen_w})")

        if clickable and w > 0 and h > 0 and (w < min_touch_px or h < min_touch_px):
            label = text or desc or rid or node.attrib.get("class", "node")
            warnings.append(
                f"Small clickable target ({w}x{h}px < {min_touch_px}px / 40dp): {label!r} at {bounds}"
            )

    return {
        "screenWidth": screen_w,
        "screenHeight": screen_h,
        "densityDpi": density_dpi,
        "visibleTextCount": len(visible_texts),
        "visibleTextSample": visible_texts[:30],
        "errorCount": len(errors),
        "errors": errors,
        "warningCount": len(warnings),
        "warnings": warnings[:25],
    }


def main() -> int:
    ap = argparse.ArgumentParser(description="Capture & audit Folio Android UI screen via ADB.")
    ap.add_argument("--package", default="dev.vibecoder.folio", help="Target Android application ID")
    ap.add_argument("--serial", default=None, help="ADB serial (defaults to SM_S916B if attached)")
    ap.add_argument("--locale", choices=["en", "ru", "system"], default=None, help="Set per-app locale before capture")
    ap.add_argument("--deeplink", default=None, help="Optional deep link URI to launch")
    ap.add_argument("--no-launch", action="store_true", help="Inspect current foreground screen without launching")
    ap.add_argument("--wait-sec", type=float, default=2.0, help="Seconds to wait after launch before capture")
    ap.add_argument("--label", default="screen", help="Output filename prefix")
    ap.add_argument("--out", required=True, help="Directory for PNG, XML, and JSON report")
    ap.add_argument("--restore-home", action="store_true", help="Send KEYCODE_HOME after capturing")
    args = ap.parse_args()

    adb = find_adb()
    serial = resolve_device(adb, args.serial)
    out_dir = Path(args.out).resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    def adb_cmd(*cmd_args: str, check: bool = True) -> subprocess.CompletedProcess:
        return subprocess.run([adb, "-s", serial, *cmd_args], capture_output=True, text=True, check=check)

    # Read display metrics
    size_out = adb_cmd("shell", "wm size", check=False).stdout
    dens_out = adb_cmd("shell", "wm density", check=False).stdout
    sm = re.search(r"(\d+)x(\d+)", size_out)
    screen_w, screen_h = (int(sm.group(1)), int(sm.group(2))) if sm else (1080, 2340)
    dm = re.findall(r"(\d+)", dens_out)
    density_dpi = int(dm[-1]) if dm else 420

    if args.locale:
        loc_val = "" if args.locale == "system" else args.locale
        adb_cmd("shell", f"cmd locale set-app-locales {args.package} --locales {loc_val}", check=False)
        time.sleep(0.6)

    if not args.no_launch:
        if args.deeplink:
            adb_cmd("shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", args.deeplink, args.package)
        else:
            adb_cmd("shell", "monkey", "-p", args.package, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(args.wait_sec)

    png_path = out_dir / f"{args.label}.png"
    xml_path = out_dir / f"{args.label}.xml"
    report_path = out_dir / f"{args.label}_report.json"

    with open(png_path, "wb") as f:
        subprocess.run([adb, "-s", serial, "exec-out", "screencap", "-p"], stdout=f, check=True)

    adb_cmd("shell", "uiautomator dump /sdcard/folio_uidump.xml")
    adb_cmd("pull", "/sdcard/folio_uidump.xml", str(xml_path))
    adb_cmd("shell", "rm -f /sdcard/folio_uidump.xml", check=False)

    if args.restore_home:
        adb_cmd("shell", "input keyevent KEYCODE_HOME", check=False)

    report = audit_hierarchy(xml_path, screen_w, screen_h, density_dpi)
    report["deviceSerial"] = serial
    report["screenshotPath"] = str(png_path)
    report["hierarchyPath"] = str(xml_path)
    report_path.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")

    print(f"[OK] Captured {png_path} on {serial} ({screen_w}x{screen_h} @ {density_dpi}dpi)")
    print(f"     Visible texts: {report['visibleTextCount']} | Errors: {report['errorCount']} | Warnings: {report['warningCount']}")
    for err in report["errors"]:
        print(f"  [ERROR] {err}")
    for warn in report["warnings"][:10]:
        print(f"  [WARN]  {warn}")

    return 1 if report["errorCount"] > 0 else 0


if __name__ == "__main__":
    sys.exit(main())
