/**
 * High-DPI Canvas 2D renderer mirroring Android `PaperBackgroundRenderer.kt`
 * and `DryInkCanvasView.kt`, upgraded with the 3 InkFlow Web Reader themes:
 * - `paper`: Warm archival ivory paper (`#FFFCF6`) with crisp charcoal ink
 * - `sepia`: Warm dark espresso roast paper (`#241A13`) with soft parchment ink
 * - `night`: Deep teal-slate paper (`#13232C`) with crisp frost ink
 */

import type {
  CanvasTextBox,
  PaperTemplateName,
  ParsedInkPage,
  ParsedStroke,
  ThemeId,
} from "../types/models";
import { A4_HEIGHT, A4_WIDTH, classifyPageGeometry, type PageGeometry } from "./viewportPhysics";

export { A4_WIDTH, A4_HEIGHT };
export const MATH_GRID_SPACING = 36;

export interface RenderOptions {
  theme: ThemeId;
  isNotebookStyle: boolean;
  pageTitle?: string;
  pageNumberText?: string;
  canTurnNext?: boolean;
  canTurnPrev?: boolean;
  loadedImages: Map<string, HTMLImageElement>;
  notebookLayoutMode?: string;
  dimEmbeddedPdfInDark?: boolean;
}

export interface PageBounds {
  minX: number;
  minY: number;
  width: number;
  height: number;
}

interface PaperPalette {
  isDark: boolean;
  paperBg: string;
  gridMinor: string;
  gridMajor: string;
  margin: string;
  dot: string;
  headerRule: string;
  headerText: string;
  footerText: string;
  spineDark: string;
  border: string;
  peelFill: string;
  peelBorder: string;
  lightNeutralInk: [number, number, number];
  darkNeutralInk: [number, number, number];
}

function getPaperPalette(theme: ThemeId): PaperPalette {
  if (theme === "sepia") {
    return {
      isDark: true,
      paperBg: "#241A13",
      gridMinor: "rgba(245,222,195,0.12)",
      gridMajor: "rgba(245,222,195,0.22)",
      margin: "rgba(229,133,53,0.42)",
      dot: "rgba(245,222,195,0.26)",
      headerRule: "rgba(229,133,53,0.34)",
      headerText: "rgba(245,235,224,0.68)",
      footerText: "rgba(213,190,167,0.58)",
      spineDark: "rgba(0,0,0,0.34)",
      border: "rgba(229,133,53,0.22)",
      peelFill: "#33251B",
      peelBorder: "rgba(229,133,53,0.30)",
      lightNeutralInk: [242, 230, 216], // #F2E6D8
      darkNeutralInk: [32, 22, 16],
    };
  }
  if (theme === "night") {
    return {
      isDark: true,
      paperBg: "#13232C",
      gridMinor: "rgba(186,222,235,0.11)",
      gridMajor: "rgba(186,222,235,0.20)",
      margin: "rgba(245,158,66,0.38)",
      dot: "rgba(186,222,235,0.26)",
      headerRule: "rgba(245,158,66,0.30)",
      headerText: "rgba(226,240,245,0.65)",
      footerText: "rgba(160,191,203,0.56)",
      spineDark: "rgba(0,0,0,0.36)",
      border: "rgba(148,194,212,0.18)",
      peelFill: "#1C323E",
      peelBorder: "rgba(148,194,212,0.26)",
      lightNeutralInk: [235, 243, 247], // #EBF3F7
      darkNeutralInk: [19, 35, 44],
    };
  }
  return {
    isDark: false,
    paperBg: "#FFFCF6",
    gridMinor: "rgba(74,52,32,0.12)",
    gridMajor: "rgba(74,52,32,0.21)",
    margin: "rgba(181,74,20,0.30)",
    dot: "rgba(74,52,32,0.25)",
    headerRule: "rgba(181,74,20,0.22)",
    headerText: "rgba(88,63,44,0.66)",
    footerText: "rgba(110,85,64,0.58)",
    spineDark: "rgba(70,46,24,0.14)",
    border: "rgba(96,68,42,0.16)",
    peelFill: "#F2E9DB",
    peelBorder: "rgba(120,90,62,0.28)",
    lightNeutralInk: [255, 252, 246],
    darkNeutralInk: [39, 27, 19], // #271B13 warm book ink
  };
}

