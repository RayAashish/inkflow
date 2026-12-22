/**
 * High-DPI Canvas 2D renderer mirroring Android `PaperBackgroundRenderer.kt`
 * and `DryInkCanvasView.kt`.
 *
 * Features:
 * - Physical ISO A4 sheet (`2100 × 2970`) with elevation shadow, spine gradient,
 *   amber header rule, page number, and dog-ear peel tab indicators.
 * - Full template parity: BLANK, RULED, GRID (`36px` fine math grid), DOT, CORNELL, HEX.
 * - Embedded PDF & photo `page_bg` images drawn under ink, plus floating `image` elements.
 * - 5 brush families: pressure PEN, translucent HIGHLIGHTER, bold MARKER, 4-pass NEON_GLOW,
 *   and textured graphite PENCIL.
 * - Monochrome ink adaptation between Light & Dark paper while keeping colors vibrant.
 * - Rich `CanvasTextBox` rendering (`SANS`/`SERIF`/`MONOSPACE`, B/I/U, fill, border, rotation).
 */

import type { CanvasTextBox, PaperTemplateName, ParsedInkPage, ParsedStroke } from "../types/models";

export const A4_WIDTH = 2100;
export const A4_HEIGHT = 2970;
export const MATH_GRID_SPACING = 36;

export interface RenderOptions {
  isDarkMode: boolean;
  isNotebookStyle: boolean;
  pageTitle?: string;
  pageNumberText?: string;
  canTurnNext?: boolean;
  canTurnPrev?: boolean;
  loadedImages: Map<string, HTMLImageElement>;
}

export interface PageBounds {
  minX: number;
  minY: number;
  width: number;
  height: number;
}

export function computePageBounds(page: ParsedInkPage, isNotebookStyle: boolean): PageBounds {
  if (isNotebookStyle) {
    return { minX: 0, minY: 0, width: A4_WIDTH, height: A4_HEIGHT };
  }

  let minX = 0;
  let minY = 0;
  let maxX = A4_WIDTH;
  let maxY = A4_HEIGHT;
  const pad = 160;

  for (const s of page.strokes) {
    for (const pt of s.points) {
      if (pt.x - pad < minX) minX = pt.x - pad;
      if (pt.y - pad < minY) minY = pt.y - pad;
      if (pt.x + pad > maxX) maxX = pt.x + pad;
      if (pt.y + pad > maxY) maxY = pt.y + pad;
    }
  }
  for (const img of page.images) {
    if (img.x < minX) minX = img.x - 40;
    if (img.y < minY) minY = img.y - 40;
    if (img.x + img.width > maxX) maxX = img.x + img.width + 40;
    if (img.y + img.height > maxY) maxY = img.y + img.height + 40;
  }
  for (const tb of page.textBoxes) {
    if (tb.x < minX) minX = tb.x - 40;
    if (tb.y < minY) minY = tb.y - 40;
    if (tb.x + tb.width > maxX) maxX = tb.x + tb.width + 40;
    if (tb.y + tb.height > maxY) maxY = tb.y + tb.height + 40;
  }

  // Clamp max surface dimension safely so giant stray coordinates never OOM the GPU canvas
  const width = Math.min(8400, Math.max(A4_WIDTH, Math.ceil(maxX - minX)));
  const height = Math.min(11880, Math.max(A4_HEIGHT, Math.ceil(maxY - minY)));
  return { minX, minY, width, height };
}

function argbParts(argb: number): { a: number; r: number; g: number; b: number } {
  const u = argb >>> 0;
  return {
    a: ((u >>> 24) & 0xff) / 255,
    r: (u >>> 16) & 0xff,
    g: (u >>> 8) & 0xff,
    b: u & 0xff,
  };
}

function adaptRgbForTheme(
  r: number,
  g: number,
  b: number,
  isDarkMode: boolean,
  skipAdapt = false
): { r: number; g: number; b: number } {
  if (skipAdapt) return { r, g, b };
  const luminance = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
  const maxC = Math.max(r, g, b);
  const minC = Math.min(r, g, b);
  const isNeutral = maxC - minC < 26;

  if (isDarkMode && isNeutral && luminance < 0.16) {
    return { r: 241, g: 245, b: 249 }; // #F1F5F9
  }
  if (!isDarkMode && isNeutral && luminance > 0.88) {
    return { r: 17, g: 24, b: 39 }; // #111827
  }
  return { r, g, b };
}

