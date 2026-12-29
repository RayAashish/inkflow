import assert from "node:assert/strict";
import { test } from "node:test";
import { gzipSync } from "node:zlib";
import { build } from "esbuild";

// Bundle real production TypeScript modules with Vite's esbuild so tests run
// directly against the exact source files shipped to Vercel & Tauri.
async function loadModule(entryPath) {
  const result = await build({
    entryPoints: [entryPath],
    bundle: true,
    format: "esm",
    platform: "node",
    write: false,
  });
  const code = result.outputFiles[0].text;
  const dataUrl = `data:text/javascript;base64,${Buffer.from(code, "utf8").toString("base64")}`;
  return await import(dataUrl);
}

const { extractBaseTopicTitle, formatPageRangeSummary, groupPagesByTopic } = await loadModule(
  new URL("../src/ink/indexGrouping.ts", import.meta.url).pathname
);
const { computeCrc32, decodeProtoStrokePoints, parseInkPage, INKPAGE_MAGIC } = await loadModule(
  new URL("../src/ink/pageSerializer.ts", import.meta.url).pathname
);
const {
  A4_WIDTH,
  A4_HEIGHT,
  clampA4Pan,
  clampInfinitePan,
  classifyPageGeometry,
  zoomAroundPoint,
} = await loadModule(new URL("../src/ink/viewportPhysics.ts", import.meta.url).pathname);
const { ReadOnlySyncClient, isPersistentReaderToken } = await loadModule(
  new URL("../src/sync/syncClient.ts", import.meta.url).pathname
);

function createWriter() {
  const chunks = [];
  return {
    writeByte(v) {
      chunks.push(Buffer.from([v & 0xff]));
    },
    writeInt32(v) {
      const b = Buffer.alloc(4);
      b.writeInt32BE(v | 0, 0);
      chunks.push(b);
    },
    writeFloat32(v) {
      const b = Buffer.alloc(4);
      b.writeFloatBE(v, 0);
      chunks.push(b);
    },
    writeInt64(v) {
      const b = Buffer.alloc(8);
      b.writeBigInt64BE(BigInt(v), 0);
      chunks.push(b);
    },
    writeUTF(str) {
      const utf = Buffer.from(str, "utf8");
      const len = Buffer.alloc(2);
      len.writeUInt16BE(utf.length, 0);
      chunks.push(len, utf);
    },
    writeBytes(buf) {
      chunks.push(Buffer.from(buf));
    },
    toBuffer() {
      return Buffer.concat(chunks);
    },
  };
}

function encodeZigZagVarint(deltas) {
  const out = [];
  for (const d of deltas) {
    let zz = ((d << 1) ^ (d >> 31)) >>> 0;
    while (zz >= 0x80) {
      out.push((zz & 0x7f) | 0x80);
      zz >>>= 7;
    }
    out.push(zz);
  }
  return Buffer.from(out);
}

function encodeAxisProto(start, scale, deltas) {
  const raw = encodeZigZagVarint(deltas);
  const f1 = Buffer.concat([Buffer.from([0x0a, raw.length]), raw]);
  const f2 = Buffer.alloc(5);
  f2[0] = 0x15; // field 2, wire type 5 (fixed32)
  f2.writeFloatLE(scale, 1);
  const f3 = Buffer.alloc(5);
  f3[0] = 0x1d; // field 3, wire type 5 (fixed32)
  f3.writeFloatLE(start, 1);
  return Buffer.concat([f1, f2, f3]);
}

