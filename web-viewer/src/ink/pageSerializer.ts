/**
 * Pure TypeScript parser for InkFlow `.inkpage` binary files (versions 1–4)
 * plus local `.zip` / `.inkflow` archive loader.
 *
 * Mirrors `document/.../storage/PageSerializer.kt` byte-for-byte:
 * - Magic header: 0x494E4B31 ("INK1"), big-endian DataOutputStream layout
 * - Version 3+: trailing 8-byte CRC32 checksum (IEEE 802.3) over [0, length - 8)
 * - Brush families: 0=PEN, 1=HIGHLIGHTER, 2=MARKER, 3=NEON_GLOW, 4=PENCIL
 * - Stroke encodings: 0=gzipped AndroidX Ink protobuf (with stray "\" fix), 1=raw input stream
 * - Version 4+: Section 4 CanvasImage JSON entries (`image` / `page_bg`), Section 5 CanvasTextBox JSON entries
 */

import JSZip from "jszip";
import type {
  CanvasImage,
  CanvasTextBox,
  FontStyleType,
  LoadedArchiveData,
  PaperTemplateName,
  ParsedInkPage,
  ParsedStroke,
  StrokeFamily,
  StrokePoint,
  SyncLibrarySnapshot,
  SyncNotebookRecord,
  SyncPageRecord,
} from "../types/models";
import { PAPER_TEMPLATES } from "../types/models";

export const INKPAGE_MAGIC = 0x494e4b31;
export const MAX_SUPPORTED_VERSION = 4;

const BRUSH_HIGHLIGHTER = 1;
const BRUSH_MARKER = 2;
const BRUSH_NEON_GLOW = 3;
const BRUSH_PENCIL = 4;

const ENCODING_NATIVE_INK_PROTO = 0;

// Precompute IEEE 802.3 CRC-32 lookup table (matches java.util.zip.CRC32)
const CRC32_TABLE = new Uint32Array(256);
for (let i = 0; i < 256; i++) {
  let c = i;
  for (let k = 0; k < 8; k++) {
    c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  }
  CRC32_TABLE[i] = c >>> 0;
}

export function computeCrc32(bytes: Uint8Array, start = 0, length = bytes.length - start): number {
  let crc = 0xffffffff;
  const end = start + length;
  for (let i = start; i < end; i++) {
    crc = CRC32_TABLE[(crc ^ bytes[i]) & 0xff] ^ (crc >>> 8);
  }
  return (crc ^ 0xffffffff) >>> 0;
}

async function decompressGzip(bytes: Uint8Array): Promise<Uint8Array> {
  if (typeof DecompressionStream !== "undefined") {
    const copy = new Uint8Array(bytes);
    const stream = new Blob([copy]).stream().pipeThrough(new DecompressionStream("gzip"));
    const buf = await new Response(stream).arrayBuffer();
    return new Uint8Array(buf);
  }
  throw new Error("Gzip decompression is not supported in this runtime");
}

function readVarint(bytes: Uint8Array, startIdx: number): { value: number; nextIdx: number } {
  let value = 0;
  let shift = 0;
  let i = startIdx;
  while (i < bytes.length) {
    const b = bytes[i++];
    value |= (b & 0x7f) << shift;
    if (!(b & 0x80)) break;
    shift += 7;
    if (shift >= 35) break;
  }
  return { value: value >>> 0, nextIdx: i };
}

function parseAxis(bytes: Uint8Array): { start: number; scale: number; raw: Uint8Array | null } {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  let i = 0;
  let raw: Uint8Array | null = null;
  let scale = 1.0;
  let start = 0.0;

  while (i < bytes.length) {
    const keyRes = readVarint(bytes, i);
    i = keyRes.nextIdx;
    const fieldNumber = keyRes.value >>> 3;
    const wireType = keyRes.value & 7;

    if (wireType === 2) {
      const lenRes = readVarint(bytes, i);
      i = lenRes.nextIdx;
      const len = lenRes.value;
      const sub = bytes.subarray(i, i + len);
      i += len;
      if (fieldNumber === 1) raw = sub;
    } else if (wireType === 5) {
      if (i + 4 > bytes.length) break;
      const f = view.getFloat32(i, true);
      i += 4;
      if (fieldNumber === 2) scale = f;
      else if (fieldNumber === 3) start = f;
    } else if (wireType === 0) {
      const skip = readVarint(bytes, i);
      i = skip.nextIdx;
    } else if (wireType === 1) {
      i += 8;
    } else {
      break;
    }
  }
  return { start, scale, raw };
}