function rgba(r: number, g: number, b: number, a: number): string {
  return `rgba(${r}, ${g}, ${b}, ${Math.max(0, Math.min(1, a)).toFixed(3)})`;
}

function drawPaperTemplate(
  ctx: CanvasRenderingContext2D,
  template: PaperTemplateName,
  width: number,
  height: number,
  isDark: boolean,
  isNotebookStyle: boolean
): void {
  const topGridStart = isNotebookStyle ? 136 : 64;
  const bottomGridEnd = isNotebookStyle ? height - 80 : height;

  const gridMinor = isDark ? "rgba(255,255,255,0.19)" : "rgba(0,0,0,0.16)";
  const gridMajor = isDark ? "rgba(255,255,255,0.32)" : "rgba(0,0,0,0.27)";
  const marginColor = isDark ? "rgba(239,83,80,0.47)" : "rgba(211,47,47,0.33)";
  const dotColor = isDark ? "rgba(255,255,255,0.33)" : "rgba(0,0,0,0.29)";

  if (template === "BLANK") return;

  if (template === "RULED") {
    ctx.strokeStyle = gridMinor;
    ctx.lineWidth = 1.4;
    ctx.beginPath();
    for (let y = Math.max(140, topGridStart); y < bottomGridEnd; y += 64) {
      ctx.moveTo(0, y);
      ctx.lineTo(width, y);
    }
    ctx.stroke();

    ctx.strokeStyle = marginColor;
    ctx.lineWidth = 2.4;
    ctx.beginPath();
    ctx.moveTo(180, 0);
    ctx.lineTo(180, height);
    ctx.stroke();
    return;
  }

  if (template === "GRID") {
    const g = MATH_GRID_SPACING;
    ctx.strokeStyle = gridMinor;
    ctx.lineWidth = 1.25;
    ctx.beginPath();
    for (let y = g, idx = 0; y < bottomGridEnd; y += g, idx++) {
      if (y >= topGridStart - g * 0.5 && idx % 5 !== 0) {
        ctx.moveTo(0, y);
        ctx.lineTo(width, y);
      }
    }
    for (let x = g, idx = 0; x < width; x += g, idx++) {
      if (idx % 5 !== 0) {
        ctx.moveTo(x, 0);
        ctx.lineTo(x, height);
      }
    }
    ctx.stroke();

    ctx.strokeStyle = gridMajor;
    ctx.lineWidth = 1.95;
    ctx.beginPath();
    for (let y = g, idx = 0; y < bottomGridEnd; y += g, idx++) {
      if (y >= topGridStart - g * 0.5 && idx % 5 === 0) {
        ctx.moveTo(0, y);
        ctx.lineTo(width, y);
      }
    }
    for (let x = g, idx = 0; x < width; x += g, idx++) {
      if (idx % 5 === 0) {
        ctx.moveTo(x, 0);
        ctx.lineTo(x, height);
      }
    }
    ctx.stroke();
    return;
  }

  if (template === "DOT") {
    const d = 64;
    ctx.fillStyle = dotColor;
    for (let y = d; y < bottomGridEnd; y += d) {
      if (y < topGridStart - 16) continue;
      for (let x = d; x < width; x += d) {
        ctx.beginPath();
        ctx.arc(x, y, 2.8, 0, Math.PI * 2);
        ctx.fill();
      }
    }
    return;
  }

  if (template === "CORNELL") {
    const cueX = 400;
    const summaryY = Math.max(600, height - 800);
    ctx.strokeStyle = marginColor;
    ctx.lineWidth = 2.4;
    ctx.beginPath();
    ctx.moveTo(cueX, 140);
    ctx.lineTo(cueX, summaryY);
    ctx.moveTo(0, 140);
    ctx.lineTo(width, 140);
    ctx.moveTo(0, summaryY);
    ctx.lineTo(width, summaryY);
    ctx.stroke();

    ctx.strokeStyle = gridMinor;
    ctx.lineWidth = 1.3;
    ctx.beginPath();
    for (let y = 140 + 64; y < summaryY; y += 64) {
      ctx.moveTo(cueX, y);
      ctx.lineTo(width, y);
    }
    ctx.stroke();
    return;
  }

  if (template === "HEX") {
    const hexRadius = 42;
    const sqrt3 = Math.sqrt(3);
    const h = (hexRadius * sqrt3) / 2;
    const diagSpacing = 2 * h;
    ctx.strokeStyle = gridMinor;
    ctx.lineWidth = 1.25;
    ctx.beginPath();
    for (let y = h; y < height; y += h) {
      ctx.moveTo(0, y);
      ctx.lineTo(width, y);
    }
    for (let c1 = -sqrt3 * width; c1 <= height; c1 += diagSpacing) {
      const y1 = Math.max(0, c1);
      const x1 = (y1 - c1) / sqrt3;
      const y2 = Math.min(height, sqrt3 * width + c1);
      const x2 = (y2 - c1) / sqrt3;
      ctx.moveTo(x1, y1);
      ctx.lineTo(x2, y2);
    }
    for (let c2 = 0; c2 <= height + sqrt3 * width; c2 += diagSpacing) {
      const y1 = Math.max(0, c2 - sqrt3 * width);
      const x1 = (c2 - y1) / sqrt3;
      const y2 = Math.min(height, c2);
      const x2 = (c2 - y2) / sqrt3;
      ctx.moveTo(x1, y1);
      ctx.lineTo(x2, y2);
    }
    ctx.stroke();
  }
}

