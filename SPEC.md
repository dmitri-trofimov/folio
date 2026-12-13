# Folio — Product & Architecture Specification

> **Single source of truth** for Folio (`dev.vibecoder.folio`, baseline `1.0.0`) **current implemented** behavior, UX, format contracts, and invariants.
> Update this document in the same change whenever user-facing behavior, format parsing, pagination, localization, or architectural invariants change.
> **Strictly current state only:** never add a roadmap, backlog, or unimplemented feature plans here — all planned work lives exclusively in TickTick (**Folio** project).
> **Behavior over implementation:** describe contracts, UX rules, invariants, and Android platform APIs — avoid internal class, method, field, or thread names.

---

## 1. Product Concept & Principles

**Folio** is a fast, 100% offline Android e-book reader dedicated to **EPUB 2 & 3 (`.epub`, `.epub.zip`)** and **FictionBook 2 (`.fb2`, `.fb2.zip`, `.fbz`)**. It combines editorial LitRes-inspired visual ergonomics and book-grade typesetting with Material 3 Expressive settings controls.

Core principles:
- **Strictly offline by construction:** explicitly strips `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, and `AD_ID` from the merged manifest — zero network, store, account, cloud, ad, or telemetry code.
- **Bilingual English & Russian UI:** full English (default) and Russian localization with an in-app language switcher (`System` / `English` / `Русский`) backed by `AppCompatDelegate.setApplicationLocales` and Android 13+ per-app locale support.
- **Wild-archive resilience & book-grade typesetting:** handles legacy encodings, malformed XML/HTML entities, unclosed HTML void tags, nested containers, and OCF EPUB packages while delivering two-pass justified typography, toggleable embedded EPUB publisher typography, bilingual RU/EN hyphenation, exact image pagination, and instant cold-start resume.

---

## 2. Design System, Themes & Typography

### 2.1. Brand Identity & Application Chrome
- **Adaptive launcher icon:** deep ink navy background (`#13192E` with `#1D2646` highlight), stylized open cream book (`#F9F2E2`) with a folded `#FF5500` orange bookmark ribbon, plus a monochrome layer for Android 13+ themed icons.
- **App theme modes:** `System`, `Light`, `Dark`, and `E-Ink` (disables animations and gradients, replacing surfaces with crisp `1dp` `#0B0B0B` borders on `#FFFFFF` and high-contrast grayscale steps).
- **Canonical chrome tokens (Light / Dark):**
  - Brand accent: `#FF5500` (pressed `#CD2D00` / `#FF884C`; soft container `#FFEDE3` / `#350000`) — active bottom tab, switches, active TOC/list underline, saved-for-later heart.
  - Primary indigo CTA: `#262FAB` / `#3D3DC7`; secondary pill fill: `#EAEAF9` / `#2F3655`.
  - Surfaces & text: root `#FFFFFF` / `#010B28`, card/bar surface `#FFFFFF` / `#13192E`, hero gradient `#ECECFF → #F4F5F7` / `#181E40 → #0C1324`, primary text `#13192E` / `#E2E4EA`, secondary `#5A617C` / `#9DA2B5`, outline `#E2E4EA` / `#2F3655`, danger `#F10030` / `#FF6666`.
  - Expressive settings surfaces: grouped card canvas `#F3F4F9` / `#070E24` with `#FFFFFF` / `#131C38` containers.

### 2.2. Reader Palettes & Typefaces
- **Reader theme presets:**
  - **Light:** `#FFFFFF` page, `#000000` body, `#9D9C9F` header/footer, `#FFFFFF` chrome, `#F4F4FC` active TOC row.
  - **Sepia (default):** `#F9F2E2` page, `#000000` body, `#767579` header/footer, `#F1ECD8` chrome, `#E4DEC2` active TOC row.
  - **Grey:** `#4A4A4C` page, `#ECECEC` body, `#B1B0B3` header/footer, `#3B393F` chrome, `#595959` active TOC row.
  - **Dark (OLED):** `#000000` page, `#C4C4C6` body, `#767579` header/footer, `#1A1A1A` chrome, `#242325` active TOC row.
  - **System:** follows OS light/night state.
  - **Custom (10×10 swatches):** 10 background colors (`#FFFFFF`, `#E6ECED`, `#AFB7BC`, `#487B62`, `#232323`, `#F0EAD9`, `#D2DEFC`, `#69797B`, `#182D3F`, `#000000`) paired with 10 text colors (`#FFFFFF`, `#E6D1C3`, `#C7D6A3`, `#51616D`, `#442F54`, `#F2E79A`, `#BFBFBF`, `#5E4038`, `#0B3D5A`, `#000000`).
