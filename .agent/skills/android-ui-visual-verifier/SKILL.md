---
name: android-ui-visual-verifier
description: >-
  Verifies Folio's Jetpack Compose UI across English and Russian locales and Light/Sepia/Dark
  themes using headless Compose Previews and live ADB screenshot + uiautomator bounds audits on
  the connected Android device (SM_S916B or emulator). Use whenever building, styling, or
  validating screens, edge-to-edge insets, touch targets, or LitRes visual parity.
---

# Android UI & LitRes Visual Parity Verifier

Use this two-stage workflow to validate Folio UI changes rapidly before declaring any screen complete.

## Stage 1: Fast Headless `@Preview` Check (During Component Authoring)
1. Author `@Preview(showBackground = true, widthDp = 390, heightDp = 844)` functions for **both** Light and Dark/Sepia states and **both** `locale = "en"` and `locale = "ru"` on every new screen (`MyBooksScreen`, `BookCardScreen`, `ReaderScreen`, `QuickSettingsSheet`, `TocBookmarksQuotesSheet`).
2. Use the `compose-preview` skill (`android preview render`) when iterating on isolated Compose layouts before deploying to a physical device.

## Stage 2: Live Device Screenshot & Bounds Audit (`SM_S916B`)
Once a screen or flow builds into the debug APK, run [verify_ui_screen.py](./scripts/verify_ui_screen.py) to switch app locale (`en` / `ru`), launch the app or deep link, capture a PNG screenshot + `uiautomator` hierarchy, and automatically audit touch-target sizes, zero-size clipping, and status/navigation bar inset collisions:

```powershell
# Capture & audit in default English locale
python d:\Personal\FictionBookReader\.agent\skills\android-ui-visual-verifier\scripts\verify_ui_screen.py `
  --package dev.vibecoder.folio `
  --locale en `
  --label my_books_en `
  --out "$env:TEMP\folio_ui_audit"

# Switch per-app locale to Russian ( ~25% wider labels! ) and re-audit
python d:\Personal\FictionBookReader\.agent\skills\android-ui-visual-verifier\scripts\verify_ui_screen.py `
  --package dev.vibecoder.folio `
  --locale ru `
  --label my_books_ru `
  --out "$env:TEMP\folio_ui_audit"
```

### Mandatory Visual Inspection Step
After running `verify_ui_screen.py`:
1. Inspect the captured PNG file with `read_file` (never rely solely on exit code `0`).
2. Compare against [litres_visual_parity_checklist.md](./references/litres_visual_parity_checklist.md) to confirm colors, spacing, typography, edge-to-edge system bar blending, and unclipped Russian strings.
3. If testing on the user's physical phone (`SM_S916B`), pass `--restore-home` on the final run so the phone returns cleanly to the home screen when verification finishes.