function decodeZigZagDeltas(bytes: Uint8Array | null): number[] {
  if (!bytes || bytes.length === 0) return [];
  const deltas: number[] = [];
  let i = 0;
  while (i < bytes.length) {
    let val = 0;
    let shift = 0;
    while (i < bytes.length) {
      const b = bytes[i++];
      val |= (b & 0x7f) << shift;
      if (!(b & 0x80)) break;
      shift += 7;
    }
    deltas.push((val >>> 1) ^ -(val & 1));
  }
  return deltas;
}

export function decodeProtoStrokePoints(buf: Uint8Array): StrokePoint[] {
  let i = 0;
  let xInfo: { start: number; scale: number; raw: Uint8Array | null } | null = null;
  let yInfo: { start: number; scale: number; raw: Uint8Array | null } | null = null;

  while (i < buf.length) {
    const keyRes = readVarint(buf, i);
    i = keyRes.nextIdx;
    const fieldNumber = keyRes.value >>> 3;
    const wireType = keyRes.value & 7;

    if (wireType === 2) {
      const lenRes = readVarint(buf, i);
      i = lenRes.nextIdx;
      const len = lenRes.value;
      const sub = buf.subarray(i, i + len);
      i += len;
      if (fieldNumber === 1) xInfo = parseAxis(sub);
      else if (fieldNumber === 2) yInfo = parseAxis(sub);
    } else if (wireType === 0) {
      const skip = readVarint(buf, i);
      i = skip.nextIdx;
    } else if (wireType === 5) {
      i += 4;
    } else if (wireType === 1) {
      i += 8;
    } else {
      break;
    }
  }

  if (!xInfo || !yInfo) return [];
  const xDeltas = decodeZigZagDeltas(xInfo.raw);
  const yDeltas = decodeZigZagDeltas(yInfo.raw);
  const count = Math.min(xDeltas.length, yDeltas.length);

  // Start at (start + deltas[0] * scale) — never emit a synthetic point at (start, start)
  // which previously produced a stray diagonal "\" slash artifact on ~10% of strokes.
  let curX = xInfo.start;
  let curY = yInfo.start;
  const pts: StrokePoint[] = [];
  for (let p = 0; p < count; p++) {
    curX += xDeltas[p] * xInfo.scale;
    curY += yDeltas[p] * yInfo.scale;
    pts.push({ x: curX, y: curY, pressure: 0.72 });
  }
  return pts;
}

function resolveFamily(familyId: number): StrokeFamily {
  switch (familyId) {
    case BRUSH_HIGHLIGHTER:
      return "HIGHLIGHTER";
    case BRUSH_MARKER:
      return "MARKER";
    case BRUSH_NEON_GLOW:
      return "NEON_GLOW";
    case BRUSH_PENCIL:
      return "PENCIL";
    default:
      return "PEN";
  }
}

function parseCanvasImageJson(json: string): CanvasImage | null {
  try {
    const parsed = JSON.parse(json) as Partial<CanvasImage>;
    if (!parsed.assetRef) return null;
    return {
      id: parsed.id || crypto.randomUUID(),
      type: parsed.type || "image",
      assetRef: parsed.assetRef,
      x: Number.isFinite(parsed.x) ? Number(parsed.x) : 0,
      y: Number.isFinite(parsed.y) ? Number(parsed.y) : 0,
      width: Number.isFinite(parsed.width) ? Number(parsed.width) : 400,
      height: Number.isFinite(parsed.height) ? Number(parsed.height) : 300,
      rotation: Number.isFinite(parsed.rotation) ? Number(parsed.rotation) : 0,
      zIndex: Number.isFinite(parsed.zIndex) ? Number(parsed.zIndex) : 0,
    };
  } catch {
    const str = (k: string) => json.match(new RegExp(`"${k}"\\s*:\\s*"(.*?)"`))?.[1];
    const num = (k: string, d: number) => {
      const v = json.match(new RegExp(`"${k}"\\s*:\\s*([0-9.-]+)`))?.[1];
      return v !== undefined ? parseFloat(v) : d;
    };
    const assetRef = str("assetRef");
    if (!assetRef) return null;
    return {
      id: str("id") || `img_${Math.random().toString(36).slice(2, 10)}`,
      type: str("type") || "image",
      assetRef,
      x: num("x", 0),
      y: num("y", 0),
      width: num("width", 400),
      height: num("height", 300),
      rotation: num("rotation", 0),
      zIndex: Math.trunc(num("zIndex", 0)),
    };
  }
}

