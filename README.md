# Papyrus

**Papyrus** is an offline-first Android reader for **EPUB**, **PDF**, and **Markdown** (`.md`) documents—comfortable like Lithium, structured and linked like Obsidian—with optional shared reading groups and ephemeral 1:1 chat powered by a minimal Google Apps Script backend.

---

## Core Principles
- **Never modifies source documents** — all highlights, notes, bookmarks, quotes, and voice recordings live in app-private `.papyrus` companion packages.
- **100% offline reading & private annotations** — no account is required to read, annotate, or use the offline English dictionary.
- **Private by default** — private notes never leave your device; only items you explicitly share to a reading group or friend chat are transmitted.
- **Minimal server** — Google Apps Script web app backed by a private Google Sheet, Google Drive, and `CacheService`.

---

## Features
- **Three Document Formats**:
  - **EPUB** via [Readium Kotlin Toolkit](https://github.com/readium/kotlin-toolkit) (`3.1.2`)
  - **PDF** (text-based PDFs) via Android `PdfRenderer` + `pdfbox-android` word bounding boxes, continuous vertical page scroll, pinch & double-tap zoom with bounded pan and high-DPI re-rendering, custom highlight overlays, margin cropping, fit modes, and colour filters
  - **Markdown** via `commonmark-java` (`escapeHtml(true)` + CSP) with offline **KaTeX** (`assets/katex/`) math rendering, highlights, and JS tap/selection bridge
- **Lithium-Inspired Immersive Reader**:
  - Default **Dark (AMOLED)** theme and **Scroll** reading mode, plus **Paper White**, **Sepia**, and **Custom** themes
  - Paginated (EPUB) & vertical scroll modes, font choices (*Georgia*, *Times New Roman*, *Garamond*, *Sans*, *Arial*, *Monospace*), size, line/paragraph spacing, margins, and alignment
  - Compact reader bars stay hidden until you tap the page; selecting text pops up instant actions (multi-colour highlights with tap-same-colour de-highlight, Note, Voice, Quote, Define)
  - In-reader **Table of Contents / Chapters**, **Bookmarks**, and **Highlights** drawer (swipe from left edge or tap TOC icon)
  - Long-press multi-select in **Library** (Organize, Share via `FileProvider`, Remove) and **Quote Vault** (Quotes, Bookmarks, Backlinks)
- **Companion `.papyrus` Packages**:
  - One `.papyrus` ZIP container per document in `filesDir/papyrus_data/` (`manifest.json`, `annotations.json`, `quotes.json`, `bookmarks.json`, `backlinks.json`, `voice/*.m4a`) with path-traversal protection
  - Reading positions saved separately in `filesDir/papyrus_positions/` so page turns never rewrite the `.papyrus` archive
  - Full backup export/import and Room index rebuild from `.papyrus` files
- **Knowledge, Offline WordNet Dictionary & Retrieval**:
  - Built-in **WordNet 3.0 SQLite dictionary** (`assets/papyrus_dict.db`, ~77,400 words / ~85,000 POS entries) queried on demand without loading into RAM at startup, plus Google Search fallback
  - Multi-colour highlights, text notes, voice notes (mono AAC `.m4a`, ~32 kbps, 2 min / 500 KB max), and bookmarks
  - **Quote Vault** with document/tag/category filters, **Backlinks**, and **Cross-Book Graph View**
  - Room FTS4 full-text search across current document, library, quotes, notes, and bookmarks
  - **Statistics** tracking active reading time (excluding idle periods > 60s), streaks, reading speed, and 28-day calendar
- **Account, Shared Reading & Ephemeral Chat**:
  - Dedicated **Account** drawer section for email OTP sign-up/reset and sign-in (with pre-OTP password validation and hardcoded backend URL)
  - Friends & per-document reading groups with `LockService`-guarded delta sync, shared-note dots (`•`, `••`, `•••`) with `>= 48dp` touch targets, comments, and spoiler covers
  - Ephemeral 1:1 relayed chat in `CacheService` (never written to Drive or Sheets)
  - Server-verified **Root Panel** for inspecting groups, removing items, restoring Drive backups, and managing accounts

---

## Project Structure
```text
Papyrus/
├── app/                   # Android Jetpack Compose application (minSdk 28, compileSdk 36)
│   └── src/main/assets/   # Indexed WordNet SQLite dictionary (papyrus_dict.db) & offline KaTeX
├── desktop/               # Linux Compose for Desktop application (Arch, Debian, Ubuntu, etc.)
├── apps-script/
│   ├── Code.gs            # Security-hardened Google Apps Script Web App backend
│   └── README.md          # Deployment & Root User setup instructions
├── gradle/                # Version catalog (libs.versions.toml)
└── Papyrus Project Brief.md
```

---

## Building & Testing

```bash
export JAVA_HOME=/home/Rurushu/Android/jdks/jdk-21
export ANDROID_HOME=/home/Rurushu/Android/Sdk

# Run unit tests
gradle testDebugUnitTest

# Build normal APK (Papyrus.apk)
gradle assembleDebug

# Build minified APK (Papyrus-Lite.apk, isMinifyEnabled = true)
gradle assembleMinified -x lintVitalAnalyzeMinified -x lintVitalReportMinified -x lintVitalMinified
```

Install onto a connected Android 9+ device:
- **Prebuilt APK**: Download `Papyrus-Lite.apk` from the [GitHub Releases](https://github.com/ruru-devs/Papyrus/releases) page.
```bash
adb install -r Papyrus-Lite.apk
```

---

## Linux Installation (Arch, Debian/Ubuntu, Fedora, etc.)

### Prerequisites
Install Java 21+:
- **Arch Linux**: `sudo pacman -S jdk21-openjdk`
- **Debian / Ubuntu**: `sudo apt install openjdk-21-jdk`
- **Fedora**: `sudo dnf install java-21-openjdk`

### Build & Run
```bash
# Build a self-contained runnable JAR
gradle :desktop:packageUberJarForCurrentOs

# Run Papyrus on Linux
java -jar desktop/build/compose/jars/Papyrus-linux-x64-0.1.1.jar
```

Optional native Linux packages:
```bash
# Debian / Ubuntu .deb package
gradle :desktop:packageDeb

# Portable AppImage
gradle :desktop:packageAppImage
```

Linux user data, `.papyrus` companion archives, and the offline WordNet dictionary are stored in `~/.local/share/papyrus/`.
