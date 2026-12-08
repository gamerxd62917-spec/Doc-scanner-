# DocuScan – Professional PDF Toolkit & Document Scanner

DocuScan is a complete, production-ready, offline-first Android application built with Kotlin, Jetpack Compose (Material Design 3), CameraX, Android `PdfDocument` & `PdfRenderer`, Room SQLite, Jetpack DataStore, and Google ML Kit On-Device Text Recognition (English & Hindi/Devanagari).

---

## Core Features

1. **Home Dashboard**:
   - DocuScan brand header, `"Good morning"` greeting, quick search bar, settings shortcut, and offline protection badge.
   - Hero Scan Document Card (`"Scan your documents in seconds"` → `"Start Scanning"`).
   - 8-Item Quick Tools Grid (`Scan Document`, `Image to PDF`, `Merge PDF`, `Split PDF`, `OCR Text`, `Compress PDF`, `PDF Reader`, `Convert PDF`).
   - Smart Folders (`Invoice`, `Certificate`, `Work`, `General`) and Recent Documents list with full context menu actions.

2. **Multi-Page Document Scanner**:
   - Live CameraX viewfinder with flash toggle, scan mode selector (`Whiteboard`, `Form`, `Document`, `Business Card`), gallery multi-image import, and instant bilingual demo page capture.
   - Automatic document edge detection (Sobel gradient & luminance contrast analysis) with interactive 4-corner manual perspective crop handles and 90° rotation.
   - 6 Real-Time Document Filters: `Original`, `Auto Enhance`, `Document`, `B&W Crisp`, `Grayscale`, and `Vivid Color`.
   - Multi-page reordering, deletion, and direct export to PDF.

3. **Image to PDF Converter**:
   - Supports `JPG`, `JPEG`, `PNG`, and `WEBP`.
   - Multi-image selection, ordering, individual rotation, Page Size (`A4`, `US Letter`, `Original`), Orientation (`Portrait` / `Landscape`), Margins (`None`, `Small`, `Normal`, `Large`), and Image Quality (`Low`, `Medium`, `High`, `Maximum`).

4. **Merge PDF**:
   - Select multiple PDFs from the DocuScan Library or Android Storage Access Framework (`OpenMultipleDocuments`), inspect page counts and sizes, reorder files, preview files, and combine them into a unified PDF with real page-by-page progress.

5. **Split PDF**:
   - Preview rendered pages and split by:
     - All pages individually
     - Custom page ranges (e.g., `1-2, 3-4`)
     - Extract selected pages (e.g., `1, 3, 4`)
     - Split every `N` pages
   - Includes strict page range validation and immediate access to generated files.

6. **On-Device OCR Text Extraction (English & Hindi)**:
   - Powered by Google ML Kit Text Recognition (`com.google.mlkit:text-recognition` and `com.google.mlkit:text-recognition-devanagari`).
   - Extracts text from scanned documents, gallery images, or PDF pages (automatically rendered via `PdfRenderer`).
   - Editable extracted text editor with `Copy`, `Share`, `Save as TXT`, and `Export PDF`.

7. **Real PDF Compression**:
   - Three compression modes (`Low Compression`, `Recommended Compression`, `High Compression`) using real bitmap downsampling and JPEG stream optimization.
   - Displays original size, compressed size, and percentage saved (and clearly informs the user if a file is already maximally compact).

8. **Native PDF Reader**:
   - Smooth multi-page rendering via `PdfRenderer`, pinch-to-zoom (`100%`–`300%`), page jump slider, full-screen immersive mode, on-device OCR text search across pages, share, save to device folder, rename, delete, and open with external applications.

9. **Document Manager, Operation History & Settings**:
   - Room SQLite metadata & operation history storage, category & folder filtering, 4 sorting modes (`Date Modified`, `Name`, `File Size`, `File Type`), Light/Dark/System themes with animated color transitions, and temporary cache cleanup.

---

## Building the Android APK & AAB

### 1. Build Debug / Release APK via Gradle
```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```
The generated APK outputs are located in:
- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release.apk`

### 2. Build Android App Bundle (AAB) via Gradle
```bash
./gradlew :app:bundleRelease
```
The generated AAB output is located in:
- `app/build/outputs/bundle/release/app-release.aab`

### 3. Run Unit & Robolectric Tests
```bash
./gradlew :app:testDebugUnitTest
```
