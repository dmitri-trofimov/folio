---
name: folio-offline-and-i18n-audit
description: >-
  Audits Folio for strict offline-only compliance (zero INTERNET/network/ad/billing permissions
  in source manifests, Gradle dependencies, and merged APKs via aapt2), 100% English-to-Russian
  string and plural format-specifier parity, hardcoded Compose Text literals, and canonical
  LitRes color/typography token usage. Use whenever adding dependencies, editing strings or UI,
  or before building and presenting an APK.
---

# Folio Offline, Localization & Token Guardrails Audit

> **Note:** Source manifest strips, forbidden dependencies, 100% EN/RU string & plural parity, hardcoded Compose strings, and Material 3 default-purple checks are enforced automatically by `./gradlew verify` (`checkSpecAndInvariants` + `checkMergedManifestInvariants`). Run `audit_folio.py --apk ...` in addition whenever inspecting a final packaged `.apk` binary via `aapt2 dump permissions` before calling `show_apk_installer`.

## 1. Run the Automated Audit Script

Execute [audit_folio.py](./scripts/audit_folio.py) against the workspace root (pass `--apk` once an APK has been built so `aapt2` inspects the **merged** manifest as well):

```powershell
python d:\Personal\FictionBookReader\.agent\skills\folio-offline-and-i18n-audit\scripts\audit_folio.py `
  --root d:\Personal\FictionBookReader
```

With merged APK verification:

```powershell
python d:\Personal\FictionBookReader\.agent\skills\folio-offline-and-i18n-audit\scripts\audit_folio.py `
  --root d:\Personal\FictionBookReader `
  --apk d:\Personal\FictionBookReader\app\build\outputs\apk\debug\app-debug.apk
```

## 2. What the Audit Enforces

1. **Zero Network / Tracking / Billing Footprint (`FAIL` on violation):**
   - Rejects `android.permission.INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `BILLING`, `AD_ID`, `ACCESS_ADSERVICES_*`, and `c2dm.permission.RECEIVE` in both source `AndroidManifest.xml` files and the final merged APK (`aapt2 dump permissions`).
   - If a transitive library ever injects a network permission, remove the library or strip the permission explicitly via `<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />`.
   - Rejects banned networking/analytics coordinates (`okhttp`, `retrofit`, `ktor-client`, `firebase`, `play-services-ads`, `appmetrica`, `appsflyer`) in `*.gradle.kts` and `libs.versions.toml`.
2. **English (Default) + Russian Localization Parity (`FAIL` on violation):**
   - Every translatable `<string>` and `<plurals>` key in `res/values/strings.xml` MUST exist in `res/values-ru/strings.xml` (and vice versa).
   - Positional format specifiers (`%1$s`, `%2$d`, etc.) must match identically between EN and RU to prevent runtime crashes.
   - Every `<plurals>` block in `values-ru/strings.xml` MUST define `one`, `few`, `many`, and `other`.
3. **Compose UI Hardcoded Strings & Token Hygiene (`WARN` / `FAIL`):**
   - Flags raw `Text("...")` string literals in production Compose screens (excluding `@Preview` functions and unit tests).
   - Consult [folio_tokens_reference.md](./references/folio_tokens_reference.md) for the canonical Folio color, reader palette, and typography tokens extracted from LitRes—never fall back to default Material 3 purple (`#6750A4`).
