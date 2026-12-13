#!/usr/bin/env python3
"""
Folio Guardrails Auditor:
1. Offline-only enforcement (source AndroidManifest.xml, Gradle dependencies, and merged APK via aapt2).
2. English (values/strings.xml) <-> Russian (values-ru/strings.xml) key, format-specifier, and plural parity.
3. Hardcoded Compose Text("...") literal detection & Material default purple check.
"""

import argparse
import glob
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

FORBIDDEN_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.ACCESS_WIFI_STATE",
    "com.android.vending.BILLING",
    "com.google.android.gms.permission.AD_ID",
    "android.permission.ACCESS_ADSERVICES_AD_ID",
    "android.permission.ACCESS_ADSERVICES_ATTRIBUTION",
    "com.google.android.c2dm.permission.RECEIVE",
}

FORBIDDEN_DEPS_RE = re.compile(
    r"\b(okhttp3?|retrofit2?|ktor-client|firebase-|play-services-ads|appmetrica|appsflyer|mindbox)\b",
    re.IGNORECASE,
)

FORMAT_SPEC_RE = re.compile(r"%(?:\d+\$)?[-+# 0,(]*(?:\d+)?(?:\.\d+)?[a-zA-Z]")
M3_DEFAULT_PURPLE_RE = re.compile(r"0xFF(?:6750A4|625B71|7D5260|D0BCFF|CCC2DC)", re.IGNORECASE)
HARDCODED_TEXT_RE = re.compile(r'\bText\s*\(\s*(?:text\s*=\s*)?"([^"${\n]{2,})"')


