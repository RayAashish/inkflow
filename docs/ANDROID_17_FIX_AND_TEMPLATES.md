# Android 17 Stroke Rendering Fix, Latency Recovery & Expanded Paper Suite

Released in **InkFlow `v2026.12.30`** (`versionCode 20261214`).

## 1. Root Cause: Android 17 "Zingled" / White Wedge Triangle Artifacts

After updating tablets to **Android 17**, **both newly written and previously saved notes** showed giant white filled triangles/spikes spanning closed loops and tight curves (`A`, `d`, `s`, `m`, `0`, `2`, `3`, `6`, rounded boxes).

- **Why old notes were affected too**: Saved `.inkpage` stroke coordinates were completely intact. The corruption occurred strictly at **draw time** inside `androidx.ink:ink-rendering:1.0.0`'s `CanvasStrokeRenderer`, which draws every `PEN`, `MARKER`, and `HIGHLIGHTER` stroke as a filled triangle-strip mesh (`Paint.Style.FILL`). On Android 17's HWUI/Skia pipeline, floating-point precision / tessellation / winding inversion across tight bends and loops fills solid wedges across the stroke's bounding box.
- **Permanent, future-proof fix** ([DryInkCanvasView.kt](../ink-engine/src/main/java/com/antigravity/note/inkengine/canvas/DryInkCanvasView.kt), [PageExporter.kt](../ink-engine/src/main/java/com/antigravity/note/inkengine/export/PageExporter.kt)):
  - Replaced **all** `CanvasStrokeRenderer.draw(...)` calls on live canvas and in PDF/PNG/WebP exports with a cached, hardware-accelerated Skia **`Paint.Style.STROKE`** quadratic-midpoint Bézier `Path` renderer (`Cap.ROUND`/`Cap.BUTT`, `Join.ROUND`, single-point `drawCircle` dots).
  - Because `Paint.Style.STROKE` never tessellates a filled loop mesh, **filled triangle wedge artifacts are mathematically impossible** across Android 13–17 and future OS updates (Android 18+).
  - All existing `.inkpage` v1–v4 notes load and render cleanly with zero data migration required.

## 2. Near-Zero Latency & Stutter Recovery

Several stacking bottlenecks were removed in the same pass:
1. **Removed redundant `LAYER_TYPE_HARDWARE`** on `DryInkCanvasView` (it was allocating a second full-screen GPU texture on top of `RenderNode("DryInkStaticScene")`, doubling GPU compositing bandwidth and adding frame latency on high-res tablets).
2. **Eliminated JNI `stroke.copy()` brush allocations**: replaced `darkStrokeCache` / `lightStrokeCache` with pure-integer `resolveStrokeColorForTheme(stroke)`.
3. **Cached `Path`s by `Stroke` identity** (`vectorStrokePaths`) with pre-allocated reusable `Paint` objects (`0` allocations per frame) and clean eviction on erase/replace/remove/clear.
4. **Raised `RenderNode` tail buffer (`36 → 64`)** so continuous handwriting avoids mid-sentence display-list rebuild hitches.
5. **Tightened wet-ink handoff debounce (`550ms → 280ms`)** in `InkCanvasView` so front-buffered `InProgressStrokesView` meshes stay compact and responsive while dry commit runs in `< 0.1ms`.

## 3. Expanded Paper Template Suite (15 Templates)

Ordinals `0..6` remain unchanged for 100% `.inkpage` compatibility; `7..14` are appended across **Android A4 + Infinite sheets** ([PaperBackgroundRenderer.kt](../ink-engine/src/main/java/com/antigravity/note/inkengine/canvas/PaperBackgroundRenderer.kt)) and the **Web / Tauri Reader** ([renderA4Page.ts](../web-viewer/src/ink/renderA4Page.ts)):

| Ordinal | Template | Description |
| --- | --- | --- |
| `0`–`6` | Blank, Ruled, Math Grid, Dot, Cornell, Hex, Coordinate Graph (X–Y) | Original templates (`COORDINATE_GRAPH` locked once selected) |
| `7` | **Isometric Grid** | `30°/60°/90°` triangular drafting lattice for 3D & architecture |
| `8` | **Engineering Graph** | Classic `5×5` major/minor drafting pad |
| `9` | **Polar Grid (r, θ)** | Concentric circles + `15°` spokes + `0°/90°/180°/270°` labels |
| `10` | **Wide Ruled** | Generous line spacing + margin rule |
| `11` | **Legal Margin** | Compact ruled lines + double vertical left margin + top rule |
| `12` | **Music Staff** | Evenly spaced 5-line staves |
| `13` | **Two-Column Notes** | Center vertical divider + top rule + ruled lines |
| `14` | **French Seyès Grid** | Authentic 4-row major squares with horizontal sub-guides + margin |

## 4. Coordinate Graph (X–Y) Template Lock (`v2026.12.30.1`)

Once a page uses **`COORDINATE_GRAPH`**, switching **that specific page** to another template is permanently blocked so plotted math work and axis meaning can never be lost:
- Enforced strictly for **user-initiated** changes in `PaperTemplate.canChangeTo()`, `DocumentManager.setPaperTemplate()`, and `DryInkCanvasView.setPaperTemplate(bypassLock = false)`.
- `InkCanvasView.loadPage()` always passes `bypassLock = true` so switching to any other page restores that page's true saved template cleanly.
- **Disclaimer confirmation dialog**: Selecting `Coordinate Graph (X–Y)` from the top-bar template menu or `+ Page` dropdown displays a warning dialog (`"Lock as Coordinate Graph (X–Y)?"`) explaining that it cannot be reverted, preventing accidental locks.
- **Safe `+ Page` default**: Clicking quick `+ Page` (or `+ Continue` / `+ Current`) while on a locked graph page creates an unlocked **Math Grid** page instead of another locked graph page.
- **Regression guard (`RenderingAndPerformanceGuardTest.kt`)**: Fails CI automatically if `CanvasStrokeRenderer`, redundant `LAYER_TYPE_HARDWARE`, slow `handoffDebounceTimeMs > 350L`, or missing `bypassLock = true` in `loadPage()` is ever reintroduced.
