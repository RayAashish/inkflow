# Changelog

All notable changes to **InkFlow** are documented here.

## [2026.12.30.1] — Graph Lock Isolation, Disclaimer Dialog & Performance Guard Tests

### Fixed
- **Coordinate Graph Lock Bleeding Across Other Pages (`DryInkCanvasView.kt`, `InkCanvasView.kt`)**: `loadPage()` previously called `dryInkView.setPaperTemplate(page.metadata.template)` which hit the single-page `COORDINATE_GRAPH` lock when navigating away from a graph page, causing every subsequent page in the app to render as a Coordinate Graph. Added `bypassLock = true` strictly for `loadPage()` so every page always renders its own true saved template.
- **Adding New Pages from a Locked Graph Page (`InkCanvasScreen.kt`)**: Quick `+ Page`, `+ Continue`, and `+ Current` now default to **Math Grid (`GRID`)** when currently viewing a locked `COORDINATE_GRAPH` page so users are never stuck creating locked graph pages.
- **Zero Per-Frame Paint Allocations in `PaperBackgroundRenderer.kt`**: Hoisted `polarLabelPaintLight/Dark` and `coord*PaintLight/Dark` to reusable `lazy` fields for stable frame pacing across all future updates.

### Added
- **Permanent Lock Disclaimer Dialog (`InkCanvasScreen.kt`)**: Selecting `Coordinate Graph (X–Y)` from the top-bar template menu or `+ Page` dropdown now shows a clear warning dialog explaining that the page cannot be reverted once locked (protecting against accidental taps while keeping all other pages freely editable).
- **Automated Architectural Guard (`RenderingAndPerformanceGuardTest.kt`)**: Enforces in CI that `CanvasStrokeRenderer` and double `LAYER_TYPE_HARDWARE` never sneak back into `DryInkCanvasView`/`PageExporter`, `loadPage()` always passes `bypassLock = true`, and `handoffDebounceTimeMs` stays `≤ 350ms`.

## [2026.12.30] — Android 17 Stroke Fix, Latency Recovery, 8 New Grids & Graph Lock

### Fixed
- **Android 17 "Zingled" / White Wedge Triangle Rendering Bug (`DryInkCanvasView.kt`, `PageExporter.kt`)**: Replaced all `androidx.ink:ink-rendering:1.0.0` `CanvasStrokeRenderer.draw()` calls (which tessellate filled triangle meshes prone to floating-point/winding glitches across loops on Android 17 HWUI/Skia) with a cached hardware-accelerated Skia **`Paint.Style.STROKE`** quadratic-midpoint Bézier `Path` engine (`Cap.ROUND`/`Cap.BUTT`, `Join.ROUND`, round dots for single-tap inputs). Fixes both **existing saved notes** and **new notes** permanently across future Android updates.
- **Latency & Stutter Recovery (`DryInkCanvasView.kt`, `InkCanvasView.kt`)**: Removed redundant `setLayerType(LAYER_TYPE_HARDWARE, null)` stacked on top of `RenderNode("DryInkStaticScene")`, eliminated per-frame JNI `stroke.copy()` allocations via `resolveStrokeColorForTheme()`, raised tail stroke buffer (`36 → 64`), and tightened wet-ink handoff debounce (`550ms → 280ms`) for crisp near-zero front-buffered writing.

### Added
- **8 New Paper Templates (`PaperTemplate.kt`, `PaperBackgroundRenderer.kt`, `renderA4Page.ts`)**: `Isometric Grid`, `Engineering Graph`, `Polar Grid (r, θ)`, `Wide Ruled`, `Legal Margin`, `Music Staff`, `Two-Column Notes`, and `French Seyès Grid` (ordinals `7–14`, backwards-compatible with all existing `.inkpage` files) on both A4/Infinite Android canvases and the Web Reader.
- **`COORDINATE_GRAPH` Page Lock**: Once a page is set to `Coordinate Graph (X–Y)`, switching to any other template is blocked in `PaperTemplate`, `DocumentManager`, `DryInkCanvasView`, and the canvas top-bar menu (amber lock icon + note) so plotted math work keeps its axis meaning.
- [docs/ANDROID_17_FIX_AND_TEMPLATES.md](docs/ANDROID_17_FIX_AND_TEMPLATES.md) and `PaperTemplateLockTest`.

## [2026.12.26] — Razor-Sharp Straight-Edge Shapes & PageLoft Syllabus Watcher