def find_aapt2() -> str | None:
    sdk_bt = Path(os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\build-tools"))
    if sdk_bt.exists():
        candidates = sorted(sdk_bt.glob("*/aapt2.exe"), reverse=True)
        if candidates:
            return str(candidates[0])
    return None


def audit_manifests_and_deps(root: Path, apk_path: Path | None, errors: list[str], warnings: list[str]):
    ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
    TOOLS_NS = "{http://schemas.android.com/tools}"

    manifests = [p for p in root.rglob("AndroidManifest.xml") if "build" not in p.parts and ".agent" not in p.parts]
    for mf in manifests:
        try:
            tree = ET.parse(mf)
            for elem in tree.iter("uses-permission"):
                perm = elem.attrib.get(f"{ANDROID_NS}name", "")
                node_op = elem.attrib.get(f"{TOOLS_NS}node", "")
                if perm in FORBIDDEN_PERMISSIONS and node_op != "remove":
                    errors.append(f"[OFFLINE VIOLATION] Forbidden permission '{perm}' in {mf.relative_to(root)}")
        except ET.ParseError as e:
            errors.append(f"[XML ERROR] Failed to parse {mf}: {e}")

    gradle_files = list(root.rglob("*.gradle.kts")) + list(root.rglob("libs.versions.toml"))
    for gf in gradle_files:
        if "build" in gf.parts or ".agent" in gf.parts:
            continue
        text = gf.read_text(encoding="utf-8", errors="replace")
        for line_no, line in enumerate(text.splitlines(), 1):
            stripped = line.strip()
            if stripped.startswith("//") or stripped.startswith("#"):
                continue
            m = FORBIDDEN_DEPS_RE.search(stripped)
            if m:
                errors.append(f"[OFFLINE VIOLATION] Forbidden network/tracker dependency '{m.group(1)}' in {gf.relative_to(root)}:{line_no}")

    # Auto-discover debug APK if --apk wasn't passed
    target_apk = apk_path
    if target_apk is None:
        apks = sorted(root.glob("**/build/outputs/apk/**/*.apk"), key=lambda p: p.stat().st_mtime, reverse=True)
        if apks:
            target_apk = apks[0]

    if target_apk and target_apk.exists():
        aapt2 = find_aapt2()
        if not aapt2:
            warnings.append("[APK AUDIT] aapt2.exe not found; skipped merged APK permission inspection.")
        else:
            res = subprocess.run([aapt2, "dump", "permissions", str(target_apk)], capture_output=True, text=True)
            for line in res.stdout.splitlines():
                for perm in FORBIDDEN_PERMISSIONS:
                    if perm in line:
                        errors.append(f"[APK OFFLINE VIOLATION] Merged APK {target_apk.name} declares forbidden permission: {perm}")
            print(f"[INFO] Inspected merged APK permissions: {target_apk}")


def parse_strings_xml(xml_files: list[Path]) -> tuple[dict[str, str], dict[str, set[str]]]:
    strings: dict[str, str] = {}
    plurals: dict[str, set[str]] = {}
    for xf in xml_files:
        tree = ET.parse(xf)
        root_el = tree.getroot()
        for child in root_el:
            if child.attrib.get("translatable") == "false":
                continue
            name = child.attrib.get("name", "")
            if not name:
                continue
            if child.tag == "string":
                strings[name] = "".join(child.itertext())
            elif child.tag == "plurals":
                quants = {item.attrib.get("quantity", "") for item in child.findall("item")}
                plurals[name] = quants
    return strings, plurals


def normalize_specs(text: str) -> list[str]:
    specs = FORMAT_SPEC_RE.findall(text)
    # Convert unnumbered %s/%d to positional order for comparison
    normalized = []
    idx = 1
    for s in specs:
        if "$" in s:
            normalized.append(s)
        else:
            normalized.append(f"%{idx}${s[-1]}")
            idx += 1
    return sorted(normalized)


def audit_i18n(root: Path, errors: list[str], warnings: list[str]):
    en_files = [p for p in root.glob("**/src/main/res/values/strings*.xml") if "build" not in p.parts]
    ru_files = [p for p in root.glob("**/src/main/res/values-ru/strings*.xml") if "build" not in p.parts]

    if not en_files and not ru_files:
        print("[INFO] No src/main/res/values/strings.xml files present yet (pre-scaffold state).")
        return

    if en_files and not ru_files:
        errors.append("[I18N] English strings.xml exists, but values-ru/strings.xml is completely missing!")
        return

    en_str, en_plur = parse_strings_xml(en_files)
    ru_str, ru_plur = parse_strings_xml(ru_files)

    missing_in_ru = sorted(set(en_str.keys()) - set(ru_str.keys()))
    extra_in_ru = sorted(set(ru_str.keys()) - set(en_str.keys()))
    for k in missing_in_ru:
        errors.append(f"[I18N MISSING RU] <string name=\"{k}\"> missing in values-ru/strings.xml")
    for k in extra_in_ru:
        warnings.append(f"[I18N ORPHAN RU] <string name=\"{k}\"> present in values-ru but missing in default values/")

    for k in sorted(set(en_str.keys()) & set(ru_str.keys())):
        en_specs = normalize_specs(en_str[k])
        ru_specs = normalize_specs(ru_str[k])
        if en_specs != ru_specs:
            errors.append(f"[I18N FORMAT MISMATCH] '{k}': EN specs={en_specs} vs RU specs={ru_specs}")

    missing_plur_ru = sorted(set(en_plur.keys()) - set(ru_plur.keys()))
    for k in missing_plur_ru:
        errors.append(f"[I18N MISSING RU PLURAL] <plurals name=\"{k}\"> missing in values-ru/strings.xml")

    required_ru_quants = {"one", "few", "many", "other"}
    for k, quants in ru_plur.items():
        missing_q = required_ru_quants - quants
        if missing_q:
            errors.append(f"[I18N RU PLURAL QUANTITIES] <plurals name=\"{k}\"> in values-ru is missing quantities: {sorted(missing_q)}")

    print(f"[INFO] Audited {len(en_str)} EN strings / {len(ru_str)} RU strings and {len(en_plur)} plurals.")


def audit_compose_sources(root: Path, errors: list[str], warnings: list[str]):
    kt_files = [
        p for p in root.glob("**/src/main/java/**/*.kt")
        if "build" not in p.parts
    ] + [
        p for p in root.glob("**/src/main/kotlin/**/*.kt")
        if "build" not in p.parts
    ]

    for kf in kt_files:
        text = kf.read_text(encoding="utf-8", errors="replace")
        if M3_DEFAULT_PURPLE_RE.search(text):
            errors.append(f"[TOKEN VIOLATION] Default Material 3 purple hex found in {kf.relative_to(root)} (use Folio LitRes tokens!)")

        # Skip @Preview blocks roughly by cutting at @Preview if at bottom of file, or line-level check
        in_preview = False
        for line_no, line in enumerate(text.splitlines(), 1):
            if "@Preview" in line:
                in_preview = True
            if not in_preview:
                m = HARDCODED_TEXT_RE.search(line)
                if m:
                    literal = m.group(1)
                    # Ignore pure punctuation / format placeholders like "•", "—", "FB2"
                    if any(ch.isalpha() for ch in literal) and literal not in ("FB2", "EPUB", "Folio", "Aa"):
                        warnings.append(
                            f"[I18N HARDCODED TEXT] {kf.relative_to(root)}:{line_no} -> Text(\"{literal}\") (prefer stringResource)"
                        )


def main() -> int:
    ap = argparse.ArgumentParser(description="Audit Folio offline guarantees, EN/RU localization parity, and design tokens.")
    ap.add_argument("--root", default=".", help="Workspace root directory")
    ap.add_argument("--apk", default=None, help="Optional path to built APK for aapt2 merged-permission check")
    ap.add_argument("--strict-warnings", action="store_true", help="Treat warnings as non-zero exit errors")
    args = ap.parse_args()

    root = Path(args.root).resolve()
    apk_path = Path(args.apk).resolve() if args.apk else None

    errors: list[str] = []
    warnings: list[str] = []

    audit_manifests_and_deps(root, apk_path, errors, warnings)
    audit_i18n(root, errors, warnings)
    audit_compose_sources(root, errors, warnings)

    for w in warnings:
        print(f"  WARN:  {w}")
    for e in errors:
        print(f"  ERROR: {e}")

    if errors or (args.strict_warnings and warnings):
        print(f"\n[FAIL] Folio audit failed with {len(errors)} error(s) and {len(warnings)} warning(s).")
        return 1

    print(f"\n[PASS] Folio offline, i18n, and design-token audit succeeded ({len(warnings)} warning(s)).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
