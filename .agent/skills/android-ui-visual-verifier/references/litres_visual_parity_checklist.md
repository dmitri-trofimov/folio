# LitRes Visual Parity Checklist for Folio

Verify each screen against these exact visual invariants captured from `SM_S916B` (`1080×2340 @ 420dpi`).
*(Local pixel-reference captures from LitRes v3.168.0 are stored at `C:\Users\dmitr\.gemini\antigravity\brain\2ea13708-ed3e-481e-bbeb-1ebfc8f390aa\ref_01_my_books.png` through `ref_07_reader_toc.png` if side-by-side visual comparison is needed.)*

## 1. Global Shell (Mini-Reader Strip & Bottom Navigation)
- **Bottom Navigation Bar:**
  - 4 items: `My Books` (`Мои книги`), `Search` (`Поиск`), `Reader` (`Читалка`), `Profile` (`Профиль`).
  - Active item icon & `11sp` label strictly `#FF5500`; inactive items `#5A617C` (Light) / `#9DA2B5` (Dark).
  - Properly padded above system 3-button / gesture navigation bar (`navigationBarsPadding()`).
- **Persistent Mini-Reader Strip:**
  - Flush above Bottom Navigation with `2dp` top progress indicator spanning full width.
  - `36×50dp` rounded cover thumbnail on left, 2-line title + author in center (no overlap with CTA), and `#EAEAF9` pill button `Read` (`Читать`) on right.

## 2. `My Books` (`Мои книги`) Dashboard
- `28sp` Bold header on left + quick search & import actions on right.
- Outlined pill card (`26dp` radius) for `Set a reading goal` (`Поставить цель чтения`).
- `Reading Now` (`Читаю сейчас`) hero container with `#ECECFF → #F4F5F7` vertical gradient (Dark: `#181E40 → #0C1324`), royal indigo count on right, horizontal cover cards (`104×156dp`) with top-right `#99000000` `•••` button, `3dp` progress bar, and bold `%` label below.
- Outlined `Saved for Later` (`Отложено`) card with `#FF5500` heart icon.
- `My Shelves` (`Мои полки`) list rows with circular icon badges and `#262FAB`/`#3D3DC7` right-aligned counts.

## 3. `Book Card` (`О книге`)
- Full-bleed blurred cover backdrop extending behind transparent status bar (`statusBarsPadding()` applied to top floating circular `←`, `•••`, `♡` buttons).
- Centered crisp cover + centered white Author & Title.
- Overlapping `24dp` top-rounded surface sheet with floating `FB2` / `EPUB` format pill straddling the top border.
- Primary `#262FAB` `Start reading` / `Continue reading` button, 3-column local stats (`% Read`, `Bookmarks`, `Quotes`), dot-separated metadata line, `#3D3DC7` clickable series row, and expandable annotation.

## 4. `Reader` (`Читалка`) Canvas, Overlays & Settings
- **Clean Page:** Seamless status bar background match (`#FFFFFF` Light, `#F9F2E2` Sepia, `#000000` Dark), compact single-line header (`Title` left, `N p. left` / `Еще N стр.` right), justified hyphenated body text with zero right-edge clipping, and `2dp` bottom progress line.
- **Blockquotes & Cites (`<blockquote>`, `<cite>`):** Minimalist book style — **no background fill**, thin `1.5dp` muted vertical accent line flush with the left text margin (`overlayIconTint` at ~52–55% alpha), `13dp` left text inset, right edge flush with main body text (`0dp` right inset), no first-line indent, and **entire block in italic** (`0.96×` body size; bold headings/subtitles inside quotes render bold-italic).
- **Top Overlay Bar:** `←` left; 4 icons right (`🔍 Search`, `⚙ Settings`, `≣ Lists`, `🔖 Bookmark`). Active panel icon turns `#FF5500`.
- **Bottom Scrubber:** Book title + `X of Y` (`X из Y`) on row 1, Chapter title + `N p. left` (`Еще N стр.`) on row 2, interactive `SeekBar` on row 3, plus floating `Return to page X` pill after scrubbing.
- **Quick Settings Sheet:** `#FF5500` sun icon + brightness slider, system brightness `#FF5500` switch, 3 swatch buttons (`White` / `Sepia` / `Black` with `1.5dp` `#FF5500` border + `✓` on active), `Font size` stepper (`−` / `+`), `Font` selector, `Vertical scroll` switch, and `#FF5500` `All settings` (`Все настройки`) link.
- **Lists Sheet (`TOC | BOOKMARKS | QUOTES`):** Uppercase tabs with `2.5dp` `#FF5500` active indicator; active TOC chapter highlighted (`#E4DEC2` in Sepia) with `#FF5500` title and page number.
