---
name: fb2-fb3-corpus-harness
description: >-
  Generates and validates an edge-case corpus of FB2 (.fb2, .fb2.zip, .fbz), FB3 (.fb3), and EPUB (.epub)
  test books and enforces parser and reflow pagination invariants. Use whenever implementing,
  modifying, debugging, or testing FB2/FB3/EPUB file detection, charset decoding, XML/HTML/OPC/OCF parsing,
  cover/image/font extraction, footnotes, TOC generation, search indexing, or StaticLayout pagination.
---

# FB2 & FB3 Corpus & Pagination Harness

Use this skill to test Folio's file ingestion, FB2/FB3 parsers, and reflow pagination engine against realistic format edge cases instead of relying on a single clean UTF-8 sample.

## 1. Generate the Test Corpus

Run [generate_corpus.py](./scripts/generate_corpus.py) to materialize 11 deterministic `.fb2`, `.fb2.zip`, `.fbz`, `.fb3`, and `.epub` fixtures alongside a `manifest.json` ground-truth file:

```powershell
python d:\Personal\FictionBookReader\.agent\skills\fb2-fb3-corpus-harness\scripts\generate_corpus.py --out d:\Personal\FictionBookReader\core\parser\src\test\resources\corpus
```

### Generated Fixtures Overview
| File | Format / Container | Edge Cases Covered |
| :--- | :--- | :--- |
| `01_clean_utf8_rich.fb2` | Raw UTF-8 `.fb2` | Multi-author, translator, series (`#1`), 3-level nested TOC, epigraph, poem/stanzas, table, inline styles, Base64 PNG cover + inline image, 2 linked footnotes |
| `02_win1251_cyrillic.fb2` | Raw `windows-1251` `.fb2` | Explicit `windows-1251` Cyrillic encoding, long Russian hyphenation words, `«ёлочки»` quotes, em-dashes, Cyrillic footnotes |
| `03_misdeclared_entities.fb2` | Misdeclared header `.fb2` | Header claims `UTF-8` while bytes are `windows-1251`, plus unescaped `&` (`R&D & Co.`) and HTML entities (`&nbsp;`, `&mdash;`, `&laquo;`) |
| `04_multidot.author.title.fb2.zip` | Multi-dot `.fb2.zip` | Multi-dot filename + non-book `readme.txt` sibling inside ZIP before the actual `.fb2` entry |
| `05_coverless_archive.fbz` | `.fbz` ZIP container | `.fbz` extension without `<coverpage>`/`<binary>` (verifies deterministic placeholder cover rendering) |
| `06_standard_opc.fb3` | OPC `.fb3` ZIP | `[Content_Types].xml`, `_rels/.rels`, `fb3/description.xml`, `fb3/body.xml`, `fb3/_rels/body.xml.rels`, `<ul>`/`<ol>` lists, `<table>`, `<notebody>`, raw PNG cover & figure |
| `07_relative_rels_ru.fb3` | OPC `.fb3` ZIP (RU) | Leading `/` and `../img/` parent-relative OPC relationship targets in `.rels` + Russian metadata, series `#2`, and notes |
| `08_corrupt_truncated.fb2` | Truncated `.fb2` | Cut mid-tag XML stream; parser MUST return a typed failure without throwing uncaught exceptions or crashing |
| `09_classic_epub2_ncx.epub` | EPUB 2.0 `.epub` | NCX nested TOC (`#sec1_1`), inverted `Last, First` author + `opf:role="trl"` translator, `en-US` → `en`, URL-encoded `cover%20art.png`, Calibre series `#3`, unclosed HTML void tags, CSS class italics, cross-chapter link, and backlinked endnote |
| `10_rich_epub3_typography_ru.epub` | EPUB 3.0 `.epub` (RU) | IDPF SHA-1 obfuscated `.ttf` font + `@font-face` CSS, `<nav epub:type="toc">`, `belongs-to-collection` series `#3`, `<aside epub:type="footnote">` isolation, centered scene break, right-aligned signature, and zero-indent lead paragraph |
| `11_drm_encrypted.epub` | DRM `.epub` | `META-INF/encryption.xml` AES-encrypted spine XHTML; parser MUST return `DrmProtectedBook` cleanly without crashing |

## 2. Verify Mandatory Parser & Reflow Invariants

Read [parser_and_reflow_invariants.md](./references/parser_and_reflow_invariants.md) when writing or reviewing parser and paginator code, and enforce all assertions against `manifest.json` in fast JVM unit tests (`./gradlew testDebugUnitTest`):

1. **Ground-Truth Metadata Match:** Every `valid: true` entry in `manifest.json` must match `format`, `title`, `authors`, `seriesName`, `seriesNumber`, `lang`, `hasCover`, `tocCount`, `footnoteCount`, and all `canarySubstrings`.
2. **Zero Heap Retention of Base64:** `<binary>` tags in FB2 must stream-decode to disk/cache rather than holding full Base64 strings in `BookDocument`.
3. **Lossless Pagination Partition:** Concatenating rendered text across all pages `0..N-1` for any `(fontSizeSp, viewportWidth, viewportHeight)` equals 100% of body block text—zero dropped or duplicated characters at page boundaries.
4. **Reflow Locator Stability:** Converting any `BookLocator(bodyIndex, blockIndex, charOffset)` to a page at `16sp`, resizing to `28sp` (or rotating portrait ↔ landscape), and resolving the page for that `BookLocator` MUST display the exact character offset on the target page.
5. **Graceful Corruption Handling:** `08_corrupt_truncated.fb2` (`valid: false`) must yield a clean domain error result in `<200ms` without OOM or crash.

## 3. Seed Test Books onto Physical Device (`SM_S916B`)

To push all valid corpus books to `/sdcard/Download/FolioTestBooks` on a connected device for live UI testing:

```powershell
python d:\Personal\FictionBookReader\.agent\skills\fb2-fb3-corpus-harness\scripts\generate_corpus.py --out "$env:TEMP\folio_corpus" --push-adb
```
