# Product & Technical Specification: Folio — Offline FB2 / FB3 Reader

## 1. Overview & Goals

### 1.1 Vision
Build **Folio**, a fast, refined, **100% offline Android e-book reader** dedicated to **FictionBook 2 (`.fb2`, `.fb2.zip`, `.fbz`)** and **FictionBook 3 (`.fb3`)** formats. Visually and ergonomically, Folio replicates the layout, typography, color palettes, reading canvas, and library ergonomics of the **LitRes: Books** Android app (`ru.litres.android.international` v3.168.0, analyzed directly on Samsung Galaxy S23+ `SM_S916B`), while using the **Folio** brand name and custom adaptive launcher icon, **English (default) + Russian** UI localization, and **completely removing all network, store, cloud, subscription, account, advertising, and telemetry features**.

### 1.2 Core Principles
1. **Strictly Offline by Construction:** The app does **not** declare `android.permission.INTERNET` or `ACCESS_NETWORK_STATE` in `AndroidManifest.xml`. All parsing, cover extraction, full-text indexing, and reading statistics run locally on-device.
2. **Authentic LitRes Visual & Interaction Parity:** Preserves the clean editorial aesthetic of LitRes—crisp geometric sans-serif UI chrome, signature `#FF5500` orange active accents paired with `#3D3DC7` / `#262FAB` royal indigo CTAs, dynamic blurred-cover Book Cards, the persistent Mini-Reader "Continue Reading" bar, and the exact Sepia/Day/Night/Custom reading canvas and two-tier settings flow.
3. **First-Class Native FB2 & FB3 Support:** Full-fidelity support for legacy wild FB2 files (including `windows-1251` / `KOI8-R` encodings, `.fb2.zip` archives, inline Base64 binaries, epigraphs, poems, nested sections, tables, and footnotes) and modern OPC-packaged FB3 archives (`[Content_Types].xml`, `_rels`, `description.xml`, `body.xml`).

---

## 2. LitRes v3.168.0 Analysis & Feature Mapping

Analysis was performed against `ru.litres.android.international` (`versionName=3.168.0(0)-gp-global`, `1080×2340 @ 420dpi`) via APK resource/DEX inspection and live UI hierarchy capture.

| LitRes Subsystem / Screen | LitRes v3.168.0 Implementation | Offline Reader Decision | Adaptation Details |
| :--- | :--- | :--- | :--- |
| **App Name & Icon** | `Литрес: Книги` / `Litres: Books`, orange-white typographic "Л" | **Replace** | New name & custom vector adaptive icon (see §3.1) |
| **Bottom Navigation (5 tabs)** | `Главное` (Store), `Поиск`, `Читалка`, `Мои книги`, `Профиль` | **Adapt → 4 Tabs** | `Мои книги` (Default Home), `Поиск` (Local Search), `Читалка` (Active Book), `Профиль` (Goals, Quotes & Settings) |
| **Mini-Reader Strip** | Persistent bar above bottom nav: thin top progress bar, mini cover, scrolling title + author, `Читать` pill button | **Keep 1:1** | Always visible above bottom nav whenever an active book exists |
| **My Books (`Мои книги`)** | Search icon, `Поставить цель чтения` pill, `Читаю и слушаю` (`#ECECFF→#F4F5F7` gradient carousel), `Я слежу`, `Отложено`, rating prompt, `Мои полки` (`Куплено`, `Облако`, `Архив`, custom shelves) | **Keep & Streamline** | Keep `Цель чтения`, `Читаю сейчас` carousel, `Отложено` (Saved for Later), `Мои полки` (`Все книги`, `Серии`, `Авторы`, `Архив`, custom shelves) + prominent `Добавить книги` CTA |
| **Cloud / Local Upload (`Облако`)** | Uploads `.fb2`/`.epub`/`.pdf` to LitRes servers (`UploadUserFileBookWorker`) | **Replace → Local Import** | Instant local import via File Picker (`.fb2`, `.fb2.zip`, `.fbz`, `.fb3`), Watched Folders, and Android "Open with" / Share intents |
| **Book Card (`О книге`)** | Blurred cover header, circular `←` / `•••` / `♡` buttons, cover, author, title, rounded white sheet with `Текст` pill, store ratings/reviews/price, metadata line, series link, annotation | **Adapt for Offline** | Keep exact visual layout; replace store price/reviews with primary `Читать` / `Продолжить` CTA and local stats (`Прогресс %`, `Закладки`, `Цитаты`) + format pill (`FB2` / `FB3`) |
| **Reader Canvas (`Читалка`)** | Native `libltreader.so` + Compose chrome; optional status bar, running header (`Title` + `Еще N стр.`), justified hyphenated text, 2dp bottom progress bar | **Keep 1:1** | Pure Kotlin/Android `StaticLayout` pagination & vertical scroll engine with Russian/English TeX hyphenation |
| **Reader Top & Bottom Overlay** | Top: `←`, `▷` (TTS), `🔍` (Search), `⚙` (Settings), `≣` (TOC/Lists), `🔖` (Bookmark). Bottom: Title + `15 из 403`, Chapter + `Еще 4 стр.`, SeekBar | **Adapt (No TTS in v1)** | 4-action top toolbar (`Search`, `Settings`, `TOC/Lists`, `Bookmark` + `Back`) + bottom chapter/page scrubber with jump-back history pill |
| **Reader Settings (Compact + Full)** | Compact sheet (Brightness, System brightness, `Белый`/`Сепия`/`Чёрный`, Font size `-`/`+`, Font dropdown, Vertical scroll, `Все настройки`) + Full screen | **Keep 1:1** | All 20 typography, theme, custom 10×10 color palette, margin, spacing, gesture, and page-turn controls preserved |
| **TOC / Bookmarks / Quotes** | 3-tab full-screen sheet (`ОГЛАВЛЕНИЕ`, `ЗАКЛАДКИ`, `ЦИТАТЫ`) with `#FF5500` underline & highlighted current chapter | **Keep 1:1** | Indented multi-level TOC, page numbers, bookmarks list, color-coded quotes & notes with Markdown/TXT export |
| **Footnotes & Images** | Inline `ReferenceBottomSheetDialog` for notes; zoomable full-screen image viewer | **Keep 1:1** | Tap `[1]` note link → themed bottom sheet preview; tap book illustration → pinch-to-zoom viewer |
| **Store, Billing, Auth, Ads, Analytics** | Subscriptions, Abonements, VK/Sber/OK OAuth, AdsReader, AppMetrica, AppsFlyer, Mindbox | **Remove 100%** | Zero network code, zero SDK trackers, zero permissions |

