# Neko Reader

A fast, lightweight native Android comic, manga, and PDF reader built with Kotlin and Jetpack Compose, featuring a fluid glassmorphic UI and deterministic smart series sorting.

## Download & Install APK

1. **From GitHub Releases (automatic):**  
   Open the **Releases** tab on this repository and download **`NekoReader-release.apk`** from the latest build.
   - If no release appears yet, open the **Actions** tab → **Build & Release Neko Reader APK** → **Run workflow**.
2. **From AI Studio directly:**  
   In AI Studio, open the **Settings** menu and choose the APK/AAB export option to generate an installable APK directly.

> **Note:** For consistent updates signed with the same key across releases, optionally add `KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` under **Settings → Secrets and variables → Actions**.

## Features

- **Formats:** `CBZ/ZIP` & `CBT/TAR` (zero-copy `SeekableByteChannel`), `PDF` (native `PdfRenderer`), `CB7/7Z`, and `CBR/RAR4` (with RAR5 detection)
- **Fast SAF Scanning:** Recursive multi-folder scanning with persistable permissions, `ComicInfo.xml` parsing, subfolder chapter detection, and local JSON/DataStore persistence
- **Optimized Covers:** Background IO extraction downsampled to ~420px WebP thumbnails cached in `cacheDir` and rendered with Coil
- **Smart Series Engine:** Groups derivatives/parodies directly after their main series (e.g., *Midsummer 1 → Midsummer 2 → Parody: Midsummer 1-2 → Overnight*) with natural numeric sorting and `SPIN-OFF` badges
- **Dual-Mode Reader:** Toggle between a strict single-book Vertical Continuous strip (`LazyColumn` + *End of Book* card) and Paged mode (`HorizontalPager` + tap zones + Manga RTL toggle)
- **Smooth Controls:** Multi-touch-only pinch zoom, double-tap 1x↔2x zoom, LRU bitmap cache + 2-page prefetch, interactive scrubber slider with page/chapter counters, and a toggleable 2dp bottom progress line
- **Free Themes:** Dark, pure-black AMOLED, and Light glassmorphic modes