function buildSampleV4InkPage() {
  const w = createWriter();
  w.writeInt32(INKPAGE_MAGIC);
  w.writeInt32(4); // version
  w.writeUTF("pg_test_1");
  w.writeUTF("nb_dsa");
  w.writeInt32(2);
  w.writeUTF("Binary Trees (2)");
  w.writeInt32(2); // GRID
  w.writeInt64(1734800000000n);
  w.writeInt64(1734800050000n);

  // 5 strokes covering all 5 brush families (0..4)
  w.writeInt32(5);

  const rawPts = [
    [100, 200, 0.3],
    [150, 220, 0.9],
    [210, 240, 0.6],
  ];
  const makeRawPayload = () => {
    const pw = createWriter();
    pw.writeInt32(rawPts.length);
    for (const [x, y, p] of rawPts) {
      pw.writeFloat32(x);
      pw.writeFloat32(y);
      pw.writeInt64(10n);
      pw.writeInt32(1);
      pw.writeFloat32(0.1);
      pw.writeFloat32(p);
      pw.writeFloat32(0);
      pw.writeFloat32(0);
    }
    return pw.toBuffer();
  };

  // Stroke 0: PEN via gzipped protobuf (tests stray "\" fix!)
  const xAxis = encodeAxisProto(50, 2, [10, 5, 5]);
  const yAxis = encodeAxisProto(80, 1, [20, 10, -5]);
  const protoBuf = Buffer.concat([
    Buffer.from([0x0a, xAxis.length]),
    xAxis,
    Buffer.from([0x12, yAxis.length]),
    yAxis,
  ]);
  const gzProto = gzipSync(protoBuf);

  w.writeUTF("s_pen");
  w.writeByte(0); // PEN
  w.writeInt32(0xff111827 | 0);
  w.writeFloat32(4.0);
  w.writeFloat32(0.1);
  w.writeByte(0); // ENCODING_NATIVE_INK_PROTO
  w.writeInt32(gzProto.length);
  w.writeBytes(gzProto);

  // Strokes 1..4 via RAW stream
  const restFamilies = [
    ["s_hl", 1, 0x66facc15 | 0, 22.0],
    ["s_mk", 2, 0xff2563eb | 0, 8.0],
    ["s_neon", 3, 0xff06b6d4 | 0, 6.0],
    ["s_pencil", 4, 0xff334155 | 0, 3.5],
  ];
  const rawPayload = makeRawPayload();
  for (const [id, fam, color, size] of restFamilies) {
    w.writeUTF(id);
    w.writeByte(fam);
    w.writeInt32(color);
    w.writeFloat32(size);
    w.writeFloat32(0.1);
    w.writeByte(1); // ENCODING_RAW_INPUT_STREAM
    w.writeInt32(rawPayload.length);
    w.writeBytes(rawPayload);
  }

  // Section 4: Images (embedded PDF page_bg)
  w.writeInt32(1);
  w.writeUTF(
    JSON.stringify({
      id: "img_bg_1",
      type: "page_bg",
      assetRef: "pdf_page_1.webp",
      x: 0,
      y: 0,
      width: 2100,
      height: 2970,
      rotation: 0,
      zIndex: -1,
    })
  );

  // Section 5: TextBoxes
  w.writeInt32(1);
  w.writeUTF(
    JSON.stringify({
      id: "tb_1",
      type: "text",
      text: "O(N log N)\nMerge Sort",
      x: 120,
      y: 300,
      width: 400,
      height: 120,
      fontSizeSp: 20,
      fontStyle: "MONOSPACE",
      isBold: true,
      isItalic: false,
      isUnderline: true,
      textColorArgb: -1,
      isFilled: true,
      fillColorArgb: 0x33000000,
      isBordered: true,
      borderColorArgb: 0x66ffffff,
      rotation: 0,
      zIndex: 2,
    })
  );

  const payload = w.toBuffer();
  const crc = computeCrc32(payload);
  const trailer = Buffer.alloc(8);
  trailer.writeBigInt64BE(BigInt(crc), 0);
  return Buffer.concat([payload, trailer]);
}

