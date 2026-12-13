# Canonical Folio Design Tokens Reference

All UI chrome and reader surfaces must reference `FolioTheme.colors` / `ReaderPalette` defined from these exact tokens (never Material 3 default purple `#6750A4`):

```kotlin
// 1. App Chrome Brand & Surface Tokens
val FolioBrandOrange       = Color(0xFFFF5500) // Active nav tab, switches, active TOC underline, heart
val FolioBrandOrangePress  = Color(0xFFCD2D00)
val FolioBrandOrangeSoft   = Color(0xFFFFEDE3)

val FolioIndigoPrimary     = Color(0xFF262FAB) // Light primary CTA buttons, counters
val FolioIndigoPrimaryDark = Color(0xFF3D3DC7) // Dark primary CTA buttons, series links
val FolioIndigoPillLight   = Color(0xFFEAEAF9) // 'Read' pill button, FB2/EPUB format chip
val FolioIndigoChipSubtle  = Color(0xFFF4F4FC)

val FolioBgLight           = Color(0xFFFFFFFF)
val FolioSurfaceLight      = Color(0xFFFFFFFF)
val FolioHeroGradStartL    = Color(0xFFECECFF)
val FolioHeroGradEndL      = Color(0xFFF4F5F7)
val FolioTextPrimaryLight  = Color(0xFF13192E)
val FolioTextSecondaryLight= Color(0xFF5A617C)
val FolioOutlineLight      = Color(0xFFE2E4EA)
val FolioProgressTrackLight= Color(0xFFE9EBF0)

val FolioBgDark            = Color(0xFF010B28)
val FolioSurfaceDark       = Color(0xFF13192E)
val FolioHeroGradStartD    = Color(0xFF181E40)
val FolioHeroGradEndD      = Color(0xFF0C1324)
val FolioTextPrimaryDark   = Color(0xFFE2E4EA)
val FolioTextSecondaryDark = Color(0xFF9DA2B5)
val FolioOutlineDark       = Color(0xFF2F3655)

// 2. Reader Preset Palettes
// LIGHT: page=#FFFFFF, text=#000000, header=#9D9C9F, chrome=#FFFFFF, activeToc=#F4F4FC, divider=#DDDDDD
// SEPIA: page=#F9F2E2, text=#000000, header=#767579, chrome=#F1ECD8, tint=#927F68, activeToc=#E4DEC2, divider=#E9DFCE
// GREY:  page=#4A4A4C, text=#ECECEC, header=#B1B0B3, chrome=#3B393F, activeToc=#595959, divider=#5A595B
// DARK:  page=#000000, text=#C4C4C6, header=#767579, chrome=#1A1A1A, tint=#9D9C9F, activeToc=#242325, divider=#242325

// 3. Custom Reader 10x10 Color Swatches
val CustomReaderBackgrounds = listOf(
    0xFFFFFFFF, 0xFFE6ECED, 0xFFAFB7BC, 0xFF487B62, 0xFF232323,
    0xFFF0EAD9, 0xFFD2DEFC, 0xFF69797B, 0xFF182D3F, 0xFF000000
)
val CustomReaderFontColors = listOf(
    0xFFFFFFFF, 0xFFE6D1C3, 0xFFC7D6A3, 0xFF51616D, 0xFF442F54,
    0xFFF2E79A, 0xFFBFBFBF, 0xFF5E4038, 0xFF0B3D5A, 0xFF000000
)

// 4. Quote Highlight Colors
val QuoteHighlightPalette = listOf(
    0xFFEECC04, // Yellow
    0xFFFF9900, // Peach
    0xFF04BE5A, // Green
    0xFF0085FF, // Blue
    0xFF8F00FF  // Purple
)
```

## Bundled Fonts Checklist
- **UI Chrome:** `Golos Text` (`res/font/golos_text.ttf`, variable weight covering Regular `400`, Medium `500`, SemiBold `600`, Bold `700`).
- **Reader Typefaces (`assets/fonts/`):** `PT Serif`, `PT Sans`, `Fira Sans`, `FiraGO`, `Source Sans 3`, `Noto Sans`, `Open Sans`, `Atkinson Hyperlegible Next`, `Roboto`, `Merriweather`, `EB Garamond` + user-imported `.ttf`/`.otf`.
