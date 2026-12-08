# Folio

## Specification & Documentation

- **Workflow:** Follow the global `spec-driven-dev` skill — read [SPEC.md](SPEC.md) first, agree on a brief mini-spec before coding non-trivial features, and keep `SPEC.md` synced in the same change.
- **Documentation Language:** All primary repository documentation (`SPEC.md`, `AGENTS.md`, `README.md`, code comments, and commit messages) must be written in English.
- **Keep `SPEC.md` current-state & behavior-only:** Describe behavior, contracts, UX rules, invariants, and Android platform APIs — **never** add roadmaps/backlogs or internal class, method, field, or thread names (enforced by `checkSpecAndInvariants`).
- **TickTick Project:** Folio (ID: `6b1852f08f08acbb9b639e9b`)

## Verification (Machine + Agent)

- **Machine gate (always run after code/build changes):** Run `./gradlew ktlintFormat verify` (or `./gradlew verify`), which executes:
  - `checkSpecAndInvariants` (`SPEC.md` hygiene, forbidden manifest permissions & network/tracker dependencies, 100% EN/RU string & plural parity, hardcoded UI strings, and Material 3 default-purple token checks),
  - `ktlintCheck`, unit tests (`:core:domain:test` and `testDebugUnitTest`), `lintDebug` (`warningsAsErrors = true`) across all modules, `:app:assembleDebug`, and `checkMergedManifestInvariants`.
- **Workspace verification skills:** Use `fb2-fb3-corpus-harness` when modifying parsers or pagination, `folio-offline-and-i18n-audit` when inspecting built APK permissions via `aapt2`, and `android-ui-visual-verifier` for Compose previews and live EN/RU device bounds audits.
- **Agent verification (perform before finishing any feature — things static tools cannot check):**
  - Audit changed code against every affected section of [SPEC.md](SPEC.md) for behavioral drift, missing edge cases, and outdated assumptions.
  - Verify reflow & pagination safety: lossless character partitioning across page boundaries, exact `(bodyIndex, blockIndex, charOffset)` position stability across typography/viewport changes, and pixel-parity between pagination measurement and page rendering.
  - Verify IO, memory & reload safety: stream-decode FB2 Base64 assets directly to disk (zero heap retention), run file/DB/pagination work off the main thread, and preserve reading positions, bookmarks, quotes, and shelf memberships via in-place SQL updates during live book reloads.
  - Keep unit tests deterministic (no real sleeps or wall-clock races) and update [SPEC.md](SPEC.md) in the same change whenever behavior or invariants change.

## Constraints & Invariants

- **Targets & Stack:** `minSdk = 29`, `targetSdk = 35`, `compileSdk = 36`, AGP 9, multi-module Kotlin (`:app`, `:core:domain`, `:core:parser`, `:core:data`), Jetpack Compose + Material 3 Expressive with LitRes design tokens, Room + SQLite FTS, and Jetpack DataStore (no third-party DI or networking libraries).
- **Strictly Offline Boundary (do not regress):** Keep explicit `tools:node="remove"` strips for `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, and `AD_ID` in `app/src/main/AndroidManifest.xml`; never add network, analytics, billing, or ad SDKs.
- **Bilingual EN/RU Parity (do not regress):** Maintain 100% key, format-specifier, and Russian plural (`one`, `few`, `many`, `other`) parity between `values/strings.xml` and `values-ru/strings.xml`, and check Russian label expansion (~25% wider) against LitRes visual tokens (`#FF5500` brand accent, `#262FAB`/`#3D3DC7` primary indigo).