### Added
- **PageLoft Page Physics & Smooth Page Curl in Syllabus Watcher (`FloatingSyllabusWatcher.kt`, `SyllabusWatcherModels.kt`)**: Interactive horizontal page-curl drag, fold tilt, dual cast drop shadows, warm underside paper flap, crease specular highlight, flick velocity commit (`0.38` / `900 px/s`), `DecelerateInterpolator(1.5f)` easing, pre-cached neighbor page bitmaps, and smooth animated `<` / `>` page turns.
- **Per-Notebook Syllabus Highlighting**: Toggleable **Curl / Highlight** mode with 5 translucent `BlendMode.Multiply` highlight colors, `S`/`M`/`L` widths, Undo, and Clear Page. Highlights use normalized `[0..1]` page coordinates persisted per notebook in `highlights.dat` (and per-topic highlight markers in `text_highlights.dat` for checklists), plus per-notebook `lastPage_<id>` recall.
- **Syllabus Replace / Remove Safety Confirmations**: Confirming before removing or replacing an existing syllabus (`PDF`, `Img`, `Text`, `.txt`/`.md`) or clearing page highlights displays exact counts of saved highlights, highlighted pages, and checked topics.
- **Unit Tests**: Added `SyllabusWatcherModelsTest` (curl physics, fit rect/pan clamping, highlight & text-highlight round-trip codecs, confirmation copy) and Moto-parity polygon straightness / `90°` perpendicularity / tilted-shape tests in `ShapeAndLassoTest`.

### Fixed
- **Razor-Sharp Hold-to-Snap Shapes (`ShapeRecognizer.kt`)**: Split `Square`, `Rectangle`, `Parallelogram`, `Triangle`, `Diamond`, `Pentagon`, `Hexagon`, `Star`, `Polyline`, arrowheads, and UML/DSA boxes into independent strictly collinear straight-segment `Stroke`s (one per edge) with uniform `pressure = 0.6f` and `dtMillis = 8L`. Eliminates AndroidX Ink interior-bend corner rounding and edge bowing completely — matching native Moto Notes crisp straight edges and right-angled corners.
- **Unified Syllabus Gesture Arbiter & Always-Visible Opacity**: Consolidated 2-finger pinch-zoom, zoomed pan, and 1-finger page curl into a single pointer arbiter to prevent gesture conflicts, and kept the Opacity slider (`0.45–1.0`) visible even on multi-page PDFs.

## [2026.12.25] — Advanced Math Suite, Floating Syllabus Watcher, Sharp Shapes & Recent Hub

### Added
- **Coordinate Graph Paper (`COORDINATE_GRAPH`)**: Uniform grid with bold X & Y axes, directional arrowheads, axis labels, ticks, and unit numbers (ordinal `6`, backwards-compatible with v1–v4 `.inkpage` files) on both Android and Web Reader.
- **Floating Mathematical Instruments (`MathGeometryToolsOverlay.kt`)**: Scalable, rotatable, draggable Ruler (cm/mm ticks, angle snap, Stamp Line), Protractor (`180°`/`360°`, adjustable angle ray, Stamp ∠), Set Square (`45°` / `30°–60°`, Stamp Δ), and Compass (adjustable radius & sweep arc, Stamp Circle/Arc).
- **Built-In Floating Scientific Calculator (`ScientificCalculatorOverlay.kt` + `ScientificExpressionEvaluator.kt`)**: Draggable, resizable (`S`/`M`/`L` + corner grip), minimizable with 5 tabs (`Calc`, `Solver`, `Matrix`, `d/dx & ∫`, `Stats/Base`), `DEG`/`RAD`/`GRAD`, memory, history, Copy, and Paste-to-Page.
- **Floating Syllabus Watcher (`FloatingSyllabusWatcher.kt`)**: Draggable, resizable, minimizable, opacity-adjustable reference window supporting **PDF**, **multi-image**, **interactive checkable `.txt`/`.md`/pasted syllabus checklists**, and quick jump to Page 1 — persisted per notebook.
- **Customizable Study Hub `Recent` Section (`1–20`, default `1`)** replacing the unbounded `All Notebooks` list, plus inline `− / +` stepper, `Show All` toggle, and Settings slider.
- **Light Mode Access in Study Hub & Adaptive Settings**: Prominent Light/Dark toggle chip right on the Study Hub utility bar and true Light/Dark color theming in `SettingsDialog`.
- **Safe Double-Back Navigation**: Double-back inside a Canvas page now returns to the **Library Hub** instead of exiting the app; double-back at the root Library Hub exits cleanly.
- [docs/MATH_AND_SYLLABUS_TOOLS.md](docs/MATH_AND_SYLLABUS_TOOLS.md) documenting all new math, syllabus, shape, and navigation tools.