---

## 3. Brand Identity & Visual Design System

### 3.1 App Name, Localization & Adaptive Icon Specification
- **Application Name:** **Folio** (`res/values/strings.xml` & `res/values-ru/strings.xml`)
- **Application ID:** `dev.vibecoder.folio`
- **UI Languages:** **English (default)** (`values/strings.xml`) and **Russian** (`values-ru/strings.xml`), with an in-app language selector (`English` / `Русский` / `System`) backed by `AppCompatDelegate.setApplicationLocales`.
- **Adaptive Launcher Icon (`mipmap-anydpi-v26`):**
  - **Background Layer (`ic_launcher_background`):** Deep Ink Navy `#13192E` with subtle warm radial highlight `#1D2646`.
  - **Foreground Layer (`ic_launcher_foreground`):** Stylized open hardcover book with a folded warm-orange (`#FF5500`) bookmark ribbon forming a crisp geometric page silhouette in warm cream (`#F9F2E2`). No letters or LitRes "Л" glyph.
  - **Monochrome Layer (`ic_launcher_monochrome`):** Single-color vector silhouette for Android 13+ Material You themed icons.

### 3.2 Color Tokens (Extracted from LitRes v3.168.0)

#### Application Chrome Palette (Library, Search, Book Card, Profile)
| Token Role | Light Mode Hex | Dark Mode Hex | LitRes Source Token | Usage |
| :--- | :--- | :--- | :--- | :--- |
| `brandAccent` | `#FF5500` | `#FF5500` | `orange_100` | Active bottom nav icon/label, switches, active tab underline, `Отложено` heart, active TOC item |
| `brandAccentPressed` | `#CD2D00` | `#FF884C` | `orange_120` / `orange_80` | Pressed accent states |
| `brandAccentContainer` | `#FFEDE3` | `#350000` | `orange_15` / `orange_180` | Subtle accent badges |
| `actionPrimary` | `#262FAB` | `#3D3DC7` | `blue_120` / `blue_100` | Full-width primary buttons (`Добавить книги`, `Начать читать`), section counters, series links |
| `actionSecondaryFill` | `#EAEAF9` | `#2F3655` | `blue_20` / `sat_gray_180` | Pill buttons (`Читать`), format chips (`FB2`, `FB3`) |
| `backgroundPrimary` | `#FFFFFF` | `#010B28` | `background_primary` | Root screen background |
| `backgroundSurface` | `#FFFFFF` | `#13192E` | `background_surface` | Cards, bottom sheets, bottom nav bar, mini-reader strip |
| `heroGradientStart` | `#ECECFF` | `#181E40` | `my_books_background_gradient_start` | `Читаю сейчас` container top gradient |
| `heroGradientEnd` | `#F4F5F7` | `#0C1324` | `my_books_background_gradient_end` | `Читаю сейчас` container bottom gradient |
| `contentPrimary` | `#13192E` | `#E2E4EA` | `content_primary` | Primary titles, headings, body text |
| `contentSecondary` | `#5A617C` | `#9DA2B5` | `sat_gray_140` / `sat_gray_80` | Author names, subtitles, metadata |
| `contentTertiary` | `#868CA2` | `#70778F` | `sat_gray_100` / `sat_gray_120` | Hints, disabled labels, timestamps |
| `borderOutline` | `#E2E4EA` | `#2F3655` | `sat_gray_20` / `sat_gray_180` | Outlined section cards (`Цель чтения`, `Отложено`), dividers |
| `progressTrack` | `#E9EBF0` | `#2F3655` | `sat_gray_10` / `sat_gray_180` | Book card & mini-reader progress bar track |
| `errorDanger` | `#F10030` | `#FF6666` | `red_100` / `red_light_60` | Destructive actions, corrupt file alerts |

#### E-Ink High-Contrast Mode (`einkMode = true`)
Disables all shimmer/page-curl/transition animations, replaces gradients with crisp `1dp` `#0B0B0B` borders on `#FFFFFF`, and maps grayscale levels to `#DEDEDE`, `#C5C5C5`, `#8E8E8E`, `#595959`, `#2D2D2D`, `#0B0B0B`.

#### Reader Canvas Themes & Custom Color Palettes
| Theme Preset | Page Background | Body Text | Running Header / Footer | Overlay Chrome Surface | Overlay Icon / Text Tint | Active TOC Row Fill | Divider |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Белый (`LIGHT`)** | `#FFFFFF` | `#000000` | `#9D9C9F` | `#FFFFFF` | `#626262` | `#F4F4FC` | `#DDDDDD` |
| **Сепия (`SEPIA`)** | `#F9F2E2` | `#000000` | `#767579` | `#F1ECD8` | `#927F68` / `#54381E` | `#E4DEC2` | `#E9DFCE` |
| **Серый (`GREY`)** | `#4A4A4C` | `#ECECEC` | `#B1B0B3` | `#3B393F` | `#ECECEC` | `#595959` | `#5A595B` |
| **Чёрный (`DARK` OLED)** | `#000000` | `#C4C4C6` | `#767579` | `#1A1A1A` | `#9D9C9F` | `#242325` | `#242325` |
| **Как в системе (`SYSTEM`)** | Follows OS Light (`SEPIA` or `LIGHT`) / Night (`DARK`) | — | — | — | — | — | — |

- **Custom Reader Color Scheme (`CUSTOM`) — 10×10 Swatches (exact LitRes palette):**
  - **Background Swatches (`0..9`):** `#FFFFFF`, `#E6ECED`, `#AFB7BC`, `#487B62`, `#232323`, `#F0EAD9`, `#D2DEFC`, `#69797B`, `#182D3F`, `#000000`
  - **Text Color Swatches (`0..9`):** `#FFFFFF`, `#E6D1C3`, `#C7D6A3`, `#51616D`, `#442F54`, `#F2E79A`, `#BFBFBF`, `#5E4038`, `#0B3D5A`, `#000000`