function parseCanvasTextBoxJson(json: string): CanvasTextBox | null {
  const validFont = (f: string | undefined): FontStyleType =>
    f === "SERIF" || f === "MONOSPACE" ? f : "SANS";

  try {
    const p = JSON.parse(json) as Partial<CanvasTextBox>;
    return {
      id: p.id || `tb_${Math.random().toString(36).slice(2, 10)}`,
      type: p.type || "text",
      text: typeof p.text === "string" ? p.text : "",
      x: Number.isFinite(p.x) ? Number(p.x) : 0,
      y: Number.isFinite(p.y) ? Number(p.y) : 0,
      width: Number.isFinite(p.width) ? Number(p.width) : 280,
      height: Number.isFinite(p.height) ? Number(p.height) : 90,
      fontSizeSp: Number.isFinite(p.fontSizeSp) ? Number(p.fontSizeSp) : 18,
      fontStyle: validFont(p.fontStyle),
      isBold: Boolean(p.isBold),
      isItalic: Boolean(p.isItalic),
      isUnderline: Boolean(p.isUnderline),
      textColorArgb: Number.isFinite(p.textColorArgb) ? Number(p.textColorArgb) | 0 : -1,
      isFilled: Boolean(p.isFilled),
      fillColorArgb: Number.isFinite(p.fillColorArgb) ? Number(p.fillColorArgb) | 0 : 0x1affffff,
      isBordered: p.isBordered !== false,
      borderColorArgb: Number.isFinite(p.borderColorArgb) ? Number(p.borderColorArgb) | 0 : 0x40ffffff,
      rotation: Number.isFinite(p.rotation) ? Number(p.rotation) : 0,
      zIndex: Number.isFinite(p.zIndex) ? Number(p.zIndex) : 0,
    };
  } catch {
    return null;
  }
}

export interface ParseInkPageOptions {
  /** Override checksum failure strictly (default: true). */
  verifyChecksum?: boolean;
}

