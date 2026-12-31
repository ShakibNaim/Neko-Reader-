# Changelog

All notable changes to **Neko Reader** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [1.0.0] — 2026-12-31

**Version Code:** `1` · **Package ID:** `com.aistudio.nekoreader.mvrkql` · **Min SDK:** Android 7.0 (API 24) · **Target SDK:** API 37

Initial public release of **Neko Reader** — a fast, lightweight, offline-first comic, manga, and PDF reader built with Kotlin and Jetpack Compose.

### Added

#### Library & Storage
- **Multi-format archive reader** supporting `CBZ`/`ZIP`, `CBT`/`TAR`, `PDF`, `CB7`/`7Z`, and `CBR`/`RAR4` (with RAR5 detection and clear unsupported-format feedback).
- **Zero-copy streaming channels** for `CBZ`/`ZIP` (`SeekableZipArchive`) and `CBT`/`TAR` (`SeekableTarArchive`) so large books open immediately without unpacking to disk.
- **Recursive Storage Access Framework (SAF) scanning** with persistable folder permissions, `ComicInfo.xml` metadata parsing (series, number, volume), and automatic subfolder chapter detection.
- **Optimized 420px WebP cover cache** generated on background IO threads and rendered via Coil with compact `RGB_565` bitmaps.
- **Local persistence** via DataStore & JSON repository storage (no cloud account, no analytics, no internet permission required).
- **Clean empty-state shelf** ready for local folders with instant search, format filter chips, and folder management.

#### Smart Series Clustering & Natural A–Z Sorting
- **4-tier series hierarchy:** `Main` (0) → `Compilation / Collection / Omnibus` (1) → `Side Story / Gaiden / Chronicles` (2) → `Parody / Reference / Artbook` (3).
- **Derivative & imprint-prefix clustering:** Automatically keeps spin-offs, parodies, and anthology-prefixed books beside their parent series — e.g.:
  - `Midsummer 1` → `Midsummer 2` → `Parody: Midsummer 1-2` → `Overnight`
  - `Darkest desire 1–4` → `Darkest desire the big black collection` → `wild chronicles-Darkest desire 1 to 4`
- **Word-based & numeric ranges:** Recognizes `-`, `–`, `—`, `~`, `to`, `thru`, `through`, and `&` (e.g., `1 to 4`, `2 thru 4`, `5 through 8`, `9 & 10`).
- **Natural numeric & Unicode sorting:** Handles decimals (`9.2 < 9.5 < 9.11 < 10`), letter suffixes (`5 < 5a < 5b < 6`), context-safe Roman numerals (`Final Fantasy II < IV < IX` without misparsing *I Am a Hero*), accented letters (`Éden`, `Pokémon`), and scanlation noise tags (`[Group]`, `(Digital)`, `(2024)`).
- **Optional leading-article toggle** (`Ignore "The / A / An"`) and **`A → Z` / `Z → A`** sort direction selector in Settings.
- **Franchise-prefix & short-root safety guards:** Prevents short titles (`One`, `Dark`) from swallowing unrelated series (`One Piece`, `Dark Side`) and preserves repeated unlabelled franchise prefixes (`Star Wars:`).
- **Fast `O(N)` inverted-word-index clustering** verified on 1,000-book synthetic libraries.

#### Dual-Mode Reader & Controls
- **Vertical Continuous strip** (`LazyColumn`) with a strict single-book boundary and dedicated *End of Book* card.
- **Paged mode** (`HorizontalPager`) with tap zones and toggleable **Manga Right-to-Left (RTL)** swipe direction.
- **Multi-touch pinch zoom & double-tap `1x ↔ 2x` zoom** with fast-path bypass when at `1x` for jitter-free scrolling.
- **Interactive scrubber slider** displaying live page and chapter counters plus a toggleable `2dp` bottom edge progress line when the HUD is hidden.

#### Themes & Branding
- **Three free glassmorphic themes:** Dark, pure-black AMOLED, and Light.
- **Custom Kuro-Reader-inspired pill wordmark logo** and matching adaptive launcher icon.

#### Performance & Smooth-Scrolling Architecture
- **Pre-baked `AmbientGlassBackground`** cached as a single `180×320` `ImageBitmap` blit to reduce overdraw (`4× → 1×`).
- **Flattened `ComicBookCard` rendering** using a single clip and cached `drawWithCache` borders/vignettes/progress strips, dynamic column-width Coil sizing, and bounded Material ripples.
- **Header-only image dimension scanner** (`ImageHeaderParser`) reading PNG, JPEG, and GIF headers directly from archive prefixes for instant aspect-ratio reservation.
- **Three-tier `PriorityPageLoader`** separating visible-first foreground decoding, cancellable rolling-window prefetch, and delayed aspect-ratio metadata scanning.
- **Memory-safe `PageBitmapCache`** (LRU storing compact `RGB_565` bitmaps, pre-cached `ImageBitmap`, and aspect ratios, capped between 16–64 MB).
- **Reusable PDF `ARGB_8888` scratch buffer** converted to compact `RGB_565` for cache storage with `MAX_TEXTURE_HEIGHT_PX = 4096` safety scaling.
- **Decoupled reading progress writes** to prevent library grid recomposition churn during active reading.

#### CI/CD & Testing
- **27 automated unit & Robolectric tests** covering `SmartSeriesEngine`, `ChapterDetector`, `ImageHeaderParser`, and app context verification.
- **Automated GitHub Actions release pipeline** (pinned to `ubuntu-24.04`) running tests, building the R8-minified APK, generating SHA-256 checksums, attaching source code archives, and publishing versioned releases from `CHANGELOG.md`.

### Known Limitations
- **`CBR` archives using RAR5 compression** are detected and reported as unsupported (RAR4 is supported via `junrar`).
- **Android APK signing:** Releases without configured `KEYSTORE_BASE64` / `STORE_PASSWORD` / `KEY_PASSWORD` secrets use an ephemeral build key; configure repository secrets for seamless in-place upgrades across releases.