- **Quote / Highlight Selection Palette (5 colors):**
  - Yellow `#EECC04`, Peach `#FF9900`, Green `#04BE5A`, Blue `#0085FF`, Purple `#8F00FF` (rendered at `32%` alpha in Light/Sepia themes and `40%` alpha in Dark/Gray themes).

### 3.3 Typography System
- **UI Chrome Font Family:**
  - LitRes uses commercial `ALS Sirius`. For clean open-source licensing with near-identical geometric proportions and full Cyrillic/Latin coverage, use **Golos Text** (or **Inter**) across weights `400 Regular`, `500 Medium`, `600 SemiBold`, `700 Bold`:
    - Screen Display Header (`Мои книги`): `28sp` Bold, line-height `34sp`, tracking `-0.01em`
    - Section Header (`Читаю сейчас`, `Мои полки`): `20sp` Bold, line-height `26sp`
    - Book List Title: `16sp` SemiBold, max 2 lines
    - Book List Author / Body: `14sp` Regular, line-height `20sp`
    - Badges / Chips / Progress Labels: `12sp` Medium
    - Bottom Navigation Label: `11sp` Medium
- **Bundled Reader Book Typefaces (`assets/fonts/`):**
  1. **PT Serif** (Transitional Book Serif — Regular, Italic, Bold, Bold Italic)
  2. **PT Sans** (Cyrillic Humanist Sans — Regular, Italic, Bold, Bold Italic)
  3. **Fira Sans** (E-Ink & Screen Humanist Sans — Regular, Italic, Bold, Bold Italic)
  4. **FiraGO** (Multilingual Humanist Sans — Regular, Italic, Bold, Bold Italic)
  5. **Source Sans 3** (Adobe Text Humanist Sans — Variable Regular & Italic)
  6. **Noto Sans** (Open-Aperture Universal Sans — Variable Regular & Italic)
  7. **Open Sans** (Humanist Sans — Variable Regular & Italic)
  8. **Atkinson Hyperlegible Next** (High-Legibility Latin Sans — Variable Regular & Italic)
  9. **Roboto** (Sans-serif — Variable Regular & Italic)
  10. **Merriweather** (Screen Book Serif — Variable Regular & Italic)
  11. **EB Garamond** (Classic Old-Style Serif — Variable Regular & Italic)
  12. **System Sans / Serif** + **User Custom Fonts** (import any `.ttf` / `.otf` into `files/fonts/`).

---

## 4. Information Architecture & Screen-by-Screen UI Specification

### 4.1 Global Shell & Navigation Hierarchy

```mermaid
flowchart TD
    Root["App Root Scaffold"] --> MiniBar["Persistent Mini-Reader Bar (Active Book)"]
    Root --> BottomNav["Bottom Navigation Bar (#FF5500 Active State)"]

    BottomNav --> TabLibrary["1. Мои книги (Library Home)"]
    BottomNav --> TabSearch["2. Поиск (Local Library & Quotes Search)"]
    BottomNav --> TabReader["3. Читалка (Instant Resume Reader)"]
    BottomNav --> TabProfile["4. Профиль (Goals, All Quotes, Folders & Settings)"]

    TabLibrary --> GoalSheet["Reading Goal Setup / Annual Progress"]
    TabLibrary --> SectionList["Filterable & Sortable Book List"]
    TabLibrary --> ShelfDetail["Custom Shelf / Series / Author View"]
    TabLibrary --> ImportFlow["SAF File Picker / Folder Scanner"]
    TabLibrary --> BookCard["Book Card Screen (О книге)"]
    SectionList --> BookCard
    TabSearch --> BookCard

    MiniBar --> ReaderScreen["Full-Screen FB2/FB3 Reader"]
    TabReader --> ReaderScreen
    BookCard --> ReaderScreen

    ReaderScreen --> OverlayBars["Top Toolbar & Bottom Scrubber"]
    OverlayBars --> QuickSettings["Compact Reader Settings Sheet"]
    QuickSettings --> FullSettings["All Reader Settings Screen"]
    OverlayBars --> ListsSheet["Tabbed Sheet: TOC | BOOKMARKS | QUOTES"]
    OverlayBars --> BookSearch["In-Book Full-Text Search"]
    ReaderScreen --> FootnoteSheet["Inline Footnote Bottom Sheet"]
    ReaderScreen --> ImageViewer["Pinch-to-Zoom Illustration Viewer"]
    ReaderScreen --> SelectionMenu["Highlight Color / Note / Copy / Share Popup"]
```

#### Persistent Mini-Reader Strip (Above Bottom Navigation)
- Displayed on `Мои книги`, `Поиск`, `Профиль`, and `Book Card` whenever at least one book has been opened.
- **Top Edge:** `2dp` full-width progress bar (`#E9EBF0` track, `#13192E` / `#FF5500` progress indicator).
- **Left:** `36×50dp` book cover with `4dp` corner radius.
- **Center:** Line 1 = single-line marquee/ellipsized Book Title (`14sp` Medium `#13192E`); Line 2 = Author (`12sp` Regular `#5A617C`). Tapping opens `Book Card` or resumes reading.
- **Right:** Pill button `Читать` (`height = 34dp`, `radius = 17dp`, fill `#EAEAF9`, text `13sp` SemiBold `#13192E`). Tapping launches `ReaderScreen` directly at the exact saved position.

#### Bottom Navigation Bar
- Height `64dp` (+ navigation bar insets), pure surface background (`#FFFFFF` Light / `#13192E` Dark) with subtle `0.5dp` top divider.
- **4 Destinations:**
  1. **`Мои книги`** (Open book outline/filled icon) — Default start destination.
  2. **`Поиск`** (Magnifying glass icon) — Global offline search.
  3. **`Читалка`** (Play-triangle / reader icon) — Opens most recently read book immediately; if library is empty, triggers book import prompt.
  4. **`Профиль`** (Reader avatar / stats icon) — Reading goals, global quotes/bookmarks, storage/watched folders, app settings.