test("indexGrouping extracts base titles and groups contiguous chapters", () => {
  assert.equal(extractBaseTopicTitle("Dynamic Programming (2)"), "Dynamic Programming");
  assert.equal(extractBaseTopicTitle("Graphs - Part 3"), "Graphs");
  assert.equal(extractBaseTopicTitle("Trees [Cont.]"), "Trees");
  assert.equal(extractBaseTopicTitle("   ", 4), "Untitled Topic (4)");

  assert.equal(formatPageRangeSummary([1, 2, 3, 5, 8, 9]), "01–03, 05, 08–09");

  const pages = [
    { pageId: "p1", pageIndex: 0, title: "Arrays" },
    { pageId: "p2", pageIndex: 1, title: "Arrays (2)" },
    { pageId: "p3", pageIndex: 2, title: "Trees" },
    { pageId: "p4", pageIndex: 3, title: "Arrays Cont." },
  ];
  const groups = groupPagesByTopic(pages);
  assert.equal(groups.length, 3);
  assert.equal(groups[0].baseTitle, "Arrays");
  assert.deepEqual(
    groups[0].entries.map((e) => e.displayNumber),
    [1, 2]
  );
  assert.equal(groups[1].baseTitle, "Trees");
  assert.equal(groups[2].baseTitle, "Arrays");
});

test("decodeProtoStrokePoints starts at start + delta[0]*scale (no stray slash)", () => {
  const xAxis = encodeAxisProto(100, 2, [5, 10, -3]);
  const yAxis = encodeAxisProto(200, 0.5, [4, 6, 2]);
  const protoBuf = Buffer.concat([
    Buffer.from([0x0a, xAxis.length]),
    xAxis,
    Buffer.from([0x12, yAxis.length]),
    yAxis,
  ]);
  const pts = decodeProtoStrokePoints(protoBuf);
  assert.equal(pts.length, 3);
  assert.deepEqual(
    pts.map((p) => [p.x, p.y]),
    [
      [110, 202],
      [130, 205],
      [124, 206],
    ]
  );
});

test("parseInkPage decodes v4 binary with CRC32, 5 brush families, page_bg, and textBox", async () => {
  const buf = buildSampleV4InkPage();
  const parsed = await parseInkPage(buf);

  assert.equal(parsed.version, 4);
  assert.equal(parsed.pageId, "pg_test_1");
  assert.equal(parsed.notebookId, "nb_dsa");
  assert.equal(parsed.pageIndex, 2);
  assert.equal(parsed.title, "Binary Trees (2)");
  assert.equal(parsed.template, "GRID");

  assert.deepEqual(
    parsed.strokes.map((s) => s.family),
    ["PEN", "HIGHLIGHTER", "MARKER", "NEON_GLOW", "PENCIL"]
  );
  // Protobuf pen stroke check (no stray (50,80) point)
  assert.equal(parsed.strokes[0].points.length, 3);
  assert.equal(parsed.strokes[0].points[0].x, 70);
  assert.equal(parsed.strokes[0].points[0].y, 100);
  assert.equal(parsed.strokes[0].points[1].x, 80);
  assert.equal(parsed.strokes[0].points[1].y, 110);

  // Raw pressure check
  assert.ok(Math.abs(parsed.strokes[1].points[1].pressure - 0.9) < 0.001);

  // v4 embedded PDF page_bg image
  assert.equal(parsed.images.length, 1);
  assert.equal(parsed.images[0].type, "page_bg");
  assert.equal(parsed.images[0].assetRef, "pdf_page_1.webp");
  assert.equal(parsed.images[0].width, 2100);
  assert.equal(parsed.images[0].height, 2970);

  // v4 rich textBox
  assert.equal(parsed.textBoxes.length, 1);
  assert.equal(parsed.textBoxes[0].fontStyle, "MONOSPACE");
  assert.equal(parsed.textBoxes[0].isBold, true);
  assert.equal(parsed.textBoxes[0].isUnderline, true);
  assert.equal(parsed.textBoxes[0].text, "O(N log N)\nMerge Sort");
});

test("parseInkPage rejects corrupted CRC32 checksum", async () => {
  const buf = Buffer.from(buildSampleV4InkPage());
  buf[12] ^= 0xff; // tamper metadata byte
  await assert.rejects(() => parseInkPage(buf), /checksum/i);
});

