<div align="center">

# Neko Reader

**A fast, lightweight, offline-first comic, manga, and PDF reader for Android**  
Built with Kotlin, Jetpack Compose, and Material Design 3 in a fluid glassmorphic UI.

![Version](https://img.shields.io/badge/version-1.0.0-38BDF8?style=flat-square)
![Platform](https://img.shields.io/badge/platform-Android%207.0%2B%20(API%2024--37)-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202026.06.01-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![CI](https://github.com/ShakibNaim/Neko-Reader-/actions/workflows/android-release.yml/badge.svg)

[Download Release](https://github.com/ShakibNaim/Neko-Reader-/releases) · [Changelog](./CHANGELOG.md) · [Build from Source](#building-from-source) · [Report Issue](https://github.com/ShakibNaim/Neko-Reader-/issues)

</div>

---

## Table of Contents

- [Overview](#overview)
- [Supported Formats](#supported-formats)
- [Smart Series Sorting Engine](#smart-series-sorting-engine)
- [Performance & Smooth-Scrolling Architecture](#performance--smooth-scrolling-architecture)
- [Dual-Mode Reader & Themes](#dual-mode-reader--themes)
- [Download & Install](#download--install)
- [Version Details & Release Pipeline](#version-details--release-pipeline)
- [Building from Source](#building-from-source)
- [Project Structure](#project-structure)
- [Tech Stack](#tech-stack)
- [Privacy & Permissions](#privacy--permissions)
- [Contributing](#contributing)

---

## Overview

**Neko Reader** is designed to open large local comic, manga, and PDF collections instantaneously while staying completely offline, ad-free, and lean.

- **Zero-copy archive streaming** for `CBZ`/`ZIP` and `CBT`/`TAR` files — no full extraction to storage required.
- **Deterministic smart series clustering** keeps volumes, collections, side stories, chronicles, and parodies organized together without manual tagging.
- **Silky 60/120 FPS scrolling** backed by header-only aspect-ratio scanning, `RGB_565` bitmap caching, priority viewport loading, and a single-blit glassmorphic backdrop.
- **100% local & private** — no accounts, no analytics, no internet permission.

---

## Supported Formats

| Format | Extensions | Engine / Decoder | Notes |
| --- | --- | --- | --- |
| **ZIP Comic Book** | `.cbz`, `.zip` | Zero-copy `SeekableZipArchive` | Streams compressed entries directly via `SeekableByteChannel` |
| **TAR Comic Book** | `.cbt`, `.tar` | Zero-copy `SeekableTarArchive` | Direct random-access reads with prefix header support |
| **PDF Document** | `.pdf` | Native Android `PdfRenderer` | Reuses a single `ARGB_8888` scratch buffer converted to `RGB_565` |
| **7-Zip Comic Book** | `.cb7`, `.7z` | Apache Commons Compress + XZ | Bounded in-memory prefetch cache (`~24 MB`) |
| **RAR Comic Book** | `.cbr`, `.rar` | `junrar` (RAR4) | Detects RAR5 headers and reports unsupported compression clearly |

Metadata & structure support:
- **`ComicInfo.xml` parsing** (`Series`, `Number`, `Volume`) for accurate ordering even when filenames are ambiguous.
- **Automatic subfolder chapter detection** via `ChapterDetector` (strips shared root folders and sorts chapter entries naturally).
- **Recursive SAF folder scanning** with persistable Android folder permissions.

---

## Smart Series Sorting Engine

`SmartSeriesEngine` provides deterministic **Smart Series Clustering** and **Natural A–Z** sorting with zero external NLP dependencies (powered by Kotlin + thread-local Unicode `java.text.Collator`).

### 4-Tier Series Hierarchy

Books within the same series cluster are ordered automatically across four tiers:

| Tier | Category | Examples of Recognized Keywords | Badge / Behavior |
| :---: | --- | --- | --- |
| **0** | **Main Series** | Standard volumes, chapters, issues | Ordered naturally by volume/chapter/suffix |
| **1** | **Compilation / Collection** | `collection`, `complete collection`, `collected edition`, `omnibus`, `compendium`, `deluxe edition`, `box set`, `treasury`, `bundle` | Grouped immediately after main entries (`isDerivative = false`) |
| **2** | **Side Story / Anthology** | `side story`, `spin-off`, `gaiden`, `omake`, `one-shot`, `extra`, `special`, `prequel`, `sequel`, anthology/chronicle prefixes | Flagged with `SPIN-OFF` badge & searchable tag |
| **3** | **Parody / Reference** | `parody`, `doujinshi`, `anthology`, `fanbook`, `artbook`, `companion`, `guide` | Placed at the end of its parent series cluster |

### Real-World Sorting Examples

**1. Derivative & parody grouping**
```text
Input:  Overnight, Parody: Midsummer 1-2, Midsummer 2, Midsummer 1
Output: Midsummer 1
        Midsummer 2
        Parody: Midsummer 1-2   (cluster: midsummer, tier: 3)
        Overnight
```

**2. Collection subtitles + chronicle-prefixed word ranges**
```text
Input:  Overnight, wild chronicles-Darkest desire 1 to 4,
        Darkest desire the big black  collection, Darkest desire 1..4
Output: Darkest desire 1
        Darkest desire 2
        Darkest desire 3
        Darkest desire 4
        Darkest desire the big black collection     (cluster: darkest desire, tier: 1, COLLECTION)
        wild chronicles-Darkest desire 1 to 4       (cluster: darkest desire, tier: 2, CHRONICLES, [1, 4])
        Overnight
```
*(Even when **only** `Darkest desire the big black collection` and `wild chronicles-Darkest desire 1 to 4` exist in the library, both still cluster together under `darkest desire`.)*

**3. Precision edge cases handled cleanly**
- **Word & symbol ranges:** `1-4`, `1–4`, `1 to 4`, `2 thru 4`, `5 through 8`, `9 & 10`
- **Decimals & letter suffixes:** `9.2 < 9.5 < 9.11 < 10` and `5 < 5a < 5b < 6`
- **Context-safe Roman numerals:** `Final Fantasy II < IV < IX` (without breaking *I Am a Hero 1*)
- **Leading articles toggle:** Optionally sort *The Boys 1* under **B** and *A Silent Voice 1* under **S**
- **Noise tag stripping:** Ignores `[Group]`, `(Digital)`, `(2024)`, and scan tags for sorting without altering displayed titles
- **Unicode collation:** Correctly orders accented titles (`Éden`, `Pokémon`) alongside ASCII
- **Safety guards:** Short roots (`One`, `Dark`) never absorb unrelated series (`One Piece`, `Dark Side`), and repeated unlabelled franchise prefixes (`Star Wars: Darth Vader 1`, `Star Wars: Clone Wars 1`) remain grouped under their franchise
- **Scale:** `O(N)` inverted-word-index clustering handles 1,000+ books in well under 3 seconds

---

## Performance & Smooth-Scrolling Architecture

Neko Reader was engineered specifically to eliminate frame drops on both the shelf grid and inside large vertical/paged books:

- **Pre-baked glass backdrop (`AmbientGlassBackground`):** Renders the ambient gradient mesh once into a cached `180×320` `ImageBitmap` blit (cutting background overdraw from `4×` to `1×`).
- **Flattened shelf cards (`ComicBookCard`):** Single clip pass with cached `drawWithCache` border, vignette, and progress strip, dynamic column-width Coil sizing, bounded Material ripples, and compact `RGB_565` cover thumbnails (`420px` WebP stored in `cacheDir`).
- **Header-only aspect-ratio parsing (`ImageHeaderParser`):** Reads PNG, JPEG, and GIF dimensions from archive entry prefix bytes before decoding full pages, preventing scroll jumps in vertical strips.
- **3-tier `PriorityPageLoader`:**
  - *Foreground pool* (2 threads) for currently visible pages
  - *Prefetch pool* (1 thread) with automatic cancellation for out-of-viewport rolling window pages
  - *Metadata pool* (1 thread, delayed `180ms`) so page `0` renders before scanning remaining headers
- **Memory-safe `PageBitmapCache`:** LRU cache storing compact `RGB_565` bitmaps (`MAX_TEXTURE_HEIGHT_PX = 4096`), pre-cached `ImageBitmap` handles, and aspect ratios (`1/6` heap, clamped `16–64 MB`).
- **Zero-churn progress updates:** Active reading progress avoids emitting full library list updates until closing the book or performing explicit saves.
- **Gesture fast-path:** At `1x` zoom, touch input bypasses zoom interception so `LazyColumn` and `HorizontalPager` flings remain native and immediate.

---

## Dual-Mode Reader & Themes

- **Vertical Continuous Mode** (`LazyColumn`): Seamless webtoon/comic strip with strict single-book boundaries and an *End of Book* card.
- **Paged Mode** (`HorizontalPager`): Classic page-flip reader with tap navigation zones and a **Manga Right-to-Left (RTL)** toggle.
- **Zoom & Controls:** Multi-touch pinch zoom, double-tap `1x ↔ 2x` zoom, interactive page scrubber slider with live page/chapter counters, and a toggleable `2dp` bottom edge progress line when the HUD is hidden.
- **Library Controls:** Instant title/series/tag search, format filter chips (`CBZ`, `CBR`, `CB7`, `CBT`, `PDF`), configurable shelf columns (`2`, `3`, `4`), sort direction (`A → Z` / `Z → A`), Smart Series toggle, leading-article toggle, and one-tap cover cache rebuild.
- **3 Free Glassmorphic Themes:** **Dark**, pure-black **AMOLED**, and **Light** — unlocked with no paywalls or ads.

---

## Download & Install

### From GitHub Releases (Recommended)
1. Open the **[Releases](https://github.com/ShakibNaim/Neko-Reader-/releases)** page.
2. Download **`NekoReader-v1.0.0-release.apk`** (or the latest tagged version).
3. Tap the APK on your Android device to install (allow *Install unknown apps* for your browser or file manager if prompted).
4. *(Optional)* Verify the download integrity using the attached **`SHA256SUMS.txt`**:
   ```bash
   sha256sum -c SHA256SUMS.txt
   ```

Each tagged release also attaches:
- `NekoReader-v<version>-release.apk` — R8-minified, resource-shrunk release APK
- `NekoReader-v<version>-source.zip` & `NekoReader-v<version>-source.tar.gz` — clean snapshots of the exact source code for that release
- `SHA256SUMS.txt` — SHA-256 checksums for every release asset

> **Note on seamless updates:** To keep APK upgrades signed with the same key across CI releases, add `KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` under **Settings → Secrets and variables → Actions**. If omitted, the workflow safely signs builds with an ephemeral build key.

---

## Version Details & Release Pipeline

| Field | Value |
| --- | --- |
| **Current Version** | `1.0.0` |
| **Version Code** | `1` |
| **Application ID** | `com.aistudio.nekoreader.mvrkql` |
| **Min / Target / Compile SDK** | `24` (Android 7.0) / `37` / `37` |
| **Changelog** | [`CHANGELOG.md`](./CHANGELOG.md) |
| **CI Workflow** | [`.github/workflows/android-release.yml`](./.github/workflows/android-release.yml) |

### Creating a Proper Versioned Release

1. Update `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add a matching `## [X.Y.Z] — YYYY-MM-DD` section to `CHANGELOG.md`.
3. Commit and push a SemVer tag:
   ```bash
   git add app/build.gradle.kts CHANGELOG.md README.md
   git commit -m "release: v1.0.0"
   git tag -a v1.0.0 -m "Neko Reader v1.0.0"
   git push origin main --tags
   ```
4. GitHub Actions (`ubuntu-24.04`) automatically:
   - Runs the unit & Robolectric test suite (`./gradlew :app:testDebugUnitTest`)
   - Builds the R8-minified release APK (`./gradlew :app:assembleRelease`)
   - Packages versioned APK + clean source archives (`.zip` & `.tar.gz`) + `SHA256SUMS.txt`
   - Pulls release notes directly from `CHANGELOG.md` and publishes a full GitHub Release marked **Latest**

---

## Building from Source

### Prerequisites
- **JDK 21** (Temurin recommended)
- **Android Studio** (supporting AGP `9.1.1`, Kotlin `2.4.21`, compileSdk `37`)
- **Android SDK** with API 37 platform installed

### Commands

```bash
# Clone the repository
git clone https://github.com/ShakibNaim/Neko-Reader-.git
cd Neko-Reader-

# Run all 27 unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Build a debug APK
./gradlew :app:assembleDebug

# Build an R8-minified release APK (provide signing environment variables)
KEYSTORE_PATH=/path/to/my-upload-key.jks \
STORE_PASSWORD=your-store-password \
KEY_PASSWORD=your-key-password \
./gradlew :app:assembleRelease
```

---

## Project Structure

```text
.
├── .github/workflows/
│   └── android-release.yml          # Automated test, build, source packaging & release workflow
├── app/
│   ├── build.gradle.kts             # Version metadata, SDK targets, R8 & dependencies
│   ├── proguard-rules.pro           # Release shrinking rules (junrar / commons-compress)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/example/
│       │   │   ├── MainActivity.kt
│       │   │   ├── NekoApplication.kt
│       │   │   ├── data/
│       │   │   │   ├── archive/     # ChapterDetector, ComicBookReader, ComicInfoParser,
│       │   │   │   │                # ImageHeaderParser, SeekableTarArchive, SeekableZipArchive
│       │   │   │   ├── model/       # ArchiveModels (ComicBook, ComicMetadata, AppSettings)
│       │   │   │   └── storage/     # CoverCacheManager, LibraryRepository, PageBitmapCache,
│       │   │   │                    # SettingsDataStore
│       │   │   ├── domain/
│       │   │   │   └── SmartSeriesEngine.kt
│       │   │   └── ui/
│       │   │       ├── components/  # GlassComponents (baked backdrop, cards, brand mark)
│       │   │       ├── library/     # LibraryScreen, LibraryViewModel, SettingsSheet
│       │   │       ├── reader/      # ReaderScreen, PriorityPageLoader
│       │   │       └── theme/       # Color, Theme (Dark / AMOLED / Light), Type
│       │   └── res/                 # Adaptive icon, launcher resources, strings.xml
│       └── test/java/com/example/
│           ├── SmartSeriesEngineTest.kt     # 21 sorting, clustering & scale tests
│           ├── ImageHeaderParserTest.kt     # 4 binary header parser tests
│           ├── ExampleRobolectricTest.kt    # Context test
│           └── ExampleUnitTest.kt           # Sanity test
├── gradle/
│   └── libs.versions.toml           # Centralized dependency catalog
├── CHANGELOG.md                     # Release notes (Keep a Changelog)
└── README.md
```

---

## Tech Stack

| Layer | Library / Tool | Version |
| --- | --- | --- |
| Build | Android Gradle Plugin (AGP) | `9.1.1` |
| Language | Kotlin | `2.4.21` |
| UI | Jetpack Compose BOM | `2026.06.01` |
| Material | Material 3 + Extended Icons | via Compose BOM |
| Async | Kotlinx Coroutines | `1.10.2` |
| Image Loading | Coil Compose | `2.7.0` |
| Preferences | Jetpack DataStore | `1.1.7` |
| 7Z / Compression | Apache Commons Compress + XZ | `1.26.2` / `1.9` |
| RAR4 | `junrar` | `7.5.5` |
| Testing | JUnit 4 + Robolectric | `4.13.2` / `4.16.1` |

---

## Privacy & Permissions

Neko Reader requests **no runtime dangerous permissions**, **no `READ_EXTERNAL_STORAGE` / `READ_MEDIA_IMAGES`**, and **no `INTERNET` permission**.  
All library access goes exclusively through Android's **Storage Access Framework (SAF)** document-tree picker, granting access only to the folders you explicitly select.

---

## Contributing

1. Fork the repository and create a feature branch (`git checkout -b feat/your-feature`).
2. Add or update unit tests for any parsing, archive, or sorting changes.
3. Verify all tests pass with `./gradlew :app:testDebugUnitTest`.
4. Open a pull request describing your changes clearly.

For full version history, see **[CHANGELOG.md](./CHANGELOG.md)**.