- Selected tab uses `#FF5500` icon + `#FF5500` label; unselected tabs use `#5A617C` icon + label.

---

### 4.2 Screen 1: `Мои книги` (Library Dashboard)
Replicates the exact visual hierarchy of LitRes `Мои книги`:
1. **Top App Bar:** Left-aligned `Мои книги` (`28sp` Bold) + right-aligned `🔍` quick search icon and `+` quick import icon.
2. **Reading Goal Pill Card (`Поставить цель чтения` / `Цель чтения: X из Y книг`):**
   - Full-width `52dp` pill (`26dp` corner radius, `1dp` border `#E2E4EA`).
   - Left teal/green circular badge (`#10CC9A` / `#018E42`) with flag icon, bold label + mini progress counter, right chevron `›`.
3. **`Читаю сейчас` (Reading Now) Hero Container:**
   - Rounded card (`20dp` radius) with vertical gradient `#ECECFF → #F4F5F7` (Dark: `#181E40 → #0C1324`), `16dp` padding.
   - Header: `Читаю сейчас` (`18sp` Bold) on left + total active count in `#3D3DC7` on right (tapping opens full "Reading Now" list).
   - Horizontal `LazyRow` (`12dp` item spacing) of active books sorted by `lastReadAt DESC`:
     - Cover card (`104×156dp`, `8dp` corner radius, soft elevation).
     - Top-right overlay on cover: `28dp` translucent dark circle (`#99000000`) with white `•••` icon opening `BookOptionsBottomSheet`.
     - Below cover: `3dp` rounded progress bar (`6dp` top margin) + bold percentage text (`3%`, `42%`) underneath.
4. **Quick Status Cards (Outlined `16dp`-radius cards, `1dp` `#E2E4EA` border):**
   - **`Отложено` (Saved for Later / Want to Read):** Left `36dp` soft-gray circle with `#FF5500` filled heart icon + bold `Отложено` + right `#3D3DC7` count.
5. **`Мои полки` (My Shelves & Smart Collections) Section:**
   - Section title `Мои полки` (`20sp` Bold) + `Создать полку` (`+` action in `#3D3DC7`).
   - Built-in smart rows (each with `40dp` `#F4F4F5` circle icon + title + right `#3D3DC7` count):
     - **`Все книги`** (All offline books not in Archive)
     - **`Серии`** (Grouped by `<sequence>` series name & book number!)
     - **`Авторы`** (Grouped alphabetically by author)
     - **`Прочитано`** (Finished books)
     - **`Архив`** (Archived books hidden from main lists)
   - User-created **Custom Shelves** (e.g., *"Фантастика"*, *"Техническая литература"*) with rename, reorder, and delete actions.
6. **Primary Import Button (`Добавить книги`):**
   - Prominent full-width `52dp` rounded button (`14dp` radius, `#262FAB` fill, `#FFFFFF` `16sp` SemiBold text) pinned at the bottom of empty/short states and accessible from header/shelves.

---

### 4.3 Screen 2: Section / Shelf Book List, Filtering & Sorting
Matches LitRes `Облако` / `SectionFragment`:
- **Top Bar:** `←` Back arrow, Section/Shelf Title, View toggle (List / 3-column Cover Grid), Sort icon, Filter icon (with `#FF5500` dot badge when active).
- **Book List Item Anatomy (List Mode):**
  - Left: `88×132dp` Cover (`8dp` radius; generated typographic placeholder cover on `#4D82AF` / `#63BE65` / `#ED8D92` / `#79466A` / `#F8DD7D` if book has no embedded cover image).
  - Middle:
    - Book Title (`16sp` SemiBold, max 2 lines)
    - Author Name (`14sp` Regular `#5A617C`, max 2 lines)
    - Metadata chips row: Lavender pill (`#F4F4FC`) with text icon + **`FB2`** or **`FB3`** (`12sp` Medium) + Series tag (`#1` if part of series) + File size (`1.4 МБ`).
    - Reading status: `Прочитано 14%` (`12sp` `#5A617C`) + `3dp` progress bar (`#E9EBF0` track, `#13192E` indicator).
    - Primary row CTA: `Читать` pill (`#EAEAF9` fill, `#262FAB` SemiBold text, `34dp` height).
  - Right: `•••` icon opening `BookOptionsBottomSheet`.
- **Sorting Options Bottom Sheet:**
  - `Недавно открытые` (Recently read — default)
  - `Недавно добавленные` (Recently imported)
  - `По названию (А–Я)` (By title)
  - `По автору (А–Я)` (By author last name)
  - `По сериям` (By series name & sequence index)
  - `По году издания` (By publication/written year)
- **Filter Sheet:**
  - **Формат:** `Все` / `FB2` / `FB3`
  - **Прогресс:** `Не начато` / `Читаю сейчас` / `Прочитано`
  - **Язык:** Dynamically populated from `<lang>` metadata (`Русский`, `English`, `Eesti`, etc.)
  - **Жанр:** Dynamically populated from FB2/FB3 genre tags.

---