- **Quote highlight swatches (5 colors):** Yellow `#EECC04`, Peach `#FF9900`, Green `#04BE5A`, Blue `#0085FF`, Purple `#8F00FF` (rendered with translucent alpha adapted to light/dark surfaces).
- **Editorial callout & formula accents:** muted steel-blue `#24577A` (`6.5%` card fill) on light neutral pages, warm terracotta `#8C3F23` (`7%` card fill) on sepia/warm pages, and soft sky-steel `#6CB0E0` (`8.5%` card fill) on dark/grey pages (high-contrast `#0B0B0B` in E-Ink).
- **Fonts:** UI chrome uses **Golos Text**. Reader bundles 11 book families (**PT Serif** default, **PT Sans**, **Fira Sans**, **FiraGO**, **Source Sans 3**, **Noto Sans**, **Open Sans**, **Atkinson Hyperlegible Next**, **Roboto**, **Merriweather**, **EB Garamond**), **JetBrains Mono NL** for code listings and inline code spans, **System Sans**, **System Serif**, plus user-imported `.ttf`/`.otf` files stored in app storage.

---

## 3. Global Shell & Library Experience

### 3.1. Navigation Shell & Persistent Mini-Reader
- **4-tab bottom navigation (`64dp` + system navigation inset):**
  1. **My Books** — default home dashboard.
  2. **Search** — instant offline search across books (SQLite FTS over title, authors, series, annotation, genres), saved quotes, and genre chips.
  3. **Reader** — opens the active or most recently read non-archived book immediately, or triggers the file picker if the library is empty.
  4. **Profile** — library counters, reading goals, all-quotes hub & Markdown export, watched folders management, custom font import, app theme, and app language.
- **Persistent mini-reader strip:** shown above bottom navigation whenever an active book exists, displaying a `2dp` top progress bar, `36×50dp` cover thumbnail, title + author (opens Book Card), and a `Read` pill button (resumes at the exact saved locator).
- **Cold-start Reader fast path:** when the app was closed inside the Reader (without an external deep link), launching bypasses library queries and renders the saved page immediately on Frame 1 with matching window background color.

### 3.2. My Books, Shelves, Lists & Book Card
- **My Books dashboard:** `28sp` header with quick search and `+` import actions; annual/daily Reading Goal pill card; *Reading Now* gradient carousel (`104×156dp` covers, `•••` menu, `3dp` progress bar + `%`); *Saved for Later* card; *My Shelves* smart rows (*All Books*, *Series*, *Authors*, *Finished*, *Archive*) plus user-created shelves (create, rename, delete); and primary *Add Books* CTA.
- **Section & shelf lists:** list / 3-column grid toggle; 6 sort modes (recently read, recently added, title A–Z, author last name A–Z, series order, publish year); and combinable filters (format `All`/`FB2`/`EPUB`, reading progress, language, localized genre) with an active `#FF5500` badge dot. Books without embedded covers render deterministic typographic covers across 5 pastel/muted swatches (`#4D82AF`, `#63BE65`, `#ED8D92`, `#79466A`, `#F8DD7D`).
- **Book Card:** full-bleed blurred cover backdrop extending under a transparent status bar with floating `←`, `•••`, and `♡` controls; centered cover, clickable author, and title; overlapping `24dp` rounded sheet with a straddling `FB2`/`EPUB` format pill; primary *Start / Continue Reading* button; 3-column metrics (`% Read`, tappable `Bookmarks`, tappable `Quotes`); dot-separated metadata (`~pages • year • lang • size`); clickable series link; expandable annotation; bibliographic table (translators, publisher, city, ISBN, genre chips, file info); and saved quotes preview.
- **Book options sheet (`•••`):** open Book Card, mark finished / reset progress, toggle saved-for-later, assign shelves, jump to TOC, archive / unarchive, share file via `FileProvider`, or delete from device (with confirmation).