function buildSmoothPath(ctx: CanvasRenderingContext2D, stroke: ParsedStroke): void {
  const pts = stroke.points;
  ctx.beginPath();
  if (pts.length === 1) {
    ctx.moveTo(pts[0].x, pts[0].y);
    ctx.lineTo(pts[0].x + 0.1, pts[0].y + 0.1);
    return;
  }
  ctx.moveTo(pts[0].x, pts[0].y);
  for (let i = 1; i < pts.length - 1; i++) {
    const midX = (pts[i].x + pts[i + 1].x) * 0.5;
    const midY = (pts[i].y + pts[i + 1].y) * 0.5;
    ctx.quadraticCurveTo(pts[i].x, pts[i].y, midX, midY);
  }
  const last = pts[pts.length - 1];
  ctx.lineTo(last.x, last.y);
}

function drawStroke(
  ctx: CanvasRenderingContext2D,
  stroke: ParsedStroke,
  isDarkMode: boolean,
  hasPageBg: boolean
): void {
  if (stroke.points.length === 0) return;
  const raw = argbParts(stroke.colorArgb);
  const adapted = adaptRgbForTheme(
    raw.r,
    raw.g,
    raw.b,
    isDarkMode,
    hasPageBg || stroke.family === "NEON_GLOW" || stroke.family === "HIGHLIGHTER"
  );

  ctx.save();
  ctx.lineCap = "round";
  ctx.lineJoin = "round";

  if (stroke.family === "HIGHLIGHTER") {
    ctx.globalCompositeOperation = isDarkMode && !hasPageBg ? "screen" : "multiply";
    const alpha = raw.a > 0.7 ? 0.34 : Math.max(0.22, raw.a);
    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, alpha);
    ctx.lineWidth = Math.max(stroke.size, 8);
    buildSmoothPath(ctx, stroke);
    ctx.stroke();
    ctx.restore();
    return;
  }

  if (stroke.family === "NEON_GLOW") {
    // 4-pass luminous neon glow matching Android InkCanvasView
    ctx.globalCompositeOperation = isDarkMode && !hasPageBg ? "screen" : "source-over";
    buildSmoothPath(ctx, stroke);

    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, 0.16);
    ctx.lineWidth = stroke.size * 3.8;
    ctx.stroke();

    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, 0.36);
    ctx.lineWidth = stroke.size * 2.2;
    ctx.stroke();

    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, 0.96);
    ctx.lineWidth = stroke.size * 1.15;
    ctx.stroke();

    ctx.strokeStyle = "rgba(255, 255, 255, 0.92)";
    ctx.lineWidth = Math.max(1.2, stroke.size * 0.45);
    ctx.stroke();
    ctx.restore();
    return;
  }

  if (stroke.family === "PENCIL") {
    // Textured graphite pencil look: base matte stroke + subtle secondary tooth pass
    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, raw.a * 0.76);
    ctx.lineWidth = Math.max(1.2, stroke.size);
    buildSmoothPath(ctx, stroke);
    ctx.stroke();

    ctx.translate(0.45, -0.35);
    ctx.setLineDash([2.2, 2.8]);
    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, raw.a * 0.28);
    ctx.lineWidth = Math.max(0.9, stroke.size * 0.85);
    buildSmoothPath(ctx, stroke);
    ctx.stroke();
    ctx.restore();
    return;
  }

  if (stroke.family === "MARKER") {
    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, raw.a * 0.92);
    ctx.lineWidth = Math.max(1.8, stroke.size * 1.05);
    buildSmoothPath(ctx, stroke);
    ctx.stroke();
    ctx.restore();
    return;
  }

  // Pressure PEN — if real stylus pressure varies across points, render pressure-weighted segments
  const pts = stroke.points;
  const hasPressureVariation =
    pts.length >= 2 &&
    pts.some((pt) => Math.abs(pt.pressure - pts[0].pressure) > 0.08);

  if (!hasPressureVariation) {
    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, raw.a);
    ctx.lineWidth = Math.max(1, stroke.size);
    buildSmoothPath(ctx, stroke);
    ctx.stroke();
  } else {
    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, raw.a);
    for (let i = 0; i < pts.length - 1; i++) {
      const a = pts[i];
      const b = pts[i + 1];
      const p = (a.pressure + b.pressure) * 0.5;
      const w = Math.max(0.8, stroke.size * (0.45 + 0.85 * Math.min(1.25, Math.max(0.15, p))));
      ctx.lineWidth = w;
      ctx.beginPath();
      ctx.moveTo(a.x, a.y);
      ctx.lineTo(b.x, b.y);
      ctx.stroke();
    }
  }
  ctx.restore();
}