### 4.4 Screen 3: Book Card (`О книге`) & Book Options Menu
Matches `01_home.png` (`ГОЛЕМ XIV` layout):
- **Dynamic Blurred Backdrop Header:**
  - Full-bleed background generated by applying a heavy Gaussian blur (`radius = 40dp`) + subtle `20%` dark scrim over the book's cover image (falls back to muted navy gradient if coverless).
  - **Top Floating Controls:** `40dp` translucent circular buttons (`#33000000` fill): `←` Back (left), `•••` Options and `♡`/`♥` `Отложено` toggle (right).
  - **Centered Cover:** `168×252dp` crisp cover with `8dp` corner radius and soft drop shadow.
  - **Author & Title:** Centered white Author name (`16sp` Medium, clickable → Author's books) and Book Title (`22sp` Bold, max 3 lines) below the cover.
- **Overlapping Rounded Content Sheet (`24dp` top-left/top-right radius, `#FFFFFF` / `#13192E`):**
  - **Floating Format Pill** straddling the sheet's top border: elevated white pill (`height = 40dp`, `1dp` `#E2E4EA` border) displaying **`FB2`** or **`FB3`**.
  - **Primary Action CTA:** Full-width `#262FAB` rounded button: **`Начать читать`** (if `0%`) or **`Продолжить чтение • 14%`**.
  - **3-Column Local Metrics Row:**
    1. **`14%`** / `прочитано` (highlighted with `#FF5500` icon when in progress, `#018E42` check when finished)
    2. **`3`** / `закладок` (tappable → opens Bookmarks tab)
    3. **`12`** / `цитат` (tappable → opens Quotes tab)
  - **Dot-Separated Metadata Line:** `~403 стр • 1981 год • RU • 1.8 МБ`
  - **Series Row (if `<sequence>` present):** Mini thumbnail + `серия ` + clickable `#3D3DC7` `<sequence name> (#number)` → opens Series view with all local books in sequence order.
  - **Annotation (`О книге`):** Rich formatted FB2/FB3 `<annotation>` paragraphs (`16sp`, line-height `24sp`), expandable via `Далее` if > 6 lines.
  - **Detailed Bibliographic Table (`Информация`):** Translator(s), Publisher, City, ISBN, Genres/Keywords chips, Original file name & storage path.
  - **Saved Quotes Preview:** Horizontal/vertical preview cards of saved quotes from this book.
- **Book Options Context Menu (`•••` Bottom Sheet):**
  - Header with mini cover, title, author, format/size.
  - Actions: `О книге`, `Отметить прочитанной` / `Сбросить прогресс`, `Отложить` / `Убрать из отложенных`, `Добавить на полку`, `Перейти к оглавлению`, `Убрать в архив` / `Восстановить из архива`, `Экспорт / Поделиться файлом`, `Удалить книгу с устройства` (with confirmation dialog).

---

### 4.5 Screen 4: Reader Screen (`Читалка`), Overlays & Settings

#### Clean Reading Canvas (`05_reader_clean.png` parity)
- **Status Bar (`Показывать строку состояния`):** Optional system clock/battery bar tinted seamlessly to match the active `ReaderTheme` page background.
- **Running Header (`Название книги`, height `24dp`):**
  - Left: single-line ellipsized Book Title (`12sp`, header tint color `#767579` / `#9D9C9F`).
  - Right: **`Еще N стр.`** (pages remaining until next TOC chapter boundary, dynamically calculated from current font/viewport!).
- **Main Text Area:**
  - Renders formatted paragraphs, hierarchical headings (`H1`–`H5`), epigraphs (right/indented italic block), poems/stanzas (centered/indented verse lines without mid-line justification stretch), blockquotes/citations, inline code/monospace, superscript/subscript, inline footnote links (`[1]` in `#3D3DC7` / `#FF5500` accent with expanded touch target), inline illustrations, and tables.
  - **2-Column Mode (`Текст в две колонки`):** Available in landscape / tablet width (`gutter = 32dp`).
- **Bottom Micro-Progress Line (`Показывать прогресс чтения`):**
  - `2dp` line flush along the very bottom screen edge showing overall book completion (`0%–100%`).

#### Gesture & Tap Zone Matrix
- **Center Zone (middle `40%` width × `50%` height):** Toggles Top & Bottom Overlay Chrome.
- **Right Zone / Bottom-Right:** Next page (inverted to Previous page when `Инвертировать зоны перелистывания` left-handed mode is ON).
- **Left Zone / Top-Left:** Previous page (inverted to Next page in left-handed mode).
- **Left-Edge Vertical Drag (`Регулировка подсветки жестом`):** Swiping up/down along the left `48dp` edge smoothly adjusts window screen brightness (`0.01f..1.0f`) with a minimal floating sun-level pill (`BrightnessOverlay`).
- **Long-Press on Word:** Initiates word/sentence selection with draggable left/right teardrop handles (`SelectionLayer`) + floating action popup.
- **Tap on Footnote Link:** Opens `FootnoteBottomSheet` without leaving the page.
- **Tap on Image:** Opens full-screen zoomable `ImageViewerOverlay` (double-tap & pinch-to-zoom up to `5×`, background matched to reader theme).
- **Hardware Volume Keys (`Use volume buttons to scroll`):** `VOLUME_DOWN` → Next page, `VOLUME_UP` → Previous page (intercepted only while Reader canvas is active).

#### Top & Bottom Overlay Chrome (`06_reader_overlay.png` parity, without TTS)
- **Top Toolbar (`56dp` + status bar inset, surface matched to `ReaderTheme`):**
  - Left: `←` (`Back` / `Назад` — exits reader to previous screen).
  - Right 4 icons (`48×48dp` touch targets, active panel icon highlighted in `#FF5500`):
    1. `🔍` **`Search` (`Поиск`)** — Opens full-text In-Book Search screen.
    2. `⚙` **`Settings` (`Настройки`)** — Opens Compact Reader Settings Bottom Sheet (`⚙` turns `#FF5500`).
    3. `≣` **`Table of Contents, Bookmarks, Quotations` (`Оглавление, Закладки, Цитаты`)** — Opens 3-tab Lists screen.
    4. `🔖` **`Add Bookmark` (`Добавить закладку`)** — One-tap toggles bookmark at current page top position (icon fills `#FF5500` when current page has a bookmark, shows subtle toast `Bookmark added`).
- **Bottom Progress Scrubber Sheet:**
  - Row 1: Book Title (left, 1 line) | **`15 из 403`** (right, current page of total reflowed pages).
  - Row 2: Current Chapter Title (left, muted, 1 line) | **`Еще 4 стр.`** (right, pages left in chapter).
  - Row 3: Interactive `SeekBar` across `1..totalPages`. When the user scrubs to preview another position, a floating pill **`Вернуться на стр. 15`** ("Return to page 15") appears so they never accidentally lose their reading spot!

#### Two-Tier Reader Settings (`07_reader_settings.png` + `Все настройки`)
1. **Compact Quick Settings Bottom Sheet:**
   - **Brightness Row:** `#FF5500` sun icon + continuous slider.
   - **System Brightness Row:** `Использовать системную яркость` + `#FF5500` switch.
   - **Quick Theme Row:** 3 equal-width rounded buttons: `Белый` (`#FFFFFF`), `Сепия` (`#F9F2E2`), `Чёрный` (`#000000`); selected preset displays `#FF5500` `1.5dp` border + `#FF5500` `✓` icon.
   - **Font Size Row:** `Размер шрифта` + numeric value (`12`..`36`, default `20`) + `−` and `+` stepper buttons.
   - **Font Family Row:** `Шрифт` + current typeface name dropdown (`Roboto`, `Open Sans`, `PT Sans`, `PT Serif`, `Merriweather`, `EB Garamond`, custom fonts).
   - **Scroll Mode Row:** `Вертикальный скролл` + `#FF5500` switch.
   - **Footer Link:** Centered `#FF5500` SemiBold button **`Все настройки`**.
2. **Full Reader Settings Screen (`Все настройки`):**
   - **Цвета и яркость (Colors & Brightness):** Brightness slider, System brightness switch, all 5 theme presets (`Как в системе`, `Белый`, `Сепия`, `Серый`, `Чёрный`) + **`Своя цветовая схема`** expandable 10-background × 10-font color swatch pickers.
   - **Текст (Text & Layout):** Font family picker (rendered in each font's own typeface), Font size stepper (`12–36sp`), **`Межстрочный интервал`** (Line spacing: `1.0×` to `2.0×` in `0.1×` steps, default `1.3×`), **`Боковые отступы`** (Side margins: Narrow `12dp` / Standard `20dp` / Wide `32dp` / Extra Wide `44dp`), **`Выравнивание по ширине`** (Justified text toggle — default ON), **`Перенос слов`** (Hyphenation toggle — default ON), **`Текст в две колонки`** (Two columns toggle).
   - **Управление чтением (Reading Controls):** **`Ориентация`** (`Автоматически` / `Вертикальная` / `Горизонтальная`), **`Вертикальный скролл`** toggle, **`Способ перелистывания`** (`Нажатие и пролистывание` / `Только нажатие` / `Только пролистывание`), **`Анимация перелистывания`** (`Сдвиг` Slide / `Листание` Page Curl / `Без анимации` Instant), **`Инвертировать зоны перелистывания`** (Left-handed mode), **`Листание кнопками громкости`**, **`Регулировка подсветки жестом`**.
   - **Показывать на странице (Show on Page):** **`Показывать строку состояния`** (Clock & battery), **`Название книги`** (Top running header), **`Показывать прогресс чтения`** (Bottom micro-bar).
   - **Reset:** **`Сбросить все настройки`** with confirmation dialog.

#### TOC, Bookmarks & Quotes (`09_reader_toc.png` parity) + Selection Popup
- **Full-Screen Sheet** styled in active `ReaderTheme` colors:
  - Top tab bar: **`ОГЛАВЛЕНИЕ`** | **`ЗАКЛАДКИ`** | **`ЦИТАТЫ`** + `×` close button; active tab has `2.5dp` `#FF5500` indicator bar.
  - **`ОГЛАВЛЕНИЕ`:** Multi-level indented chapter rows (`16dp × depth`), right-aligned starting page number; active chapter row uses active highlight background (`#E4DEC2` in Sepia) and `#FF5500` text & page number.
  - **`ЗАКЛАДКИ`:** Chronological or book-order list of manual bookmarks showing chapter title, text snippet, creation date, page/`%`, and `•••` menu (`Переименовать`, `Удалить`).
  - **`ЦИТАТЫ`:** Grouped under chapter headers (`ReaderListsChapterHeader`), showing color-coded vertical accent bar (`#EECC04` / `#FF9900` / `#04BE5A` / `#0085FF` / `#8F00FF`), quoted text, attached user note (if any), page/`%`, `•••` popup (`Изменить заметку`, `Сменить цвет`, `Скопировать`, `Поделиться`, `Удалить`), plus bottom/top **`Экспортировать все цитаты`** button (exports clean Markdown `.md` or `.txt` via SAF/Share).
- **Text Selection Popup (on word/range selection in Reader):**
  - 5 circular color dots to save/recolor highlight immediately + **`Заметка`** (opens `NoteEditorSheet`) + **`Копировать`** + **`Поделиться`** + **`Перевод / Словарь`** (fires standard Android `Intent.ACTION_PROCESS_TEXT` so offline dictionaries like Google Translate offline / ColorDict / GoldenDict work natively!).

---

## 5. FB2 & FB3 Ingestion, Parsing & Rendering Architecture

### 5.1 Supported Offline Entry Points
1. **In-App File Picker:** Android Storage Access Framework (`ActivityResultContracts.OpenMultipleDocuments`) allowing batch selection of `.fb2`, `.fb2.zip`, `.fbz`, `.zip` (containing FB2), and `.fb3` files.
2. **Watched Library Folders:** `ActivityResultContracts.OpenDocumentTree` persistent URI permissions; scans selected device folders (e.g., `/Download/Books`) on app launch or manual pull-to-refresh, deduplicating by SHA-256 content hash.
3. **External File / Share Intents (`AndroidManifest.xml`):** Registers `ACTION_VIEW` (`file://` and `content://` schemes) for `.fb2`, `.fb2.zip`, `.fbz`, `.fb3` path patterns and MIME types (`application/x-fictionbook+xml`, `application/x-fb2`, `application/fb3`, `text/xml`, `application/zip`), copying imported books into app-managed storage (or referencing SAF URI per user setting) and opening them immediately.

### 5.2 Parsing Pipeline Architecture

```mermaid
flowchart LR
    FileInput["Local File / SAF URI (.fb2, .fb2.zip, .fbz, .fb3)"] --> Sniffer["Magic-Byte & Container Sniffer"]
    Sniffer -->|"XML or single-FB2 ZIP"| Fb2Pipeline["FB2 Streaming Parser"]
    Sniffer -->|"OPC ZIP ([Content_Types].xml + fb3/)"| Fb3Pipeline["FB3 OPC Package Parser"]

    Fb2Pipeline --> Charset["Charset Detector (BOM / XML decl / Win-1251 / KOI8-R / UTF-8)"]
    Charset --> XmlPull["Lenient StAX / XmlPull + Entity Sanitizer"]
    XmlPull --> BinExtract["Streaming Base64 <binary> Cover & Image Extractor"]

    Fb3Pipeline --> OpcRels["OPC _rels/.rels & body.xml.rels Resolver"]
    OpcRels --> Fb3Desc["fb3/description.xml Metadata Parser"]
    OpcRels --> Fb3Body["fb3/body.xml Content & Raw Image Extractor"]

    BinExtract --> UnifiedDom["Unified BookDocument DOM + FTS5 Index"]
    Fb3Body --> UnifiedDom
    Fb3Desc --> RoomMeta["Room Library DB + Cover WebP Cache"]
    XmlPull --> RoomMeta
    UnifiedDom --> Paginator["Reflow-Safe StaticLayout Paginator"]
```

### 5.3 Format-Specific Edge Cases & Requirements

#### FictionBook 2 (`FB2`)
- **Container Handling:** Detect PKZIP header (`50 4B 03 04`). If ZIP does not contain `[Content_Types].xml` + `fb3/`, iterate ZIP entries to find `*.fb2` (supporting multi-dot filenames like `Author.Title.fb2.zip`).
- **Character Encoding Resilience:** Many Russian FB2 archives use `windows-1251` or `koi8-r`, and occasionally declare `utf-8` in the header while containing `windows-1251` bytes (or vice versa), or contain unescaped `&` / broken HTML named entities (`&nbsp;`, `&mdash;`). The reader stream wraps raw bytes in a BOM + `<?xml ... encoding="..."?>` inspector with UTF-8 validation fallback to `windows-1251` and a lightweight entity-repair filter.
- **Metadata Extraction (`<description>`):**
  - `<title-info>`: `<book-title>`, multiple `<author>` (`first-name`, `middle-name`, `last-name`, `nickname`), `<translator>`, `<sequence name="..." number="..."/>`, `<genre>` (mapped via embedded FB2 genre dictionary to localized RU/EN labels), `<annotation>`, `<date>`, `<lang>`, `<coverpage><image l:href="#..."/></coverpage>`.
  - `<publish-info>`: `<publisher>`, `<year>`, `<isbn>`.
  - `<document-info>`: `<id>`.
- **Body & Notes (`<body>`):**
  - First `<body>` = primary book flow; `<body name="notes">` and `<body name="comments">` = indexed into `FootnoteMap` by `<section id="...">` so `<a l:href="#note_id" type="note">` renders inline in `FootnoteBottomSheet` (and optionally remains reachable at the end of the book).
  - Supported structural & inline elements: `<section>`, `<title>`, `<subtitle>`, `<epigraph>`, `<text-author>`, `<poem>`, `<stanza>`, `<v>`, `<cite>`, `<p>`, `<empty-line/>`, `<table>`/`<tr>`/`<th>`/`<td>`, `<strong>`, `<emphasis>`, `<strikethrough>`, `<code>`, `<sub>`, `<sup>`, `<image>`.
- **Binary Assets (`<binary id="...">`):** Stream-decoded from Base64 directly to `files/books/<bookId>/images/<id>` during initial parse so raw Base64 strings are never retained in heap memory.

#### FictionBook 3 (`FB3`)
- **OPC ZIP Resolution:**
  1. Parse `_rels/.rels` to locate `http://www.fictionbook.org/FictionBook3/relationships/Book` (typically `fb3/description.xml`) and `.../metadata/thumbnail` (cover image).
  2. Parse `fb3/description.xml` (`<fb3-description id="...">`): extract `<title><main>`/`<sub>`, `<fb3-relations>` (`<subject link="author">`, `<subject link="translator">`), `<fb3-classification><subject>`, `<sequence>`, `<lang>`, `<written>`, `<annotation>`, `<publisher>`, `<isbn>`.
  3. Parse `fb3/_rels/description.xml.rels` to locate `http://www.fictionbook.org/FictionBook3/relationships/body` (typically `fb3/body.xml`).
  4. Parse `fb3/_rels/body.xml.rels` to build an `rId → zipEntryPath` map for images (`fb3/img/*`) and notes.
  5. Stream `fb3/body.xml` (`<fb3-body>`): map `<section id="...">`, `<title>`, `<subtitle>`, `<epigraph>`, `<blockquote>`, `<poem>`/`<stanza>`/`<v>`, `<ul>`/`<ol>`/`<li>`, `<table>`, `<p>`, `<b>`/`<strong>`, `<i>`/`<em>`, `<u>`, `<s>`, `<code>`, `<sub>`, `<sup>`, `<img src="rId...">`, `<note href="#...">`, and `<notebody id="...">` into the exact same `UnifiedBookDocument` model as FB2.

### 5.4 Reflow-Safe Addressing & Pagination Engine
- **Canonical Position Locator (`BookLocator`):**
  - Every reading position, bookmark, and quote boundary is stored as `(bodyIndex: Int, blockIndex: Int, charOffset: Int)` plus a monotonic `progression: Float` (`0.0..1.0` character ratio) and short text fingerprint (`contextSnippet`).
  - Changing font size, typeface, margins, line spacing, 2-column mode, or screen orientation **never** corrupts reading position, bookmarks, or highlight ranges.
- **High-Quality Typesetting & Hyphenation:**
  - Paragraph measurement uses Android `StaticLayout.Builder` with `LineBreaker.BREAK_STRATEGY_HIGH_QUALITY`, `LineBreaker.JUSTIFICATION_MODE_INTER_WORD` (when justified alignment is enabled), and `Layout.HYPHENATION_FREQUENCY_FULL` (using document `<lang>` `Locale("ru")`, `Locale("en")`, etc., backed by bundled TeX hyphenation patterns if device OEM dictionary is missing).
  - **Fast First-Page Open:** Upon opening a book, the engine immediately lays out the current chapter around `savedLocator` (< `80ms` cold open to visible page!) while a background coroutine paginates remaining chapters to compute exact global page numbers (`15 из 403`) and caches page break offsets keyed by `(bookId, viewportWidth, viewportHeight, typographyConfigHash)`.

---

## 6. Local Storage & Room Database Schema

### 6.1 Entity-Relationship Model

```mermaid
erDiagram
    BOOKS ||--o{ BOOK_AUTHORS : "written_by"
    AUTHORS ||--o{ BOOK_AUTHORS : "writes"
    SERIES ||--o{ BOOKS : "contains"
    BOOKS ||--o| READING_POSITIONS : "tracks"
    BOOKS ||--o{ BOOKMARKS : "has"
    BOOKS ||--o{ QUOTES_NOTES : "has"
    BOOKS ||--o{ READING_SESSIONS : "logs"
    SHELVES ||--o{ SHELF_BOOKS : "groups"
    BOOKS ||--o{ SHELF_BOOKS : "belongs_to"

    BOOKS {
        string id PK "UUID"
        string sha256 UK "Deduplication hash"
        string format "FB2 | FB3"
        string title
        string subtitle
        string annotation
        string lang
        string publish_year
        string publisher
        string isbn
        string series_id FK
        int series_number
        string genres_csv
        string file_path "Internal or SAF URI"
        long file_size_bytes
        string cover_path "Cached WebP cover"
        int total_chars
        int estimated_pages
        boolean is_postponed "Отложено"
        boolean is_archived "Архив"
        boolean is_finished "Прочитано"
        long imported_at
        long last_read_at
    }

    READING_POSITIONS {
        string book_id PK
        int body_index
        int block_index
        int char_offset
        float progress_ratio "0.0..1.0"
        int current_page
        int total_pages
        string chapter_title
        long updated_at
    }

    BOOKMARKS {
        string id PK
        string book_id FK
        string title
        string chapter_title
        string snippet
        int body_index
        int block_index
        int char_offset
        float progress_ratio
        long created_at
    }

    QUOTES_NOTES {
        string id PK
        string book_id FK
        string chapter_title
        string selected_text
        string note_text "Nullable user note"
        string color_hex "Highlight swatch"
        int start_body
        int start_block
        int start_offset
        int end_body
        int end_block
        int end_offset
        float progress_ratio
        long created_at
        long updated_at
    }

    SHELVES {
        string id PK
        string name UK
        int sort_order
        long created_at
    }

    READING_SESSIONS {
        string id PK
        string book_id FK
        long started_at
        long duration_seconds
        int chars_read
        string date_local "YYYY-MM-DD"
    }
```

- **Full-Text Search (`SQLite FTS5`):**
  - `books_fts` virtual table indexing `title`, `authors`, `series`, `annotation`, `genres` for instant `Поиск` tab results.
  - Per-book parsed block cache (`cache/parsed_dom/<bookId>.bin`) enabling sub-`100ms` full-book phrase search with context highlighting.
- **Preferences (`Jetpack DataStore`):**
  - Stores `ReaderSettings` (`theme`, `customBgIndex`, `customFontColorIndex`, `fontFamily`, `fontSizeSp`, `lineSpacingMultiplier`, `sideMarginDp`, `justified`, `hyphenation`, `twoColumns`, `verticalScroll`, `pageTurnMode`, `pageAnimation`, `invertTapZones`, `volumeKeyPaging`, `brightnessGesture`, `useSystemBrightness`, `customBrightness`, `showStatusBar`, `showBookTitle`, `showProgressBar`), `AppThemeMode` (`SYSTEM`, `LIGHT`, `DARK`, `EINK`), and `ReadingGoalConfig` (`annualBookTarget`, `dailyMinutesTarget`).

---

## 7. Recommended Android Tech Stack & Implementation Plan

### 7.1 Technical Stack
- **Language & Build:** Kotlin `2.1+`, Gradle Kotlin DSL, Android Gradle Plugin `8.x`, `minSdk = 29` (Android 10+, covering Samsung `SM_S916B` on Android 14–17), `targetSdk = 35`.
- **UI Framework:** 100% **Jetpack Compose** + Material 3 customized with `LitresDesignTheme` & `LitresReaderTheme`, Compose Navigation (type-safe routes), and custom `Canvas` / `StaticLayout` page renderer for deterministic zero-jank pagination and page-turn animations.
- **Data & Persistence:** **Room** (with SQLite FTS5), **Proto / Preferences DataStore**, **Coil 3** (cover & book image loading + blurred backdrop transformation).
- **DI & Concurrency:** **Hilt** or **Koin**, Kotlin **Coroutines & Flow**.
- **XML / Archive Processing:** Android `XmlPullParser` + Apache `commons-compress` or `java.util.zip` + ICU4J / custom charset detector (`UTF-8`, `UTF-16`, `windows-1251`, `KOI8-R`, `IBM866`).
- **Zero Network Guarantee:** `AndroidManifest.xml` explicitly omits `INTERNET` permission; automated lint/unit test asserts no `INTERNET` permission is merged by any transitive library.

### 7.2 Phased Delivery Roadmap
1. **Milestone 1 — Foundation, Branding & Design System:** Project scaffolding, custom adaptive launcher icon & app name, `Golos Text` + 6 reader typefaces bundle, LitRes Light/Dark/E-Ink & Reader theme tokens, Room database + DataStore.
2. **Milestone 2 — FB2 & FB3 Parsers & Offline Import:** Charset-resilient FB2/FB2.ZIP parser, OPC FB3 parser, cover & image caching, SAF file/folder import, external `ACTION_VIEW` file associations.
3. **Milestone 3 — Library UI (`Мои книги`, `Поиск`, `Book Card`, Shelves, Mini-Reader):** Full LitRes-style library dashboard, `Читаю сейчас` gradient carousel, shelves, filters/sorting, dynamic blurred-backdrop Book Card, persistent Mini-Reader strip, and `Цель чтения` tracker.
4. **Milestone 4 — Paginated & Scroll Reader Engine (`Читалка`):** `StaticLayout` reflow paginator with Russian/English hyphenation, page-curl/slide/scroll modes, 2-column mode, tap zones, left-edge brightness gesture, compact & full reader settings, inline footnotes, and zoomable image viewer.
5. **Milestone 5 — TOC, Bookmarks, Multi-Color Quotes/Notes & Search:** 3-tab `TOC | BOOKMARKS | QUOTES` (`ОГЛАВЛЕНИЕ | ЗАКЛАДКИ | ЦИТАТЫ`) screen, teardrop text selection & highlight colors, note editor, Markdown/TXT quote export, in-book search, English + Russian localization audit, and APK verification on `SM_S916B`.