export function computePageBounds(
  page: ParsedInkPage,
  isNotebookStyle: boolean,
  notebookLayoutMode = isNotebookStyle ? "NOTEBOOK_A4" : "INFINITE"
): PageGeometry {
  return classifyPageGeometry(page, notebookLayoutMode);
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
  palette: PaperPalette,
  skipAdapt = false
): { r: number; g: number; b: number } {
  if (skipAdapt) return { r, g, b };
  const luminance = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
  const maxC = Math.max(r, g, b);
  const minC = Math.min(r, g, b);
  const isNeutral = maxC - minC < 26;

  if (palette.isDark && isNeutral && luminance < 0.16) {
    const [nr, ng, nb] = palette.lightNeutralInk;
    return { r: nr, g: ng, b: nb };
  }
  if (!palette.isDark && isNeutral && luminance > 0.88) {
    const [nr, ng, nb] = palette.darkNeutralInk;
    return { r: nr, g: ng, b: nb };
  }
  return { r, g, b };
}

function rgba(r: number, g: number, b: number, a: number): string {
  return `rgba(${r}, ${g}, ${b}, ${Math.max(0, Math.min(1, a)).toFixed(3)})`;
}

function drawPaperTemplate(
  ctx: CanvasRenderingContext2D,
  template: PaperTemplateName,
  bounds: PageBounds,
  palette: PaperPalette,
  isNotebookStyle: boolean
): void {
  const { minX, minY, width, height } = bounds;
  const maxX = minX + width;
  const maxY = minY + height;
  const topGridStart = isNotebookStyle && minY === 0 ? 136 : minY + 48;
  const bottomGridEnd = isNotebookStyle && maxY === A4_HEIGHT ? maxY - 80 : maxY - 24;

  if (template === "BLANK") return;

  if (template === "RULED") {
    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 1.4;
    ctx.beginPath();
    const startY = Math.ceil(topGridStart / 64) * 64;
    for (let y = startY; y < bottomGridEnd; y += 64) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
    }
    ctx.stroke();

    ctx.strokeStyle = palette.margin;
    ctx.lineWidth = 2.4;
    ctx.beginPath();
    ctx.moveTo(180, minY);
    ctx.lineTo(180, maxY);
    ctx.stroke();
    return;
  }

  if (template === "GRID") {
    const g = 48;
    const startX = Math.floor(minX / g) * g;
    const startY = Math.ceil(topGridStart / g) * g;
    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 1.25;
    ctx.beginPath();
    for (let y = startY; y < bottomGridEnd; y += g) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
    }
    for (let x = startX; x < maxX; x += g) {
      ctx.moveTo(x, isNotebookStyle ? startY - g : minY);
      ctx.lineTo(x, bottomGridEnd);
    }
    ctx.stroke();
    return;
  }

  if (template === "COORDINATE_GRAPH") {
    const unitPx = 80;
    const subTop = isNotebookStyle ? Math.ceil(topGridStart / unitPx) * unitPx : minY;
    const originX = Math.round(((minX + maxX) * 0.5) / unitPx) * unitPx;
    const originY = Math.round(((subTop + bottomGridEnd) * 0.5) / unitPx) * unitPx;
    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 1.25;
    ctx.beginPath();
    for (let y = subTop; y < bottomGridEnd; y += unitPx) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
    }
    for (let x = Math.floor(minX / unitPx) * unitPx; x < maxX; x += unitPx) {
      ctx.moveTo(x, subTop);
      ctx.lineTo(x, bottomGridEnd);
    }
    ctx.stroke();

    const axisColor = palette.isDark ? "rgba(226,232,240,0.88)" : "rgba(17,24,39,0.9)";
    ctx.strokeStyle = axisColor;
    ctx.fillStyle = axisColor;
    ctx.lineWidth = 3.2;
    const pad = 42;
    const xStart = minX + pad;
    const xEnd = maxX - pad;
    const yStart = subTop + pad;
    const yEnd = bottomGridEnd - pad;

    ctx.beginPath();
    ctx.moveTo(xStart, originY);
    ctx.lineTo(xEnd, originY);
    ctx.moveTo(xEnd - 18, originY - 10);
    ctx.lineTo(xEnd, originY);
    ctx.lineTo(xEnd - 18, originY + 10);
    ctx.moveTo(originX, yStart);
    ctx.lineTo(originX, yEnd);
    ctx.moveTo(originX - 10, yStart + 18);
    ctx.lineTo(originX, yStart);
    ctx.lineTo(originX + 10, yStart + 18);
    ctx.stroke();

    ctx.font = "700 32px Inter, sans-serif";
    ctx.textAlign = "center";
    ctx.fillText("X", xEnd - 12, originY - 22);
    ctx.textAlign = "left";
    ctx.fillText("Y", originX + 18, yStart + 24);

    ctx.font = "500 22px Inter, sans-serif";
    ctx.textAlign = "center";
    for (let u = Math.ceil((xStart + 24 - originX) / unitPx); u <= Math.floor((xEnd - 40 - originX) / unitPx); u++) {
      if (u === 0) continue;
      const tx = originX + u * unitPx;
      ctx.beginPath();
      ctx.moveTo(tx, originY - 8);
      ctx.lineTo(tx, originY + 8);
      ctx.stroke();
      ctx.fillText(String(u), tx, originY + 32);
    }
    ctx.textAlign = "right";
    for (let u = -Math.floor((yEnd - 24 - originY) / unitPx); u <= Math.floor((originY - yStart - 32) / unitPx); u++) {
      if (u === 0) continue;
      const ty = originY - u * unitPx;
      ctx.beginPath();
      ctx.moveTo(originX - 8, ty);
      ctx.lineTo(originX + 8, ty);
      ctx.stroke();
      ctx.fillText(String(u), originX - 16, ty + 8);
    }
    return;
  }

  if (template === "DOT") {
    const d = 64;
    const startX = Math.ceil(minX / d) * d;
    const startY = Math.ceil(topGridStart / d) * d;
    ctx.fillStyle = palette.dot;
    for (let y = startY; y < bottomGridEnd; y += d) {
      for (let x = startX; x < maxX; x += d) {
        ctx.beginPath();
        ctx.arc(x, y, 2.8, 0, Math.PI * 2);
        ctx.fill();
      }
    }
    return;
  }

  if (template === "CORNELL") {
    const cueX = 400;
    const summaryY = Math.max(600, maxY - 800);
    ctx.strokeStyle = palette.margin;
    ctx.lineWidth = 2.4;
    ctx.beginPath();
    ctx.moveTo(cueX, 140);
    ctx.lineTo(cueX, summaryY);
    ctx.moveTo(minX, 140);
    ctx.lineTo(maxX, 140);
    ctx.moveTo(minX, summaryY);
    ctx.lineTo(maxX, summaryY);
    ctx.stroke();

    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 1.3;
    ctx.beginPath();
    for (let y = 140 + 64; y < summaryY; y += 64) {
      ctx.moveTo(cueX, y);
      ctx.lineTo(maxX, y);
    }
    ctx.stroke();
    return;
  }

  if (template === "HEX") {
    const hexRadius = 42;
    const sqrt3 = Math.sqrt(3);
    const h = (hexRadius * sqrt3) / 2;
    const diagSpacing = 2 * h;
    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 1.25;
    ctx.beginPath();
    for (let y = Math.ceil(minY / h) * h; y < maxY; y += h) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
    }
    for (let c1 = minY - sqrt3 * maxX; c1 <= maxY - sqrt3 * minX; c1 += diagSpacing) {
      const y1 = Math.max(minY, c1 + sqrt3 * minX);
      const x1 = (y1 - c1) / sqrt3;
      const y2 = Math.min(maxY, sqrt3 * maxX + c1);
      const x2 = (y2 - c1) / sqrt3;
      ctx.moveTo(x1, y1);
      ctx.lineTo(x2, y2);
    }
    for (let c2 = minY + sqrt3 * minX; c2 <= maxY + sqrt3 * maxX; c2 += diagSpacing) {
      const y1 = Math.max(minY, c2 - sqrt3 * maxX);
      const x1 = (c2 - y1) / sqrt3;
      const y2 = Math.min(maxY, c2 - sqrt3 * minX);
      const x2 = (c2 - y2) / sqrt3;
      ctx.moveTo(x1, y1);
      ctx.lineTo(x2, y2);
    }
    ctx.stroke();
    return;
  }

  if (template === "ISOMETRIC") {
    const step = 56;
    const sqrt3 = Math.sqrt(3);
    const vStep = step * sqrt3 * 0.5;
    const diagSpacing = step * sqrt3;
    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 1.25;
    ctx.beginPath();
    for (let y = Math.ceil(topGridStart / vStep) * vStep; y < bottomGridEnd; y += vStep) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
    }
    for (let c1 = topGridStart - sqrt3 * maxX; c1 <= bottomGridEnd - sqrt3 * minX; c1 += diagSpacing) {
      const y1 = Math.max(topGridStart, c1 + sqrt3 * minX);
      const y2 = Math.min(bottomGridEnd, sqrt3 * maxX + c1);
      ctx.moveTo((y1 - c1) / sqrt3, y1);
      ctx.lineTo((y2 - c1) / sqrt3, y2);
    }
    for (let c2 = topGridStart + sqrt3 * minX; c2 <= bottomGridEnd + sqrt3 * maxX; c2 += diagSpacing) {
      const y1 = Math.max(topGridStart, c2 - sqrt3 * maxX);
      const y2 = Math.min(bottomGridEnd, c2 - sqrt3 * minX);
      ctx.moveTo((c2 - y1) / sqrt3, y1);
      ctx.lineTo((c2 - y2) / sqrt3, y2);
    }
    ctx.stroke();
    return;
  }

  if (template === "ENGINEERING_GRID" || template === "SEYES") {
    const minor = 24;
    const major = template === "SEYES" ? minor * 4 : minor * 5;
    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 0.9;
    ctx.beginPath();
    for (let y = Math.ceil(topGridStart / minor) * minor; y < bottomGridEnd; y += minor) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
    }
    if (template === "ENGINEERING_GRID") {
      for (let x = Math.ceil(minX / minor) * minor; x < maxX; x += minor) {
        ctx.moveTo(x, topGridStart);
        ctx.lineTo(x, bottomGridEnd);
      }
    }
    ctx.stroke();

    ctx.strokeStyle = palette.gridMajor;
    ctx.lineWidth = 1.65;
    ctx.beginPath();
    for (let y = Math.ceil(topGridStart / major) * major; y < bottomGridEnd; y += major) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
    }
    for (let x = Math.ceil(minX / major) * major; x < maxX; x += major) {
      ctx.moveTo(x, topGridStart);
      ctx.lineTo(x, bottomGridEnd);
    }
    ctx.stroke();
    if (template === "SEYES") {
      ctx.strokeStyle = palette.margin;
      ctx.lineWidth = 2.2;
      ctx.beginPath();
      ctx.moveTo(192, minY);
      ctx.lineTo(192, maxY);
      ctx.stroke();
    }
    return;
  }

  if (template === "POLAR_GRAPH") {
    const cx = (minX + maxX) * 0.5;
    const cy = (topGridStart + bottomGridEnd) * 0.5;
    const maxR = Math.min(maxX - minX, bottomGridEnd - topGridStart) * 0.45;
    const ringStep = Math.max(36, maxR / 10);
    for (let r = ringStep, idx = 1; r <= maxR + 1; r += ringStep, idx++) {
      ctx.strokeStyle = idx % 5 === 0 ? palette.gridMajor : palette.gridMinor;
      ctx.lineWidth = idx % 5 === 0 ? 1.8 : 1.1;
      ctx.beginPath();
      ctx.arc(cx, cy, r, 0, Math.PI * 2);
      ctx.stroke();
    }
    for (let deg = 0; deg < 360; deg += 15) {
      const rad = (deg * Math.PI) / 180;
      ctx.strokeStyle = deg % 90 === 0 ? palette.gridMajor : palette.gridMinor;
      ctx.lineWidth = deg % 90 === 0 ? 1.8 : 1.1;
      ctx.beginPath();
      ctx.moveTo(cx, cy);
      ctx.lineTo(cx + maxR * Math.cos(rad), cy + maxR * Math.sin(rad));
      ctx.stroke();
    }
    ctx.fillStyle = palette.isDark ? "#CBD5E1" : "#334155";
    ctx.font = "700 24px Inter, sans-serif";
    ctx.textAlign = "center";
    ctx.fillText("0°", cx + maxR + 30, cy + 8);
    ctx.fillText("90°", cx, cy - maxR - 14);
    ctx.fillText("180°", cx - maxR - 36, cy + 8);
    ctx.fillText("270°", cx, cy + maxR + 30);
    return;
  }

  if (template === "WIDE_RULED") {
    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 1.4;
    ctx.beginPath();
    for (let y = Math.max(160, topGridStart); y < bottomGridEnd; y += 88) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
    }
    ctx.stroke();
    ctx.strokeStyle = palette.margin;
    ctx.lineWidth = 2.4;
    ctx.beginPath();
    ctx.moveTo(200, minY);
    ctx.lineTo(200, maxY);
    ctx.stroke();
    return;
  }

  if (template === "LEGAL_PAD") {
    const hdrY = Math.max(160, topGridStart + 40);
    ctx.strokeStyle = palette.margin;
    ctx.lineWidth = 2.2;
    ctx.beginPath();
    ctx.moveTo(minX, hdrY);
    ctx.lineTo(maxX, hdrY);
    ctx.moveTo(196, minY);
    ctx.lineTo(196, maxY);
    ctx.moveTo(210, minY);
    ctx.lineTo(210, maxY);
    ctx.stroke();
    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 1.25;
    ctx.beginPath();
    for (let y = hdrY + 52; y < bottomGridEnd; y += 52) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
    }
    ctx.stroke();
    return;
  }

  if (template === "MUSIC_STAFF") {
    ctx.strokeStyle = palette.gridMajor;
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    for (let y = Math.max(190, topGridStart + 50); y + 96 < bottomGridEnd - 40; y += 204) {
      for (let l = 0; l < 5; l++) {
        ctx.moveTo(minX + 110, y + l * 24);
        ctx.lineTo(maxX - 110, y + l * 24);
      }
    }
    ctx.stroke();
    return;
  }

  if (template === "TWO_COLUMN") {
    const midX = (minX + maxX) * 0.5;
    const hdrY = Math.max(148, topGridStart + 24);
    ctx.strokeStyle = palette.margin;
    ctx.lineWidth = 2.2;
    ctx.beginPath();
    ctx.moveTo(minX, hdrY);
    ctx.lineTo(maxX, hdrY);
    ctx.moveTo(midX, hdrY);
    ctx.lineTo(midX, bottomGridEnd);
    ctx.stroke();
    ctx.strokeStyle = palette.gridMinor;
    ctx.lineWidth = 1.3;
    ctx.beginPath();
    for (let y = hdrY + 64; y < bottomGridEnd; y += 64) {
      ctx.moveTo(minX, y);
      ctx.lineTo(maxX, y);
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
  palette: PaperPalette,
  hasPageBg: boolean
): void {
  if (stroke.points.length === 0) return;
  const raw = argbParts(stroke.colorArgb);
  const adapted = adaptRgbForTheme(
    raw.r,
    raw.g,
    raw.b,
    palette,
    hasPageBg || stroke.family === "NEON_GLOW" || stroke.family === "HIGHLIGHTER"
  );

  ctx.save();
  ctx.lineCap = "round";
  ctx.lineJoin = "round";

  if (stroke.family === "HIGHLIGHTER") {
    ctx.globalCompositeOperation = palette.isDark && !hasPageBg ? "screen" : "multiply";
    const alpha = raw.a > 0.7 ? 0.34 : Math.max(0.22, raw.a);
    ctx.strokeStyle = rgba(adapted.r, adapted.g, adapted.b, alpha);
    ctx.lineWidth = Math.max(stroke.size, 8);
    buildSmoothPath(ctx, stroke);
    ctx.stroke();
    ctx.restore();
    return;
  }

  if (stroke.family === "NEON_GLOW") {
    ctx.globalCompositeOperation = palette.isDark && !hasPageBg ? "screen" : "source-over";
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
  palette: PaperPalette,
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
    const adaptedBorder = adaptRgbForTheme(br.r, br.g, br.b, palette, hasPageBg);
    ctx.strokeStyle = rgba(adaptedBorder.r, adaptedBorder.g, adaptedBorder.b, br.a);
    ctx.lineWidth = 2;
    ctx.strokeRect(tb.x, tb.y, tb.width, tb.height);
  }

  const tc = argbParts(tb.textColorArgb);
  const adaptedText = adaptRgbForTheme(tc.r, tc.g, tc.b, palette, hasPageBg);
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
): PageGeometry {
  const layoutMode =
    options.notebookLayoutMode ?? (options.isNotebookStyle ? "NOTEBOOK_A4" : "INFINITE");
  const geometry = classifyPageGeometry(page, layoutMode);
  const palette = getPaperPalette(options.theme);

  // Cap backing buffer safely for Retina sharpness without OOM on huge infinite sheets
  const maxBackingSide = 3600;
  const clampedScale = Math.min(
    pixelScale,
    maxBackingSide / Math.max(geometry.width, geometry.height)
  );
  const effectiveScale = Math.max(0.25, clampedScale);

  const targetW = Math.max(1, Math.round(geometry.width * effectiveScale));
  const targetH = Math.max(1, Math.round(geometry.height * effectiveScale));

  if (canvas.width !== targetW || canvas.height !== targetH) {
    canvas.width = targetW;
    canvas.height = targetH;
  }

  const ctx = canvas.getContext("2d");
  if (!ctx) return geometry;

  ctx.save();
  ctx.setTransform(effectiveScale, 0, 0, effectiveScale, 0, 0);
  ctx.translate(-geometry.minX, -geometry.minY);

  ctx.fillStyle = palette.paperBg;
  ctx.fillRect(geometry.minX, geometry.minY, geometry.width, geometry.height);

  const sortedImages = [...page.images].sort((a, b) => a.zIndex - b.zIndex);
  const bgImages = sortedImages.filter((img) => img.type === "page_bg");
  const fgImages = sortedImages.filter((img) => img.type !== "page_bg");
  const hasPageBg = bgImages.length > 0;

  if (!hasPageBg) {
    drawPaperTemplate(ctx, page.template, geometry, palette, options.isNotebookStyle && !geometry.isInfinite);
  }

  // Embedded PDF / photo page backgrounds under all ink strokes
  for (const img of bgImages) {
    const el = options.loadedImages.get(img.assetRef);
    if (!el) continue;
    ctx.save();
    ctx.fillStyle = "#FFFFFF";
    ctx.fillRect(img.x, img.y, img.width, img.height);
    if (options.dimEmbeddedPdfInDark && palette.isDark) {
      ctx.filter =
        options.theme === "sepia"
          ? "brightness(0.84) sepia(0.22) contrast(0.96)"
          : "brightness(0.86) contrast(0.96)";
    }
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
  if (options.isNotebookStyle && !geometry.isInfinite && !hasPageBg) {
    const spine = ctx.createLinearGradient(0, 0, 56, 0);
    spine.addColorStop(0, palette.spineDark);
    spine.addColorStop(0.55, "rgba(0,0,0,0.03)");
    spine.addColorStop(1, "rgba(0,0,0,0)");
    ctx.fillStyle = spine;
    ctx.fillRect(0, 0, 56, geometry.height);

    ctx.strokeStyle = palette.headerRule;
    ctx.lineWidth = 2.2;
    ctx.beginPath();
    ctx.moveTo(88, 108);
    ctx.lineTo(geometry.width - 88, 108);
    ctx.stroke();

    if (options.pageTitle) {
      const clipped =
        options.pageTitle.length > 56
          ? `${options.pageTitle.slice(0, 54)}…`
          : options.pageTitle;
      ctx.fillStyle = palette.headerText;
      ctx.font = "700 28px Georgia, 'Times New Roman', serif";
      ctx.textBaseline = "alphabetic";
      ctx.textAlign = "left";
      ctx.fillText(clipped, 92, 84);
    }

    if (options.pageNumberText) {
      ctx.fillStyle = palette.footerText;
      ctx.font = "400 24px ui-monospace, SFMono-Regular, Menlo, monospace";
      ctx.textAlign = "right";
      ctx.fillText(options.pageNumberText, geometry.width - 92, geometry.height - 34);
      ctx.textAlign = "left";
    }

    if (options.canTurnNext) {
      const peel = 68;
      ctx.fillStyle = "rgba(0,0,0,0.12)";
      ctx.beginPath();
      ctx.moveTo(geometry.width - peel, geometry.height);
      ctx.lineTo(geometry.width, geometry.height - peel);
      ctx.lineTo(geometry.width - peel + 10, geometry.height - peel + 10);
      ctx.closePath();
      ctx.fill();

      ctx.fillStyle = palette.peelFill;
      ctx.strokeStyle = palette.peelBorder;
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.moveTo(geometry.width - peel, geometry.height);
      ctx.lineTo(geometry.width - peel, geometry.height - peel);
      ctx.lineTo(geometry.width, geometry.height - peel);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    }

    if (options.canTurnPrev) {
      const peel = 68;
      ctx.fillStyle = palette.peelFill;
      ctx.strokeStyle = palette.peelBorder;
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.moveTo(peel, geometry.height);
      ctx.lineTo(peel, geometry.height - peel);
      ctx.lineTo(0, geometry.height - peel);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    }
  }

  // Subtle origin guide box on Infinite pages so the initial A4 zone stays legible
  if (geometry.isInfinite && !hasPageBg) {
    ctx.save();
    ctx.setLineDash([14, 14]);
    ctx.strokeStyle = palette.margin;
    ctx.lineWidth = 2;
    ctx.strokeRect(0, 0, A4_WIDTH, A4_HEIGHT);
    ctx.restore();
  }

  if (options.isNotebookStyle && hasPageBg && options.pageNumberText) {
    ctx.save();
    ctx.fillStyle = "rgba(15, 23, 30, 0.62)";
    ctx.fillRect(geometry.width - 210, geometry.height - 64, 160, 40);
    ctx.fillStyle = "rgba(248, 250, 252, 0.94)";
    ctx.font = "600 22px ui-monospace, SFMono-Regular, Menlo, monospace";
    ctx.textAlign = "right";
    ctx.textBaseline = "middle";
    ctx.fillText(options.pageNumberText, geometry.width - 66, geometry.height - 44);
    ctx.restore();
  }

  // Floating images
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

  // Pass 1: Highlighter beneath ink
  for (const s of page.strokes) {
    if (s.family === "HIGHLIGHTER") {
      drawStroke(ctx, s, palette, hasPageBg);
    }
  }
  // Pass 2: Pen, Marker, Pencil & Neon Glow
  for (const s of page.strokes) {
    if (s.family !== "HIGHLIGHTER") {
      drawStroke(ctx, s, palette, hasPageBg);
    }
  }
  // Pass 3: Text boxes
  const sortedTbs = [...page.textBoxes].sort((a, b) => a.zIndex - b.zIndex);
  for (const tb of sortedTbs) {
    drawTextBox(ctx, tb, palette, hasPageBg);
  }

  ctx.strokeStyle = palette.border;
  ctx.lineWidth = 3;
  ctx.strokeRect(geometry.minX, geometry.minY, geometry.width, geometry.height);

  ctx.restore();
  return geometry;
}