function wrapLines(ctx: CanvasRenderingContext2D, text: string, maxWidth: number): string[] {
  const result: string[] = [];
  const paragraphs = text.split(/\r?\n/);
  for (const para of paragraphs) {
    if (!para) {
      result.push("");
      continue;
    }
    const words = para.split(" ");
    let line = "";
    for (const word of words) {
      const candidate = line ? `${line} ${word}` : word;
      if (ctx.measureText(candidate).width <= maxWidth || !line) {
        line = candidate;
      } else {
        result.push(line);
        line = word;
      }
    }
    result.push(line);
  }
  return result;
}

function drawTextBox(
  ctx: CanvasRenderingContext2D,
  tb: CanvasTextBox,
  isDarkMode: boolean,
  hasPageBg: boolean
): void {
  ctx.save();
  if (tb.rotation) {
    const cx = tb.x + tb.width * 0.5;
    const cy = tb.y + tb.height * 0.5;
    ctx.translate(cx, cy);
    ctx.rotate((tb.rotation * Math.PI) / 180);
    ctx.translate(-cx, -cy);
  }

  if (tb.isFilled) {
    const f = argbParts(tb.fillColorArgb);
    ctx.fillStyle = rgba(f.r, f.g, f.b, f.a);
    ctx.fillRect(tb.x, tb.y, tb.width, tb.height);
  }
  if (tb.isBordered) {
    const br = argbParts(tb.borderColorArgb);
    const adaptedBorder = adaptRgbForTheme(br.r, br.g, br.b, isDarkMode, hasPageBg);
    ctx.strokeStyle = rgba(adaptedBorder.r, adaptedBorder.g, adaptedBorder.b, br.a);
    ctx.lineWidth = 2;
    ctx.strokeRect(tb.x, tb.y, tb.width, tb.height);
  }

  const tc = argbParts(tb.textColorArgb);
  const adaptedText = adaptRgbForTheme(tc.r, tc.g, tc.b, isDarkMode, hasPageBg);
  ctx.fillStyle = rgba(adaptedText.r, adaptedText.g, adaptedText.b, tc.a);

  const fontSizePx = Math.max(16, tb.fontSizeSp * 2.15);
  const family =
    tb.fontStyle === "SERIF"
      ? "Georgia, 'Times New Roman', serif"
      : tb.fontStyle === "MONOSPACE"
      ? "'JetBrains Mono', ui-monospace, SFMono-Regular, monospace"
      : "Inter, -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif";
  const weight = tb.isBold ? "700" : "400";
  const style = tb.isItalic ? "italic" : "normal";
  ctx.font = `${style} ${weight} ${fontSizePx}px ${family}`;
  ctx.textBaseline = "top";

  const pad = 16;
  const maxWidth = Math.max(40, tb.width - pad * 2);
  const lines = wrapLines(ctx, tb.text, maxWidth);
  const lineHeight = fontSizePx * 1.32;

  ctx.beginPath();
  ctx.rect(tb.x + 2, tb.y + 2, Math.max(0, tb.width - 4), Math.max(0, tb.height - 4));
  ctx.clip();

  lines.forEach((line, idx) => {
    const y = tb.y + pad + idx * lineHeight;
    ctx.fillText(line, tb.x + pad, y);
    if (tb.isUnderline && line) {
      const m = ctx.measureText(line);
      ctx.strokeStyle = ctx.fillStyle;
      ctx.lineWidth = Math.max(1.5, fontSizePx * 0.06);
      ctx.beginPath();
      ctx.moveTo(tb.x + pad, y + fontSizePx * 1.04);
      ctx.lineTo(tb.x + pad + m.width, y + fontSizePx * 1.04);
      ctx.stroke();
    }
  });

  ctx.restore();
}