---

## 4. Reader Canvas, Typesetting, Gestures & Settings

### 4.1. Book-Grade Typesetting & Page Canvas
- **Page chrome:** optional themed status bar, `24dp` running header (single-line book title on left, pages remaining in current chapter on right), and optional `2dp` bottom book-progress line. Supports single-column, landscape/tablet two-column (`32dp` gutter), and continuous vertical scroll modes.
- **Two-pass layout & justification:** measures paragraphs with symmetric dash spacing, greedy bilingual RU/EN TeX-pattern hyphenation, adaptive cross-page hyphenation, justified last-line continuations across page splits, heading keep-with-next protection, and hanging-indent ordered/unordered lists.
- **Editorial block elements:**
  - **Epigraphs:** classic book-style right-biased indented italic block with right-aligned author attribution.
  - **Blockquotes & citations:** minimalist `1.5dp` muted left accent line flush with the left margin, `13dp` text inset, flush right edge, no background fill, and full italic styling (bold spans inside render bold-italic).
  - **Principle callouts:** recognized from `<aside class="callout">` / `<div class="callout">` in EPUB 3 and `<cite id="callout_*">` in FB2; rendered as an O'Reilly-style card with a `3dp` left theme-accent bar, tinted background with `5dp` right-side corner radii (squared with zero bottom inner padding where torn across a page break), an optional bold uppercase sans-serif kicker (`0.75×` base size, minimum `11sp`, `0.07em` tracking, never orphaned without the first body line), and `0.94×` zero-indent body paragraphs with full inline styling and footnotes.
  - **Display formulas & key theses:** recognized from `<div class="formula">` in EPUB 3 and `<cite id="formula_*">` in FB2; rendered on a transparent page canvas with an `8dp` left margin, `2.5dp` theme-accent bar, `12dp` text inset, `1.04×` main book typeface, zero first-line indent, strict start alignment (never justified), and unbroken single-page placement whenever the block occupies less than `35%` of the column height.
  - **Code listings:** recognized from `<pre>` blocks in EPUB and contiguous full-paragraph `<code>` runs in FB2 (while isolated non-breaking-space spacer paragraphs collapse to vertical air); rendered in bundled **JetBrains Mono NL** (up to `0.72×` base size, auto-fitted to `48` monospace columns down to a `0.50×` readability floor, compact `≤ 1.24×` line spacing, ligatures disabled, preserved leading indentation) inside an editorial card (`2.5dp` left bar, tinted theme fill, `0dp` left corners and `5dp` right-side corners squared across page splits, `1dp` `#0B0B0B` border in E-Ink) with offline 4-tone syntax highlighting (semibold keywords, strings, types/numbers, italic comments; plain-text/prompt blocks left uncolored).
  - **Poems, tables, spans & illustrations:** centered/indented verse stanzas without justification stretch, bordered tables with header cells, inline monospace code spans, bold/italic/underline/strikethrough/sub/sup spans, inline footnote references, internal cross-chapter links (jumping to the target anchor while arming the *Return to page X* pill), clickable external `http`/`https`/`mailto` links (with external handler dispatch), intrinsic-aspect-ratio inline diagrams with captions (capped so surrounding prose shares the page), and full-page centered cover or plate illustrations (up to ~94% of column height) whenever an image matches the book cover or is isolated by page breaks on both sides.
