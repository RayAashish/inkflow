# Responsive Design Guide (5&quot; Phone → 14&quot; Tablet)

InkFlow supports Android phones, foldables, compact tablets, and large 14&quot; stylus tablets (`minSdk 33`, portrait &amp; landscape) from a single adaptive codebase.

## Root Cause of the Original Phone Header Bug

In the previous `LibraryHubScreen.kt`, the top header placed a `weight(1f)` title `Row` next to an unbounded `horizontalScroll()` action pills `Row`:

```kotlin
// BAD: unweighted horizontalScroll sibling claims 100% width on narrow phones,
// starving weight(1f) to 0dp so text wraps 1 letter per line across the whole screen.
Row(Modifier.fillMaxWidth()) {
    Row(Modifier.weight(1f)) { /* Logo + Title */ }
    Row(Modifier.horizontalScroll(rememberScrollState())) { /* 5 pills */ }
}
```

On a 360dp phone, Compose measured the unweighted `horizontalScroll` row first, leaving `0dp` for the logo/title block and expanding the header vertically over the entire viewport.

## Responsive Rules Enforced

1. **Never place an unbounded `horizontalScroll` sibling next to a `weight(1f)` text block in the same `Row`.**
   - Always use `BoxWithConstraints` to stack into 2 rows below `720dp`, or give the title `widthIn(min = 190.dp, max = 340.dp)` and put the scroll strip inside `Box(Modifier.weight(1f))`.
2. **Adaptive Breakpoints (`LibraryHubScreen.kt`)**:
   - `< 420dp` (5&quot;–6.5&quot; phones): 2-column square folders (`140dp` min cell), 1-column full-width notebooks, `12dp` outer padding, 2-row header, stacked breadcrumbs &amp; utilities.
   - `420dp–599dp` (large phones / split view): 2–3 column grid (`158dp` min cell), 2-row header, stacked breadcrumbs &amp; utilities.
   - `600dp–719dp` (mini tablets / foldables): 2-row header, inline breadcrumbs &amp; utilities.
   - `720dp–999dp` (10&quot;–11&quot; tablets): Single-row header, inline controls, `20dp` padding.
   - `≥ 1000dp` (12&quot;–14&quot; tablets): Single-row header, `28dp` padding, `176dp` min cells.
3. **Hero &amp; Section Headers**:
   - Multi-button banners (inside-notebook &amp; inside-folder) use `FlowRow` so buttons wrap cleanly without crushing titles.
   - Section headers (`Study Folders`, `Subtopics`, `All Notebooks`) give their left title `Column` `Modifier.weight(1f)` + `8dp` gap before the right CTA/chip.
4. **Book Index (`NotebookIndexPage.kt`)**:
   - `< 500dp`: Full-bleed sheet with `50dp` margin rule, `36dp` page-number gutter, `FlowRow` header &amp; filter controls.
   - `≥ 500dp`: Centered physical ISO A4 sheet (`2100 / 2970`, capped at `840dp` wide) with `76dp` margin rule.
5. **Dialogs, Drawers &amp; Popovers**:
   - All dialogs use `DialogProperties(usePlatformDefaultWidth = false)` + `fillMaxWidth()` + `padding(horizontal = 14.dp)` + `widthIn(max = ...)`.
   - `LibrarySidebarDrawer` uses `fillMaxWidth(0.88f).widthIn(max = 380.dp)`.
   - Canvas `DropdownMenu` popovers (`Laser`, `ColorPicker`, `LassoColorPicker`) clamp via `widthIn(max = ...)`.
6. **Web / Tauri Reader (`web-viewer/src/styles.css`)**:
   - Breakpoint at `720px` wraps header rows, expands search to full width, switches notebooks to 1 column &amp; folders to 2 columns, narrows Index gutter to `48px`, and tightens floating reader bars.

## QA Checklist for UI Changes

- [ ] `360×780` portrait (5&quot;–6.1&quot; phone) — Study Hub, inside folder, inside notebook, Book Index, Canvas toolbars, Settings dialog
- [ ] `412×915` portrait (6.7&quot; phone) — verify no horizontal clipping or vertical text wrapping
- [ ] `768×1024` portrait (mini/portrait tablet) — verify single-row header and balanced A4 Index
- [ ] `1280×800` / `1440×900` landscape (11&quot;–14&quot; tablet) — verify generous margins, multi-column grid, and A4 sheet framing
