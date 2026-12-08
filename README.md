# Papyrus

**Papyrus** is an offline-first Android reader for **EPUB**, **PDF**, and **Markdown** (`.md`) documents—comfortable like Lithium, structured and linked like Obsidian—with optional shared reading groups and ephemeral 1:1 chat powered by a minimal Google Apps Script backend.

---

## Core Principles
- **Never modifies source documents** — all highlights, notes, bookmarks, quotes, and voice recordings live in app-private `.papyrus` companion packages.
- **100% offline reading & private annotations** — no account or server URL is required to read or annotate locally.
- **Private by default** — private notes never leave your device; only items you explicitly share to a reading group or friend chat are transmitted.
- **Minimal server** — optional Google Apps Script web app backed by your own Google Sheet, Google Drive, and `CacheService`.

---

## Features
- **Three Document Formats**:
  - **EPUB** via [Readium Kotlin Toolkit](https://github.com/readium/kotlin-toolkit) (`3.1.2`)
  - **PDF** (text-based PDFs) via Android `PdfRenderer` + `pdfbox-android` word bounding boxes, custom highlight overlays, zoom, margin cropping, fit modes, and colour filters
  - **Markdown** via `commonmark-java` with styled HTML, highlights, and JS tap/selection bridge
- **Calm Reader Experience**:
  - Default **Dark (AMOLED)** theme, plus **Paper White**, **Sepia**, and **Custom** themes
  - Paginated & vertical scroll modes, font choices (*Georgia*, *Times New Roman*, *Garamond*, *Sans*, *Arial*, *Monospace*), size, line/paragraph spacing, margins, and alignment
  - Controls stay hidden until you tap the page
- **Companion `.papyrus` Packages**:
  - One `.papyrus` ZIP container per document in `filesDir/papyrus_data/` (`manifest.json`, `annotations.json`, `quotes.json`, `bookmarks.json`, `backlinks.json`, `voice/*.m4a`)
  - Reading positions saved separately in `filesDir/papyrus_positions/` so page turns never rewrite the `.papyrus` archive
  - Full backup export/import and Room index rebuild from `.papyrus` files
- **Knowledge & Retrieval**:
  - Multi-colour highlights, text notes, voice notes (mono AAC `.m4a`, ~32 kbps, 2 min / 500 KB max), and bookmarks
  - **Quote Vault** with document/tag/category filters, **Backlinks**, and **Cross-Book Graph View**
  - Room FTS4 full-text search across current document, library, quotes, notes, and bookmarks
  - Offline **Dictionary** popup on selection + Google Search fallback
  - **Statistics** tracking active reading time (excluding idle periods > 60s), streaks, reading speed, and 28-day calendar
- **Optional Shared Reading & Chat**:
  - Email OTP sign-up/reset (`MailApp` + hashed `CacheService`), friends, and per-document reading groups
  - Shared note dots (`•`, `••`, `•••`) with `>= 48dp` touch targets, comments, and spoiler covers for passages ahead of your furthest position
  - Ephemeral 1:1 relayed chat in `CacheService` (never written to Drive or Sheets)
  - Server-verified **Root Panel** for group/account recovery

---

## Project Structure
```text
Papyrus/
├── app/                   # Android Jetpack Compose application (minSdk 28, compileSdk 36)
├── apps-script/
│   ├── Code.gs            # Google Apps Script Web App backend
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

# Build debug APK
gradle assembleDebug

# Build minified & resource-shrunk APK
gradle assembleLite -x lintVitalAnalyzeLite -x lintVitalReportLite -x lintVitalLite
```

Install onto a connected Android 9+ device:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To enable optional Friends, Groups, and Chat, deploy [`apps-script/Code.gs`](apps-script/Code.gs) following [`apps-script/README.md`](apps-script/README.md) and set the Web App URL in **Settings → Apps Script Server**.