test("viewportPhysics clamps A4 pages strictly inside reading area", () => {
  // Narrower & shorter than viewport including margins -> always centered (0)
  const centered = clampA4Pan(400, -300, 600, 600, 1000, 800, 24, 64);
  assert.deepEqual(centered, { x: 0, y: 0 });

  // Slightly tall with floating bar margin clearance -> allows only the 14px clearance
  const clearance = clampA4Pan(400, -300, 600, 700, 1000, 800, 24, 64);
  assert.deepEqual(clearance, { x: 0, y: -14 });

  // Wider than viewport -> cannot pull page edge into empty void
  const clamped = clampA4Pan(2000, -2000, 1600, 2000, 1000, 800, 24, 64);
  assert.equal(clamped.x, (1600 - 1000) * 0.5 + 24);
  assert.equal(clamped.y, -((2000 - 800) * 0.5 + 64));
});

test("viewportPhysics allows free-roaming pan on Infinite pages while keeping anchor reachable", () => {
  const free = clampInfinitePan(900, 600, 2400, 2000, 1000, 800, 180);
  assert.deepEqual(free, { x: 900, y: 600 });
});

test("viewportPhysics zoomAroundPoint pins cursor focal coordinate", () => {
  const next = zoomAroundPoint(1, 2, 0, 0, 600, 400, 500, 400);
  assert.deepEqual(next, { x: -100, y: 0 });
});

test("classifyPageGeometry distinguishes fixed A4 vs overflowing Infinite pages", () => {
  const a4Page = {
    strokes: [{ points: [{ x: 100, y: 100 }, { x: 1800, y: 2400 }] }],
    images: [],
    textBoxes: [],
  };
  const a4Geo = classifyPageGeometry(a4Page, "BOOK_INFINITE");
  assert.equal(a4Geo.isInfinite, false);
  assert.equal(a4Geo.width, A4_WIDTH);
  assert.equal(a4Geo.height, A4_HEIGHT);

  const infPage = {
    strokes: [{ points: [{ x: -300, y: 100 }, { x: 3400, y: 3600 }] }],
    images: [],
    textBoxes: [],
  };
  const infGeo = classifyPageGeometry(infPage, "BOOK_INFINITE");
  assert.equal(infGeo.isInfinite, true);
  assert.ok(infGeo.width > A4_WIDTH);
  assert.ok(infGeo.height > A4_HEIGHT);
});

test("ReadOnlySyncClient persists and prefers 90-day reader sessions across reloads", async () => {
  const kv = new Map();
  const memStorage = {
    async kvGet(k) { return kv.get(k) ?? null; },
    async kvSet(k, v) { kv.set(k, v); },
    async kvDelete(k) { kv.delete(k); },
    async blobGet() { return null; },
    async blobSet() {},
    async blobDelete() {},
    async clearAll() { kv.clear(); },
  };
  const ls = new Map();
  globalThis.localStorage = {
    getItem: (k) => ls.get(k) ?? null,
    setItem: (k, v) => ls.set(k, String(v)),
    removeItem: (k) => ls.delete(k),
  };

  const token = "ifsr_" + "z".repeat(43);
  assert.equal(isPersistentReaderToken(token), true);
  assert.equal(isPersistentReaderToken("eyJ.google.jwt"), false);

  const client = new ReadOnlySyncClient(memStorage, "https://example.test");
  const persistent = {
    idToken: token,
    email: "user@example.com",
    name: "User",
    picture: null,
    expMs: Date.now() + 90 * 86_400_000,
    sessionKind: "reader_session",
  };
  await client.saveSession(persistent);

  // Sync restore works immediately without waiting on IndexedDB
  const syncRestored = client.loadPersistedSessionSync();
  assert.equal(syncRestored?.idToken, token);

  // If IndexedDB only has a stale short-lived Google token, loader prefers persistent localStorage session
  await memStorage.kvSet("auth.session", {
    idToken: "eyJ.short.google",
    email: "user@example.com",
    name: "User",
    picture: null,
    expMs: Date.now() + 3600_000,
  });
  const loaded = await client.loadPersistedSession();
  assert.equal(loaded?.idToken, token);

  // Explicit sign-out wipes both stores
  await client.saveSession(null);
  assert.equal(client.loadPersistedSessionSync(), null);
  assert.equal(await client.loadPersistedSession(), null);
});
