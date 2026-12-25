# Advanced Mathematics Suite &amp; Floating Syllabus Watcher

Added in **InkFlow v2026.12.25**. Open any tool from the **Insert** menu in the top canvas toolbar.

## 1. Paper Templates for Mathematics

| Template | Purpose |
| --- | --- |
| **Math Grid (`GRID`)** | Replaced with crisp uniform square grid lines (no distracting heavy 5th-line borders), matching classic graph notebook paper. |
| **Coordinate Graph (`COORDINATE_GRAPH`)** | Uniform unit grid with bold **X** and **Y** axes, directional arrowheads, axis labels, tick marks, and unit numbering across both A4 and Infinite sheets. Ordinal `6` preserves 100% compatibility with all existing `.inkpage` v1–v4 files. |

Both templates render identically in the **Android app** (`PaperBackgroundRenderer.kt`) and the **Web / Tauri Reader** (`web-viewer/src/ink/renderA4Page.ts`).

## 2. Sharp Squarish Hold-to-Snap Shapes

- Removed `RoundedRectangle` from automatic hold-to-snap SDF classification so hand-drawn squares, rectangles, and tilted quadrilaterals always snap to crisp **90° polygons** (leaving `RoundedRectangle` available strictly via explicit selection in the Shapes dialog).
- Upgraded `generatePolygonPoints()` to place tight collinear corner anchor points (`2.2px` before/after each vertex) so AndroidX Ink stroke smoothing preserves sharp architectural corners with zero rounding.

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

## 5. Floating Syllabus Watcher (`FloatingSyllabusWatcher.kt`)

Stays pinned over your canvas so you never have to leave Page 22 just to check what's next on Page 1.

- **Customizable**: Draggable header, bottom-right resize grip + `S`/`M`/`L` presets, opacity slider (`0.55–1.0`), and minimize-to-pill toggle.
- **Per-notebook persistence**: Stored locally under `filesDir/syllabus/<notebookId>/`.
- **Multi-format support**:
  - **PDF**: Multi-page rendering via `PdfRenderer` with pinch-zoom &amp; pan.
  - **Images**: Multi-photo import (`OpenMultipleDocuments`) with `< 1/N >` paging &amp; pinch-zoom.
  - **Text / Markdown Checklist**: Import `.txt`/`.md` or paste topics directly, with interactive checkboxes and completion progress bar.
  - **Notebook Page 1 Shortcut**: One-tap jump to the notebook's first page.

## 6. Study Hub, Light Mode & Double-Back Safety

- **Recent Notebooks (`1–20`, default `1`)**: Replaced the unbounded `All Notebooks` grid at the bottom of the Study Hub with a clean customizable `Recent` section (inline `− / +` stepper + `Show All` toggle + slider in Settings).
- **Light / Dark Mode Everywhere**: Added a prominent Light/Dark chip directly in the Study Hub utility bar and made `SettingsDialog` adapt natively to both themes.
- **Safe Double-Back Hierarchy**:
  - Closes top-most floating tool / modal first.
  - Double-back inside a Canvas page returns to **Library Hub** instead of exiting the app.
  - Double-back at the root **Library Hub** exits InkFlow safely.