### Fixed
- **Crisp Squarish Hold-to-Snap Shapes (`ShapeRecognizer.kt`)**: Removed `RoundedRectangle` from automatic hold-to-snap selection and added tight collinear vertex anchor points inside `generatePolygonPoints()` so rectangles, squares, and tilted quadrilaterals render with razor-sharp 90° corners instead of curvy/rounded edges.
- **Uniform Math Grid (`PaperBackgroundRenderer.kt` & `renderA4Page.ts`)**: Replaced the Math Grid template with uniform clean square lines matching classic graph paper.
- **Study Hub Tablet Header**: Tightened header title max width (`260dp`) so the `New Notebook` CTA button stays unclipped on tablets.

## [2026.12.22.1] — Standalone Repository & Full 5&quot;–14&quot; Responsive Overhaul

### Added
- Standalone `RayAashish/inkflow` repository extracted cleanly from `creativity-with-ai` with dedicated CI/CD covering Android unit tests, Cloudflare `$0.00` guard tests, Web Reader tests/build, and automatic GitHub Release APK publishing.
- [docs/RESPONSIVE_DESIGN.md](docs/RESPONSIVE_DESIGN.md) documenting exact breakpoints and layout rules across 5&quot; phones, foldables, and 14&quot; tablets.
- Responsive mobile media queries in `web-viewer/src/styles.css` (wrapped Study Hub header, 2-column folder tiles, 1-column book cards, compact Index margin, narrower floating reader bars).

### Fixed
- **Critical Phone Header Collapse (`LibraryHubScreen.kt`)**: Replaced the `Row { weight(1f) + horizontalScroll }` header that allowed the action pill row to squeeze the title block to `0dp` (wrapping vertically to fill 100% of phone screens). Compact screens (`< 720dp`) now render a clean 2-row frosted header, and wide tablets (`≥ 720dp`) enforce a `190dp–340dp` title width bound.
- **Breadcrumb & Utility Overflow (`LibraryHubScreen.kt`)**: Stacked breadcrumb trail and utility chips (`Drive`, `Local`, `Import`, `Trash`, `Prefs`) on phones (`< 680dp`).
- **Inside-Notebook & Folder Hero Cards (`LibraryHubScreen.kt`)**: Converted unwrapped button rows into `FlowRow` so action buttons (`Book Index`, `Export PDF`, `PDF → Pages`, `Photos → Pages`, `New Note / Problem`) wrap gracefully without clipping titles.
- **Section Headers & Notebook Cards (`LibraryHubScreen.kt`)**: Added `weight(1f)` to left title columns, scrollable card icon strips, and flexible folder badges so nothing overflows off narrow screens.
- **Book Index on Phones (`NotebookIndexPage.kt`)**: Switched from rigid `aspectRatio(2100f/2970f)` to full-bleed responsive sheets below `500dp`, tightened gutter/margin rules (`50dp` phone / `76dp` tablet), and wrapped header/filter bars via `FlowRow`.
- **Overflowing Dialogs & Drawer**: Replaced hardcoded `.width(480–620.dp)` in `SettingsDialog`, `QuickSwitcherDialog`, `EditProblemDialog`, `IconPickerDialog`, `ExportDialog`, `LibrarySidebarDrawer`, and `InkCanvasScreen` popovers with responsive `fillMaxWidth()` + `widthIn(max = ...)` and `usePlatformDefaultWidth = false`.

## [2026.12.22] — Live Cloud Sync, PDF/Photo Page Import & Read-Only Web Reader
- Deployed `$0.00`-guarded Cloudflare Worker (`D1` + private `R2` + Durable Object WebSocket Hibernation) with live delta sync and SHA-256 deduplication.
- Added multi-page external PDF and multi-photo direct-to-page import (`CanvasImage.TYPE_PAGE_BACKGROUND`).
- Built and launched Tauri v2-ready Read-Only Web Reader (`https://inkflow-reader.vercel.app`) with Google Sign-In, live WebSocket deltas, and `.inkpage` v4 support.

## [2026.12.08] — Liquid-Glass Studio, Pencil & Performance Fixes
- Fixed Book Index toolbar collisions, highlighter latency, and instant 4-pass Neon glow handoff.
- Added `CanvasTool.PENCIL` with graphite texture (`2H`/`HB`/`2B`/`6B`), custom eraser icon, Liquid-Glass Study Hub redesign, and new InkFlow ribbon-nib logo.