export async function parseInkPage(
  input: ArrayBuffer | Uint8Array,
  options: ParseInkPageOptions = {}
): Promise<ParsedInkPage> {
  const verifyChecksum = options.verifyChecksum !== false;
  const fullBytes = input instanceof Uint8Array ? input : new Uint8Array(input);
  if (fullBytes.byteLength < 8) {
    throw new Error(`Invalid .inkpage file: too short (${fullBytes.byteLength} bytes)`);
  }

  const fullView = new DataView(fullBytes.buffer, fullBytes.byteOffset, fullBytes.byteLength);
  const magic = fullView.getInt32(0, false);
  if (magic !== INKPAGE_MAGIC) {
    throw new Error(`Invalid .inkpage magic header: 0x${(magic >>> 0).toString(16).toUpperCase()}`);
  }

  const version = fullView.getInt32(4, false);
  if (version < 1 || version > MAX_SUPPORTED_VERSION) {
    throw new Error(`Unsupported .inkpage format version: ${version} (max ${MAX_SUPPORTED_VERSION})`);
  }

  let payloadBytes = fullBytes;
  if (version >= 3) {
    if (fullBytes.byteLength < 16) {
      throw new Error(`Invalid v${version} .inkpage file: missing CRC32 trailer`);
    }
    const contentLen = fullBytes.byteLength - 8;
    const expectedCrc = fullView.getBigInt64(contentLen, false);
    const computedCrc = BigInt(computeCrc32(fullBytes, 0, contentLen));
    if (verifyChecksum && expectedCrc !== computedCrc) {
      throw new Error(
        `Corrupted .inkpage checksum: expected ${expectedCrc.toString()}, computed ${computedCrc.toString()}`
      );
    }
    payloadBytes = fullBytes.subarray(0, contentLen);
  }

  const view = new DataView(payloadBytes.buffer, payloadBytes.byteOffset, payloadBytes.byteLength);
  const decoder = new TextDecoder("utf-8");
  let offset = 8;

  const ensureBytes = (n: number) => {
    if (offset + n > payloadBytes.byteLength) {
      throw new Error(`Unexpected end of .inkpage at offset ${offset} (need ${n} bytes)`);
    }
  };

  const readUTF = (): string => {
    ensureBytes(2);
    const len = view.getUint16(offset, false);
    offset += 2;
    ensureBytes(len);
    const str = decoder.decode(payloadBytes.subarray(offset, offset + len));
    offset += len;
    return str;
  };

  const readInt32 = (): number => {
    ensureBytes(4);
    const v = view.getInt32(offset, false);
    offset += 4;
    return v;
  };

  const readFloat32 = (): number => {
    ensureBytes(4);
    const v = view.getFloat32(offset, false);
    offset += 4;
    return v;
  };

  const readInt64Number = (): number => {
    ensureBytes(8);
    const v = view.getBigInt64(offset, false);
    offset += 8;
    return Number(v);
  };

  const readUint8 = (): number => {
    ensureBytes(1);
    return view.getUint8(offset++);
  };

  const pageId = readUTF();
  const notebookId = readUTF();
  const pageIndex = readInt32();
  const title = readUTF();
  const templateOrdinal = readInt32();
  const template: PaperTemplateName = PAPER_TEMPLATES[templateOrdinal] ?? "GRID";
  const createdAt = readInt64Number();
  const modifiedAt = readInt64Number();

  const strokeCount = readInt32();
  const strokes: ParsedStroke[] = [];
  const seenIds = new Set<string>();

  for (let i = 0; i < strokeCount; i++) {
    let strokeId = "";
    let family: StrokeFamily = "PEN";
    let colorArgb = 0xff000000 | 0;
    let size = 3;
    let epsilon = 0.1;

    if (version >= 3) {
      strokeId = readUTF();
      family = resolveFamily(readUint8());
      colorArgb = readInt32();
      size = readFloat32();
      epsilon = readFloat32();
    } else if (version === 2) {
      family = resolveFamily(readUint8());
      colorArgb = readInt32();
      size = readFloat32();
      epsilon = readFloat32();
    } else {
      colorArgb = readInt32();
      size = readFloat32();
      epsilon = readFloat32();
      const alpha = (colorArgb >>> 24) & 0xff;
      family = alpha <= 0x80 ? "HIGHLIGHTER" : "PEN";
    }

    const encodingType = readUint8();
    const payloadLen = readInt32();
    ensureBytes(payloadLen);
    const strokePayload = payloadBytes.subarray(offset, offset + payloadLen);
    offset += payloadLen;

    const resolvedId = strokeId || `stroke_${i}_${colorArgb}_${payloadLen}`;
    if (seenIds.has(resolvedId)) continue;
    seenIds.add(resolvedId);

    let points: StrokePoint[] = [];
    if (encodingType === ENCODING_NATIVE_INK_PROTO) {
      try {
        const inflated = await decompressGzip(strokePayload);
        points = decodeProtoStrokePoints(inflated);
      } catch {
        // Ignore single malformed stroke while preserving rest of page
        points = [];
      }
    } else {
      const rawView = new DataView(strokePayload.buffer, strokePayload.byteOffset, strokePayload.byteLength);
      let rOff = 0;
      if (rawView.byteLength >= 4) {
        const ptCount = rawView.getInt32(rOff, false);
        rOff += 4;
        for (let p = 0; p < ptCount && rOff + 36 <= rawView.byteLength; p++) {
          const x = rawView.getFloat32(rOff, false);
          const y = rawView.getFloat32(rOff + 4, false);
          // Skip elapsed (8), toolValue (4), strokeUnit (4)
          const pressure = rawView.getFloat32(rOff + 24, false);
          // Skip tilt (4), orientation (4)
          rOff += 36;
          points.push({
            x,
            y,
            pressure: pressure > 0 && pressure <= 2 ? Math.min(1.2, pressure) : 0.72,
          });
        }
      }
    }

    if (points.length > 0) {
      strokes.push({
        strokeId: resolvedId,
        family,
        colorArgb,
        size: size > 0 ? size : 3,
        epsilon,
        points,
      });
    }
  }

  const images: CanvasImage[] = [];
  const textBoxes: CanvasTextBox[] = [];

  if (version >= 4 && offset < payloadBytes.byteLength) {
    try {
      const imgCount = readInt32();
      for (let i = 0; i < imgCount; i++) {
        const json = readUTF();
        const img = parseCanvasImageJson(json);
        if (img) images.push(img);
      }
      if (offset < payloadBytes.byteLength) {
        const tbCount = readInt32();
        for (let i = 0; i < tbCount; i++) {
          const json = readUTF();
          const tb = parseCanvasTextBoxJson(json);
          if (tb) textBoxes.push(tb);
        }
      }
    } catch {
      // Forward compatibility safeguard
    }
  }

  return {
    version,
    pageId,
    notebookId,
    pageIndex,
    title,
    template,
    createdAt,
    modifiedAt,
    strokes,
    images,
    textBoxes,
  };
}

/**
 * Loads a local InkFlow backup archive (`.zip` / `.inkflow`) for offline viewing.
 * Supports both Cloud Sync export layouts and Android local backup ZIP layouts.
 */