export function renderInkPageToCanvas(
  canvas: HTMLCanvasElement,
  page: ParsedInkPage,
  options: RenderOptions,
  pixelScale = 1
): PageBounds {
  const bounds = computePageBounds(page, options.isNotebookStyle);
  const targetW = Math.max(1, Math.round(bounds.width * pixelScale));
  const targetH = Math.max(1, Math.round(bounds.height * pixelScale));

  if (canvas.width !== targetW || canvas.height !== targetH) {
    canvas.width = targetW;
    canvas.height = targetH;
  }

  const ctx = canvas.getContext("2d");
  if (!ctx) return bounds;

  ctx.save();
  ctx.setTransform(pixelScale, 0, 0, pixelScale, 0, 0);
  ctx.translate(-bounds.minX, -bounds.minY);

  const isDark = options.isDarkMode;
  const pageBgColor = isDark ? "#18191D" : "#FCFAF6";
  ctx.fillStyle = pageBgColor;
  ctx.fillRect(bounds.minX, bounds.minY, bounds.width, bounds.height);

  // Separate background PDF/photo sheets from floating images
  const sortedImages = [...page.images].sort((a, b) => a.zIndex - b.zIndex);
  const bgImages = sortedImages.filter((img) => img.type === "page_bg");
  const fgImages = sortedImages.filter((img) => img.type !== "page_bg");
  const hasPageBg = bgImages.length > 0;

  // Draw paper template lines (suppressed if an imported PDF/photo covers the whole page)
  if (!hasPageBg) {
    drawPaperTemplate(ctx, page.template, bounds.width, bounds.height, isDark, options.isNotebookStyle);
  }

  // Draw embedded PDF / photo page backgrounds under all ink strokes
  for (const img of bgImages) {
    const el = options.loadedImages.get(img.assetRef);
    if (!el) continue;
    ctx.save();
    ctx.fillStyle = "#FFFFFF";
    ctx.fillRect(img.x, img.y, img.width, img.height);
    if (img.rotation) {
      const cx = img.x + img.width * 0.5;
      const cy = img.y + img.height * 0.5;
      ctx.translate(cx, cy);
      ctx.rotate((img.rotation * Math.PI) / 180);
      ctx.drawImage(el, -img.width * 0.5, -img.height * 0.5, img.width, img.height);
    } else {
      ctx.drawImage(el, img.x, img.y, img.width, img.height);
    }
    ctx.restore();
  }

  // Physical Notebook Spine, Header Title, Page Number, and Subtle Corner Peel Tabs
  if (options.isNotebookStyle && !hasPageBg) {
    const spine = ctx.createLinearGradient(0, 0, 38, 0);
    spine.addColorStop(0, isDark ? "rgba(0,0,0,0.27)" : "rgba(0,0,0,0.14)");
    spine.addColorStop(1, "rgba(0,0,0,0)");
    ctx.fillStyle = spine;
    ctx.fillRect(0, 0, 38, bounds.height);

    ctx.strokeStyle = isDark ? "rgba(245,158,11,0.27)" : "rgba(180,83,9,0.20)";
    ctx.lineWidth = 2.2;
    ctx.beginPath();
    ctx.moveTo(88, 108);
    ctx.lineTo(bounds.width - 88, 108);
    ctx.stroke();

    if (options.pageTitle) {
      const clipped =
        options.pageTitle.length > 56
          ? `${options.pageTitle.slice(0, 54)}…`
          : options.pageTitle;
      ctx.fillStyle = isDark ? "rgba(203,213,225,0.58)" : "rgba(104,93,78,0.62)";
      ctx.font = "700 28px Georgia, 'Times New Roman', serif";
      ctx.textBaseline = "alphabetic";
      ctx.textAlign = "left";
      ctx.fillText(clipped, 92, 84);
    }

    if (options.pageNumberText) {
      ctx.fillStyle = isDark ? "rgba(148,163,184,0.52)" : "rgba(104,93,78,0.52)";
      ctx.font = "400 24px ui-monospace, SFMono-Regular, Menlo, monospace";
      ctx.textAlign = "right";
      ctx.fillText(options.pageNumberText, bounds.width - 92, bounds.height - 34);
      ctx.textAlign = "left";
    }

    if (options.canTurnNext) {
      const peel = 68;
      ctx.fillStyle = "rgba(0,0,0,0.14)";
      ctx.beginPath();
      ctx.moveTo(bounds.width - peel, bounds.height);
      ctx.lineTo(bounds.width, bounds.height - peel);
      ctx.lineTo(bounds.width - peel + 10, bounds.height - peel + 10);
      ctx.closePath();
      ctx.fill();

      ctx.fillStyle = isDark ? "#2A2D35" : "#F1EBE0";
      ctx.strokeStyle = isDark ? "rgba(148,163,184,0.28)" : "rgba(120,113,108,0.28)";
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.moveTo(bounds.width - peel, bounds.height);
      ctx.lineTo(bounds.width - peel, bounds.height - peel);
      ctx.lineTo(bounds.width, bounds.height - peel);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    }

    if (options.canTurnPrev) {
      const peel = 68;
      ctx.fillStyle = isDark ? "#2A2D35" : "#F1EBE0";
      ctx.strokeStyle = isDark ? "rgba(148,163,184,0.28)" : "rgba(120,113,108,0.28)";
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.moveTo(peel, bounds.height);
      ctx.lineTo(peel, bounds.height - peel);
      ctx.lineTo(0, bounds.height - peel);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    }
  }

  // Subtle page number badge over imported PDF/photo pages
  if (options.isNotebookStyle && hasPageBg && options.pageNumberText) {
    ctx.save();
    ctx.fillStyle = "rgba(15, 23, 42, 0.58)";
    ctx.fillRect(bounds.width - 210, bounds.height - 64, 160, 40);
    ctx.fillStyle = "rgba(248, 250, 252, 0.92)";
    ctx.font = "600 22px ui-monospace, SFMono-Regular, Menlo, monospace";
    ctx.textAlign = "right";
    ctx.textBaseline = "middle";
    ctx.fillText(options.pageNumberText, bounds.width - 66, bounds.height - 44);
    ctx.restore();
  }

  // Draw floating images
  for (const img of fgImages) {
    const el = options.loadedImages.get(img.assetRef);
    if (!el) continue;
    ctx.save();
    if (img.rotation) {
      const cx = img.x + img.width * 0.5;
      const cy = img.y + img.height * 0.5;
      ctx.translate(cx, cy);
      ctx.rotate((img.rotation * Math.PI) / 180);
      ctx.drawImage(el, -img.width * 0.5, -img.height * 0.5, img.width, img.height);
    } else {
      ctx.drawImage(el, img.x, img.y, img.width, img.height);
    }
    ctx.restore();
  }

  // Pass 1: Highlighter strokes strictly beneath ink strokes
  for (const s of page.strokes) {
    if (s.family === "HIGHLIGHTER") {
      drawStroke(ctx, s, isDark, hasPageBg);
    }
  }

  // Pass 2: Pen, Marker, Pencil & Neon Glow strokes
  for (const s of page.strokes) {
    if (s.family !== "HIGHLIGHTER") {
      drawStroke(ctx, s, isDark, hasPageBg);
    }
  }

  // Pass 3: Text Boxes sorted by zIndex
  const sortedTbs = [...page.textBoxes].sort((a, b) => a.zIndex - b.zIndex);
  for (const tb of sortedTbs) {
    drawTextBox(ctx, tb, isDark, hasPageBg);
  }

  // Crisp sheet boundary border
  ctx.strokeStyle = isDark ? "rgba(255,255,255,0.20)" : "rgba(0,0,0,0.16)";
  ctx.lineWidth = 3;
  ctx.strokeRect(bounds.minX, bounds.minY, bounds.width, bounds.height);

  ctx.restore();
  return bounds;
}
