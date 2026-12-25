# Advanced Mathematics Suite &amp; Floating Syllabus Watcher

Added in **InkFlow v2026.12.25**. Open any tool from the **Insert** menu in the top canvas toolbar.

## 1. Paper Templates for Mathematics

| Template | Purpose |
| --- | --- |
| **Math Grid (`GRID`)** | Replaced with crisp uniform square grid lines (no distracting heavy 5th-line borders), matching classic graph notebook paper. |
| **Coordinate Graph (`COORDINATE_GRAPH`)** | Uniform unit grid with bold **X** and **Y** axes, directional arrowheads, axis labels, tick marks, and unit numbering across both A4 and Infinite sheets. Ordinal `6` preserves 100% compatibility with all existing `.inkpage` v1–v4 files. |

Both templates render identically in the **Android app** (`PaperBackgroundRenderer.kt`) and the **Web / Tauri Reader** (`web-viewer/src/ink/renderA4Page.ts`).

## 2. Sharp Right-Angled Hold-to-Snap Shapes (Moto Notes Parity)

- Removed `RoundedRectangle` from automatic hold-to-snap SDF classification so hand-drawn squares, rectangles, and tilted quadrilaterals always snap to crisp **90° polygons** (leaving `RoundedRectangle` available strictly via explicit selection in the Shapes dialog).
- Upgraded `ShapeRecognizer.createStrokesForShape()` (`v2026.12.26`) to emit **one independent strictly collinear straight-segment `Stroke` per polygon edge** (`addStraightEdgeStroke` / `addPolygonEdgeStrokes`) for `Square`, `Rectangle`, `Parallelogram`, `Triangle`, `Diamond`, `Pentagon`, `Hexagon`, `Star`, `Polyline`, arrowheads, and UML/DSA boxes. Because every corner is formed by meeting endpoints with zero interior bends, AndroidX Ink cannot round corners or bow edges.
- Added centroid-aligned orthonormal fitting for tilted squares/rectangles and exact quadrilateral preservation for non-parallel trapezoids.
- Increased `Circle` and `Ellipse` sampling to `64` uniform-interval points for silkier closed curves.

## 3. Floating Mathematical Instruments (`MathGeometryToolsOverlay.kt`)

- **Ruler**: Metric cm/mm markings, `0°/30°/45°/60°/90°` angle snapping, scale slider (`0.6×–1.8×`), rotate button, drag anywhere, and one-tap **Stamp Line**.
- **Protractor**: Switchable **180° / 360°** dial, `5°`/`10°`/`30°` ticks, adjustable angle ray (`θ`), scale/rotate/drag, and **Stamp ∠**.
- **Set Square**: Toggleable **45°** and **30°–60°** drafting triangle with right-angle square mark, scale/rotate/drag, and **Stamp Δ**.
- **Compass**: Adjustable radius &amp; sweep arc (`30°–360°`), scale/drag, and **Stamp Arc / Circle**.

## 4. Built-In Floating Scientific Calculator (`ScientificCalculatorOverlay.kt`)

Draggable, resizable (corner handle + `S`/`M`/`L` presets), minimizable (collapses to a compact floating pill), with Light/Dark theme parity and one-tap **Paste** onto your note page as a text box.

- **Calc Tab**: Recursive-descent evaluator supporting `+ − × ÷ ^ %`, implicit multiplication (`2pi`, `3(4+5)`), `DEG`/`RAD`/`GRAD`, trig/inverse/hyperbolic trig, `ln`/`log`/`log₂`, `√`/`∛`, `n!`, `nCr`, `nPr`, `gcd`, `lcm`, `π`, `e`, `φ`, `Ans`, `M+/M-/MR/MC`, and scrollable history.
- **Solver Tab**: Quadratic equations (`ax² + bx + c = 0`, including complex conjugate roots) and `2×2` linear systems via Gaussian elimination.
- **Matrix Tab**: `2×2` determinant `det(A)`, inverse `A⁻¹`, and transpose `Aᵀ`.
- **Calculus (`d/dx & ∫`) Tab**: 5-point central-difference numerical derivative `f'(x₀)` and composite Simpson's rule definite integral `∫ₐᵇ f(x) dx` (`n = 200`).
- **Stats / Base Tab**: Count, sum, mean, median, variance, std dev, min/max + `DEC → HEX / BIN / OCT` converter.

## 5. Floating Syllabus Watcher (`FloatingSyllabusWatcher.kt` + `SyllabusWatcherModels.kt`)

Stays pinned over your canvas so you never have to leave Page 22 just to check what's next on Page 1.

- **PageLoft Page Physics & Smooth Page Curl (`v2026.12.26`)**: Ports PageLoft's exact `drawPageCurl` geometry & gesture physics (`75%` drag span, `38%` commit threshold, `900 px/s` flick commit, fold-edge vertical tilt, dual cast drop shadows, warm underside paper flap, cylindrical bend highlight, `DecelerateInterpolator(1.5f)` easing, and pre-cached adjacent page bitmaps) for both finger drags and `<` / `>` button turns.
- **Built-In Highlighting**: Toggle **Curl / Highlight** to draw translucent `BlendMode.Multiply` highlights directly onto PDF and image syllabus pages (5 colors, `S`/`M`/`L` widths, Undo, Clear Page) using normalized `[0..1]` page coordinates that zoom, pan, resize, and curl locked to the paper. Text/Markdown checklists also support per-topic highlight markers.
- **Per-Notebook Isolation**: Each notebook persists its own syllabus files, last-viewed syllabus page (`lastPage_<id>`), freehand highlights (`highlights.dat`), text highlights (`text_highlights.dat`), and completed checkboxes under `filesDir/syllabus/<safeNotebookId>/`.
- **Replace / Remove Confirmation**: Changing source (`PDF`, `Img`, `Text`, `.txt`/`.md`), removing the syllabus, or clearing page highlights shows a confirmation dialog listing exact saved highlight / topic / checkbox counts before deleting anything.
- **Customizable**: Draggable header, bottom-right resize grip + `S`/`M`/`L` presets, always-visible opacity slider (`0.45–1.0`), minimize-to-pill toggle, double-tap / 2-finger pinch zoom with clamped pan, and one-tap **P.1** jump.

## 6. Study Hub, Light Mode & Double-Back Safety

- **Recent Notebooks (`1–20`, default `1`)**: Replaced the unbounded `All Notebooks` grid at the bottom of the Study Hub with a clean customizable `Recent` section (inline `− / +` stepper + `Show All` toggle + slider in Settings).
- **Light / Dark Mode Everywhere**: Added a prominent Light/Dark chip directly in the Study Hub utility bar and made `SettingsDialog` adapt natively to both themes.
- **Safe Double-Back Hierarchy**:
  - Closes top-most floating tool / modal first.
  - Double-back inside a Canvas page returns to **Library Hub** instead of exiting the app.
  - Double-back at the root **Library Hub** exits InkFlow safely.