export async function loadArchiveFile(file: File): Promise<LoadedArchiveData> {
  const zip = await JSZip.loadAsync(await file.arrayBuffer());
  const pagesByKey = new Map<string, Uint8Array>();
  const assetsByKey = new Map<string, Uint8Array>();
  let librarySnapshot: SyncLibrarySnapshot | null = null;

  const entries = Object.values(zip.files).filter((entry) => !entry.dir);

  for (const entry of entries) {
    const cleanName = entry.name.replace(/^\/+/, "").replace(/\\/g, "/");
    if (cleanName.endsWith("library.json") || cleanName.endsWith("manifest.json")) {
      try {
        const text = await entry.async("string");
        const parsed = JSON.parse(text) as Partial<SyncLibrarySnapshot>;
        if (Array.isArray(parsed.notebooks) && Array.isArray(parsed.pages)) {
          librarySnapshot = {
            version: parsed.version ?? 1,
            updatedAt: parsed.updatedAt ?? Date.now(),
            deviceId: parsed.deviceId ?? "local-archive",
            folders: Array.isArray(parsed.folders) ? parsed.folders : [],
            notebooks: parsed.notebooks,
            pages: parsed.pages,
          };
        }
      } catch {
        // Ignore unrelated JSON files
      }
    } else if (cleanName.endsWith(".inkpage")) {
      const bytes = await entry.async("uint8array");
      pagesByKey.set(cleanName, bytes);
    } else if (
      cleanName.includes("/assets/") ||
      cleanName.startsWith("assets/") ||
      /\.(webp|png|jpe?g)$/i.test(cleanName)
    ) {
      const bytes = await entry.async("uint8array");
      assetsByKey.set(cleanName, bytes);
      const baseName = cleanName.split("/").pop();
      if (baseName) assetsByKey.set(baseName, bytes);
    }
  }

  // Synthesize library snapshot if archive only contains loose .inkpage files
  if (!librarySnapshot) {
    const notebooksMap = new Map<string, SyncNotebookRecord>();
    const pages: SyncPageRecord[] = [];
    for (const [key, bytes] of pagesByKey.entries()) {
      try {
        const parsed = await parseInkPage(bytes, { verifyChecksum: false });
        if (!notebooksMap.has(parsed.notebookId)) {
          notebooksMap.set(parsed.notebookId, {
            notebookId: parsed.notebookId,
            folderId: null,
            title: parsed.notebookId === "default" ? file.name.replace(/\.(zip|inkflow)$/i, "") : parsed.notebookId,
            pageCount: 0,
            isStarred: false,
            createdAt: parsed.createdAt,
            modifiedAt: parsed.modifiedAt,
            iconKey: null,
            lastPageIndex: 0,
            pageLayoutMode: "NOTEBOOK_A4",
          });
        }
        const nb = notebooksMap.get(parsed.notebookId)!;
        nb.pageCount += 1;
        nb.modifiedAt = Math.max(nb.modifiedAt, parsed.modifiedAt);
        pages.push({
          pageId: parsed.pageId,
          notebookId: parsed.notebookId,
          pageIndex: parsed.pageIndex,
          title: parsed.title,
          template: parsed.template,
          strokeCount: parsed.strokes.length,
          createdAt: parsed.createdAt,
          modifiedAt: parsed.modifiedAt,
          isProblemPage: false,
          sourceUrl: null,
          difficulty: null,
          problemStatus: "Unsolved",
          timeTakenMinutes: 0,
          tags: "",
          approachSummary: "",
          timeComplexity: "",
          spaceComplexity: "",
          codeSnippet: "",
          codeLanguage: "Kotlin",
          revisitIntervalDays: 0,
          nextReviewTimestamp: 0,
          isDeleted: false,
          deletedAt: null,
          problemDescriptionHtml: null,
          testCasesJson: null,
        });
        // Re-index under canonical key too
        pagesByKey.set(`pages/${parsed.notebookId}/${parsed.pageId}.inkpage`, bytes);
        if (key !== `pages/${parsed.notebookId}/${parsed.pageId}.inkpage`) {
          // keep original too
        }
      } catch {
        // skip unreadable entry
      }
    }
    librarySnapshot = {
      version: 1,
      updatedAt: Date.now(),
      deviceId: "local-archive",
      folders: [],
      notebooks: Array.from(notebooksMap.values()),
      pages,
    };
  }

  return {
    sourceName: file.name,
    snapshot: librarySnapshot,
    pagesByKey,
    assetsByKey,
  };
}
