# Parser & Reflow Invariants Reference

## 1. Container & Encoding Detection Order
1. **Inspect Magic Bytes (`first 4 bytes`):**
   - If `50 4B 03 04` (`PK\x03\x04` ZIP archive):
     - Check entries for `META-INF/container.xml`, `mimetype == application/epub+zip`, or `.opf` package manifest → route to **`EpubParser`**.
     - Check entries for `[Content_Types].xml` AND `_rels/.rels` referencing `http://www.fictionbook.org/FictionBook3/relationships/Book` (or `fb3/description.xml`) → route to **`Fb3Parser`**.
     - Otherwise find the first entry whose lowercase name ends with `.fb2` or `.epub` (ignoring `readme.txt`, `.nfo`, `__MACOSX/*`) → stream entry to **`Fb2Parser`** / **`EpubParser`**.
   - Otherwise → stream directly to **`Fb2Parser`**.
2. **FB2 Charset Resolution (Wild-Archive Safe):**
   - Check BOM first (`EF BB BF` = UTF-8, `FF FE` = UTF-16LE, `FE FF` = UTF-16BE).
   - Read first 512 ASCII bytes to extract `encoding="..."` from `<?xml ...?>`.
   - **Critical Wild-FB2 Guard:** Even if header declares `UTF-8` (or omits `encoding`), validate byte sequences! If invalid UTF-8 multibyte sequences (`0xC0..0xFF` Cyrillic high-byte patterns) are encountered, fall back to heuristic Cyrillic detection (`windows-1251` vs `KOI8-R` vs `IBM866` frequency scoring on Russian bigrams).
3. **XML Entity Sanitizer:**
   - Replace HTML named entities common in non-compliant FB2 generators (`&nbsp;` → `\u00A0`, `&mdash;` → `—`, `&ndash;` → `–`, `&laquo;` → `«`, `&raquo;` → `»`, `&hellip;` → `…`) and escape bare `&` not followed by `#[0-9]+;`, `#x[0-9a-fA-F]+;`, or `(amp|lt|gt|quot|apos);`.

## 2. FB2 ↔ FB3 Unified DOM Mapping

| Unified Block / Span | FB2 Source Element | FB3 Source Element |
| :--- | :--- | :--- |
| `SectionNode(id, depth, title)` | `<section id="...">` + `<title>` | `<section id="...">` + `<title>` |
| `ParagraphBlock` | `<p>` | `<p>` |
| `SubtitleBlock` | `<subtitle>` | `<subtitle>` |
| `EpigraphBlock(author?)` | `<epigraph>` + `<text-author>` | `<epigraph>` / `<blockquote class="epigraph">` |
| `PoemBlock(stanzas)` | `<poem>` → `<stanza>` → `<v>` | `<poem>` → `<stanza>` → `<v>` |
| `QuoteBlock` | `<cite>` | `<blockquote>` / `<cite>` |
| `ListBlock(ordered, items)` | Simulated via `<p>` bullets | `<ul>` / `<ol>` → `<li>` |
| `TableBlock(rows)` | `<table>` → `<tr>` → `<th>`/`<td>` | `<table>` → `<tr>` → `<th>`/`<td>` |
| `ImageBlock(imageId, caption)` | `<image l:href="#id" title="..."/>` | `<img src="rId..."/>` (resolved via `body.xml.rels`) |
| `EmptyLineBlock` | `<empty-line/>` | `<br/>` / empty spacing |
| `FootnoteRefSpan(targetId, label)` | `<a l:href="#id" type="note">` | `<note href="#id">` / `<a xlink:href="#id">` |
| `FootnoteBody(id, blocks)` | `<body name="notes"><section id="...">` | `<notebody id="...">` / notes relationship part |

## 3. OPC Path Normalization Rules (FB3)
- Relationship `Target` paths inside `_rels/.rels`, `fb3/_rels/description.xml.rels`, and `fb3/_rels/body.xml.rels` may be:
  - Package-root absolute (starting with `/`, e.g., `/fb3/body.xml`) → strip leading `/`.
  - Part-relative (relative to the directory of the owning part, e.g., `../img/cover.png` inside `fb3/_rels/body.xml.rels` resolves relative to `fb3/` → `img/cover.png`, or `img/diagram.png` resolves relative to `fb3/` → `fb3/img/diagram.png`).
- Always normalize `.` and `..` segments using POSIX `/`-separated path normalization before looking up `ZipFile.getEntry(normalizedPath)`.

## 4. Reflow-Safe `BookLocator` Contract
- `data class BookLocator(val bodyIndex: Int, val blockIndex: Int, val charOffset: Int)`
- Page numbers (`currentPage` / `totalPages`) are **ephemeral view state** computed for a specific `(viewportW, viewportH, fontFamily, fontSizeSp, lineSpacing, sideMarginDp, justified, hyphenation, twoColumns)` tuple.
- Never persist page numbers as the primary key of a bookmark, reading position, or quote selection.