- **Publisher typography (EPUB, enabled by default):** honors embedded EPUB `@font-face` fonts (including standard IDPF SHA-1 and Adobe UUID font de-obfuscation plus WOFF 1.0 to SFNT decompression), CSS block alignments (`left`, `center`, `right`, `justify`), custom first-line paragraph indents, vertical scene-break margins, relative block font scales (`0.70×..1.80×` around the user's base font size), and stylesheet line heights while keeping all foreground/background colors bound to Folio's active reader palette. Disabling the toggle switches immediately to uniform Folio typography while retaining semantic CSS bold/italic/code emphasis and the exact reading locator.

### 4.2. Gestures, Overlays, Lists & Selection
- **Tap & gesture matrix:** full-height horizontal center strip (`30%..70%` of width, plus the top running header) toggles top/bottom overlay bars; full-height left (`< 30%`) and right (`> 70%`) strips turn pages (invertible for left-handed reading; configurable to tap+swipe, tap-only, or swipe-only; slide, curl, or instant transitions); left-edge vertical drag (`48dp` strip) adjusts window brightness (`0.01..1.0`) with a floating indicator; optional hardware volume-key paging (`VOLUME_DOWN` next, `VOLUME_UP` previous).
- **Inline previews:** tapping a footnote marker opens a themed bottom sheet with rendered footnote blocks (supporting nested links and live hot-reload); tapping an illustration opens a themed full-screen pinch/double-tap zoom viewer (up to `5×`).
- **Top & bottom overlays:** top bar provides `←` Back, in-book full-text Search (with snippet context highlights), Settings, 3-tab Lists, and one-tap Bookmark toggle (filled `#FF5500` when the current page is bookmarked). Bottom sheet shows book title + `page of total`, chapter title + pages left in chapter, and a page scrubber with a floating *Return to page X* pill after scrubbing. Leaving the app (`ON_STOP`) dismisses open top/bottom overlay bars and quick settings without an exit-animation flash, and returning (`ON_RESUME` or regaining window focus) re-applies immersive system-bar hiding so the Reader reopens directly in full screen.
- **3-tab Lists sheet (`TOC | BOOKMARKS | QUOTES`):** multi-level indented TOC with active chapter highlight and page numbers; bookmarks list with rename/delete; chapter-grouped quotes with 5-color vertical bars, user notes, edit/recolor/copy/share/delete actions, and Markdown `.md` / plain-text `.txt` export.
- **Text selection:** long-press word/range selection with draggable teardrop handles and a floating popup offering 5 highlight color dots, Note editor, Copy, Share, and Dictionary/Translate (`Intent.ACTION_PROCESS_TEXT` for offline dictionary apps).

### 4.3. Two-Tier Reader Settings
- **Compact quick sheet:** brightness slider + system-brightness switch, 3 quick theme cards (`White`, `Sepia`, `Black`), font size stepper (`12..36sp`, default `20sp`), font selector, contextual *Publisher typography (EPUB)* switch when reading an EPUB, vertical scroll toggle, and *All settings* link.
- **Full Material 3 Expressive settings screen:** grouped expressive cards for all 6 theme modes + 10×10 custom color grid, brightness & *Keep screen on* toggle, typeface picker (rendered in each font's own face + custom font import), font size (`12..36sp`), line spacing (`1.0×..2.0×` in `0.1×` steps, default `1.3×`), side margins (`12`/`20`/`32`/`44dp`), justified alignment, hyphenation, two-column mode, *Publisher typography (EPUB)* toggle, screen orientation (`Auto`/`Portrait`/`Landscape`), vertical scroll, page-turn gesture & animation modes, inverted tap zones, volume-key paging, brightness gesture, page chrome toggles (status bar, book title, progress bar), and *Reset all settings* confirmation.

---

## 5. Ingestion, Parsing, Reflow Addressing & Automation

### 5.1. Offline Entry Points & Format Resilience
- **Entry points:** SAF multi-file picker (`OpenMultipleDocuments`), persistent SAF Watched Folders (`OpenDocumentTree`) with recursive scanning, and `ACTION_VIEW` (`content://` and `file://`) intent filters for `.epub`, `.epub.zip`, `.fb2`, `.fb2.zip`, `.fbz` extensions and EPUB (`application/epub+zip`) + FictionBook 2 MIME types. Imports deduplicate by SHA-256 hash.
- **Container & charset detection:** inspects `PK\x03\x04` magic bytes — ZIPs containing `META-INF/container.xml`, `application/epub+zip` `mimetype`, or `.opf` package manifests route to the streaming EPUB 2/3 pipeline (extracting Dublin Core, Calibre, and EPUB 3 collection metadata, normalizing author names and ISO 639-1 language tags, resolving covers across `cover-image` manifest properties, `<meta name="cover">`, and `<guide>`, building TOC from EPUB 3 Navigation Documents or EPUB 2 NCX `<navMap>`, isolating EPUB 3 `<aside>` notes and EPUB 2 backlinked endnotes into bottom-sheet footnotes, starting each linear `<spine>` document on a fresh page, and rejecting DRM-encrypted content cleanly); other ZIPs locate the first nested `.fb2` or `.epub` entry (supporting multi-dot names and skipping non-book files). Raw FB2 and legacy HTML streams inspect BOM, XML declarations, and `<meta charset>` headers while validating UTF-8 byte sequences and falling back to Cyrillic bigram detection (`windows-1251`, `KOI8-R`, `IBM866`) plus HTML named-entity, void-tag, and bare-`&` repair.
- **Streaming asset extraction & graceful errors:** FB2 `<binary>` Base64 blocks, inline `data:image` URIs, and EPUB binary images and fonts stream-decode directly to per-book asset files on disk (never retained in heap) and covers are cached as WebP thumbnails. DRM-locked, truncated, or malformed archives return typed parse errors cleanly without crashing.

### 5.2. Reflow Addressing, Caching & Live Hot-Reload
- **Canonical locator:** every reading position, bookmark, and quote range is persisted as `(bodyIndex, blockIndex, charOffset)` plus a `0.0..1.0` progression ratio. Page numbers are ephemeral viewport calculations, so changing font, size, margins, columns, or orientation never shifts saved positions or highlights.
- **Two-tier binary cache:** persists a compact binary startup snapshot (`noBackupFilesDir`) for synchronous `1–3 ms` Frame-1 cold-start rendering alongside a 2-entry RAM / 8-file disk LRU pagination cache keyed by `(bookId, viewport, typographyHash)`, plus per-book binary DOM caches.
- **In-place live reload:** while a book is open in the foreground (`RESUMED`), Folio polls source file metadata (`lastModified` + `size`) every `2 s` (0% background load) and on watched-folder rescans. When bytes change, images and binary caches refresh atomically and the database updates via SQL `UPDATE` (bumping `content_revision`) so foreign-key reading positions, bookmarks, quotes, sessions, and shelf links are never lost.
- **Local automation & deep links:** supports `folio://` navigation/action URIs (`tab/my_books|search|reader|profile`, `section`, `book/<id>`, `reader?id=<id>&tab=toc|bookmarks|quotes`, `seed?dir=<path>`, `clear-cache`, `reload`) and debug ADB broadcast actions (`dev.vibecoder.folio.ACTION_CLEAR_CACHE`, `dev.vibecoder.folio.ACTION_RELOAD`) returning structured JSON results.

---

## 6. Technical Invariants (Do Not Regress)

1. **Zero network & tracking boundary:** keep `tools:node="remove"` strips for `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, and `AD_ID` in `app/src/main/AndroidManifest.xml`; the merged APK must declare zero network, billing, or ad permissions.
2. **100% English & Russian localization parity:** every user-facing string must live in `values/strings.xml` and `values-ru/strings.xml` with identical format specifiers and full Russian plural quantities (`one`, `few`, `many`, `other`).
3. **LitRes design token fidelity:** always route UI and reader colors through Folio theme and reader palettes — never fall back to default Material 3 purple (`#6750A4`).
4. **Lossless reflow & streaming memory safety:** concatenating paginated text slices across all pages must equal 100% of body block text with zero dropped or duplicated characters, `(bodyIndex, blockIndex, charOffset)` locators must survive any typography/viewport change, and Base64 `<binary>` payloads must never be held in memory.
5. **In-place reload state preservation:** updating a modified source book must use non-destructive SQL `UPDATE` rather than `REPLACE` so cascading foreign keys never wipe reading progress, bookmarks, quotes, or shelves.
6. **Verification gate:** all code, resource, and specification changes must pass `./gradlew verify`.
