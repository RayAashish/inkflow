/**
 * Pure viewport physics & smart A4-vs-Infinite classification module.
 * Shared by both Scroll and Page reading modes (and unit-tested in Node).
 */

import type { ParsedInkPage } from "../types/models";

export const A4_WIDTH = 2100;
export const A4_HEIGHT = 2970;
const A4_OVERFLOW_TOLERANCE = 120;
const INFINITE_PADDING = 260;

export interface ContentBounds {
  minX: number;
  minY: number;
  maxX: number;
  maxY: number;
}

export interface PageGeometry {
  minX: number;
  minY: number;
  width: number;
  height: number;
  isInfinite: boolean;
  contentBounds: ContentBounds | null;
}

export function extractContentBounds(page: ParsedInkPage): ContentBounds | null {
  let minX = Infinity;
  let minY = Infinity;
  let maxX = -Infinity;
  let maxY = -Infinity;

  const include = (x: number, y: number) => {
    if (!Number.isFinite(x) || !Number.isFinite(y)) return;
    if (x < minX) minX = x;
    if (y < minY) minY = y;
    if (x > maxX) maxX = x;
    if (y > maxY) maxY = y;
  };

  for (const s of page.strokes) {
    for (const pt of s.points) {
      include(pt.x, pt.y);
    }
  }
  for (const img of page.images) {
    include(img.x, img.y);
    include(img.x + img.width, img.y + img.height);
  }
  for (const tb of page.textBoxes) {
    include(tb.x, tb.y);
    include(tb.x + tb.width, tb.y + tb.height);
  }

  if (!Number.isFinite(minX)) return null;
  return { minX, minY, maxX, maxY };
}

/**
 * Classifies whether a page should behave as a fixed PDF-clamped A4 sheet
 * or an unclamped free-roam Infinite canvas based on BOTH notebook layout mode
 * and actual ink/image/textbox extents.
 */
export function classifyPageGeometry(
  page: ParsedInkPage,
  notebookLayoutMode: string
): PageGeometry {
  const contentBounds = extractContentBounds(page);

  const spillsOutsideA4 =
    contentBounds !== null &&
    (contentBounds.minX < -A4_OVERFLOW_TOLERANCE ||
      contentBounds.minY < -A4_OVERFLOW_TOLERANCE ||
      contentBounds.maxX > A4_WIDTH + A4_OVERFLOW_TOLERANCE ||
      contentBounds.maxY > A4_HEIGHT + A4_OVERFLOW_TOLERANCE);

  const isInfinite =
    notebookLayoutMode === "INFINITE" ||
    (notebookLayoutMode === "BOOK_INFINITE" && spillsOutsideA4) ||
    spillsOutsideA4;

  if (!isInfinite) {
    return {
      minX: 0,
      minY: 0,
      width: A4_WIDTH,
      height: A4_HEIGHT,
      isInfinite: false,
      contentBounds,
    };
  }

  let minX = 0;
  let minY = 0;
  let maxX = A4_WIDTH;
  let maxY = A4_HEIGHT;
  if (contentBounds) {
    minX = Math.min(0, contentBounds.minX - INFINITE_PADDING);
    minY = Math.min(0, contentBounds.minY - INFINITE_PADDING);
    maxX = Math.max(A4_WIDTH, contentBounds.maxX + INFINITE_PADDING);
    maxY = Math.max(A4_HEIGHT, contentBounds.maxY + INFINITE_PADDING);
  }

  // Keep canvas surface within safe GPU memory limits
  const width = Math.min(10000, Math.max(A4_WIDTH, Math.ceil(maxX - minX)));
  const height = Math.min(14000, Math.max(A4_HEIGHT, Math.ceil(maxY - minY)));

  return { minX, minY, width, height, isInfinite: true, contentBounds };
}

export function computeFitScale(
  mode: "width" | "page",
  contentW: number,
  contentH: number,
  viewportW: number,
  viewportH: number,
  padX = 48,
  padY = 128
): number {
  const safeW = Math.max(200, viewportW - padX);
  const safeH = Math.max(200, viewportH - padY);
  const byWidth = safeW / Math.max(1, contentW);
  const byHeight = safeH / Math.max(1, contentH);
  if (mode === "width") {
    // Cap slightly so giant desktop monitors keep comfortable reading proportions
    return Math.min(byWidth, 0.56);
  }
  return Math.min(byWidth, byHeight);
}

/**
 * Strictly clamps pan offsets for normal A4/PDF pages so a page can NEVER be
 * dragged off into empty void. When smaller than viewport, it stays dead center.
 */
export function clampA4Pan(
  panX: number,
  panY: number,
  renderedW: number,
  renderedH: number,
  viewportW: number,
  viewportH: number,
  marginX = 24,
  marginY = 64
): { x: number; y: number } {
  const maxPanX =
    renderedW + marginX * 2 <= viewportW
      ? 0
      : (renderedW - viewportW) * 0.5 + marginX;

  const maxPanY =
    renderedH + marginY * 2 <= viewportH
      ? 0
      : (renderedH - viewportH) * 0.5 + marginY;

  return {
    x: Math.max(-maxPanX, Math.min(maxPanX, panX)) || 0,
    y: Math.max(-maxPanY, Math.min(maxPanY, panY)) || 0,
  };
}

/**
 * Free-roaming pan clamp for Infinite pages: lets you pan freely outside the
 * initial reading frame while keeping at least `anchor` px of canvas reachable
 * so users never get completely lost in empty space.
 */
export function clampInfinitePan(
  panX: number,
  panY: number,
  renderedW: number,
  renderedH: number,
  viewportW: number,
  viewportH: number,
  anchor = 180
): { x: number; y: number } {
  const maxPanX = Math.max(viewportW * 0.65, renderedW * 0.5 + viewportW * 0.5 - anchor);
  const maxPanY = Math.max(viewportH * 0.65, renderedH * 0.5 + viewportH * 0.5 - anchor);

  return {
    x: Math.max(-maxPanX, Math.min(maxPanX, panX)) || 0,
    y: Math.max(-maxPanY, Math.min(maxPanY, panY)) || 0,
  };
}

/**
 * Computes new pan offsets when zooming around a specific screen coordinate
 * `(focalX, focalY)` so the point under the cursor/pinch stays pinned.
 */
export function zoomAroundPoint(
  currentZoom: number,
  nextZoom: number,
  panX: number,
  panY: number,
  focalX: number,
  focalY: number,
  centerX: number,
  centerY: number
): { x: number; y: number } {
  if (currentZoom <= 0) return { x: panX, y: panY };
  const ratio = nextZoom / currentZoom;
  const relX = focalX - centerX;
  const relY = focalY - centerY;
  return {
    x: relX - (relX - panX) * ratio,
    y: relY - (relY - panY) * ratio,
  };
}
