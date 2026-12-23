import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowLeft,
  BookOpen,
  ChevronLeft,
  ChevronRight,
  Code2,
  Compass,
  ExternalLink,
  HelpCircle,
  Maximize2,
  MoonStar,
  RefreshCw,
  ScrollText,
  StickyNote,
  X,
} from "lucide-react";
import { renderInkPageToCanvas } from "../ink/renderA4Page";
import {
  A4_HEIGHT,
  A4_WIDTH,
  clampA4Pan,
  clampInfinitePan,
  classifyPageGeometry,
  computeFitScale,
  zoomAroundPoint,
  type PageGeometry,
} from "../ink/viewportPhysics";
import type {
  EyeComfortLevel,
  LiveConnectionState,
  ParsedInkPage,
  ReadingModeStyle,
  SyncNotebookRecord,
  SyncPageRecord,
  ThemeId,
} from "../types/models";
import { EyeComfortButton, ThemeSwitcher } from "./ThemeSwitcher";

export interface CachedPagePayload {
  parsed: ParsedInkPage;
  images: Map<string, HTMLImageElement>;
}

interface PageReaderProps {
  notebook: SyncNotebookRecord;
  pages: SyncPageRecord[];
  activePageId: string;
  theme: ThemeId;
  eyeComfort: EyeComfortLevel;
  readingModeStyle: ReadingModeStyle;
  dimPdfInDark: boolean;
  connectionState: LiveConnectionState;
  isArchiveMode: boolean;
  pageCacheVersion: number;
  loadPageData: (pageId: string) => Promise<CachedPagePayload>;
  getCachedPage: (pageId: string) => CachedPagePayload | null;
  prefetchPage: (pageId: string) => void;
  onChangeTheme: (theme: ThemeId) => void;
  onCycleEyeComfort: () => void;
  onChangeReadingMode: (style: ReadingModeStyle) => void;
  onToggleDimPdf: () => void;
  onBackToLibrary: () => void;
  onOpenIndex: () => void;
  onActivePageChange: (pageId: string) => void;
}

function sanitizeProblemHtml(rawHtml: string): string {
  const parser = new DOMParser();
  const doc = parser.parseFromString(rawHtml, "text/html");
  doc.querySelectorAll("script, style, iframe, object, embed, link, meta").forEach((el) => el.remove());

  const walker = doc.createTreeWalker(doc.body, NodeFilter.SHOW_ELEMENT);
  let node = walker.nextNode();
  while (node) {
    const el = node as Element;
    for (const attr of Array.from(el.attributes)) {
      const name = attr.name.toLowerCase();
      const val = attr.value.trim().toLowerCase();
      if (name.startsWith("on") || name === "style") {
        el.removeAttribute(attr.name);
      } else if ((name === "href" || name === "src") && val.startsWith("javascript:")) {
        el.removeAttribute(attr.name);
      }
    }
    if (el.tagName.toLowerCase() === "a") {
      el.setAttribute("target", "_blank");
      el.setAttribute("rel", "noopener noreferrer");
    }
    node = walker.nextNode();
  }
  return doc.body.innerHTML;
}

/** Individual lazy-rendered sheet for continuous Scroll (PDF) mode. */
const ScrollPageSheet: React.FC<{
  pageMeta: SyncPageRecord;
  pageNumber: number;
  totalPages: number;
  theme: ThemeId;
  notebookLayoutMode: string;
  dimPdfInDark: boolean;
  displayWidth: number;
  cacheVersion: number;
  loadPageData: (pageId: string) => Promise<CachedPagePayload>;
  getCachedPage: (pageId: string) => CachedPagePayload | null;
  onEnterFullView: (pageId: string) => void;
}> = ({
  pageMeta,
  pageNumber,
  totalPages,
  theme,
  notebookLayoutMode,
  dimPdfInDark,
  displayWidth,
  cacheVersion,
  loadPageData,
  getCachedPage,
  onEnterFullView,
}) => {
  const hostRef = useRef<HTMLDivElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [payload, setPayload] = useState<CachedPagePayload | null>(() => getCachedPage(pageMeta.pageId));
  const [inView, setInView] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const el = hostRef.current;
    if (!el) return;
    const io = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) {
          setInView(true);
        }
      },
      { rootMargin: "900px 0px" }
    );
    io.observe(el);
    return () => io.disconnect();
  }, []);

  useEffect(() => {
    const fresh = getCachedPage(pageMeta.pageId);
    if (fresh) {
      setPayload(fresh);
      setError(null);
      return;
    }
    if (!inView) return;
    let cancelled = false;
    setError(null);
    loadPageData(pageMeta.pageId)
      .then((data) => {
        if (!cancelled) setPayload(data);
      })
      .catch((err) => {
        if (!cancelled) setError(err instanceof Error ? err.message : "Failed to load page");
      });
    return () => {
      cancelled = true;
    };
  }, [inView, pageMeta.pageId, cacheVersion, getCachedPage, loadPageData]);

  const geometry = useMemo<PageGeometry>(() => {
    if (!payload) {
      return { minX: 0, minY: 0, width: A4_WIDTH, height: A4_HEIGHT, isInfinite: false, contentBounds: null };
    }
    return classifyPageGeometry(payload.parsed, notebookLayoutMode);
  }, [payload, notebookLayoutMode]);

  const aspect = geometry.height / Math.max(1, geometry.width);
  const sheetW = geometry.isInfinite ? Math.min(displayWidth * 1.18, 1280) : displayWidth;
  const sheetH = sheetW * aspect;
  const isNotebookStyle = notebookLayoutMode !== "INFINITE";

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas || !payload) return;
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    const rasterScale = (sheetW * dpr) / Math.max(1, geometry.width);
    renderInkPageToCanvas(
      canvas,
      payload.parsed,
      {
        theme,
        isNotebookStyle,
        pageTitle: pageMeta.title || payload.parsed.title,
        pageNumberText: `${pageNumber} / ${totalPages}`,
        canTurnNext: pageNumber < totalPages,
        canTurnPrev: pageNumber > 1,
        loadedImages: payload.images,
        notebookLayoutMode,
        dimEmbeddedPdfInDark: dimPdfInDark,
      },
      rasterScale
    );
  }, [
    payload,
    theme,
    isNotebookStyle,
    pageMeta.title,
    pageNumber,
    totalPages,
    sheetW,
    geometry.width,
    notebookLayoutMode,
    dimPdfInDark,
  ]);

  const remainingLayers = Math.min(3, Math.max(0, totalPages - pageNumber));

  return (
    <div
      ref={hostRef}
      data-page-id={pageMeta.pageId}
      className={`scroll-sheet-wrap ${remainingLayers > 0 && !geometry.isInfinite ? `stack-depth-${remainingLayers}` : ""}`}
      style={{ width: `${sheetW}px`, minHeight: `${sheetH}px` }}
    >
      {geometry.isInfinite && (
        <button
          type="button"
          className="infinite-open-pill"
          onClick={() => onEnterFullView(pageMeta.pageId)}
          title="Open Infinite Canvas in free-roam Page mode"
        >
          <Compass size={13} /> ∞ Infinite Canvas — Open Free-Roam
        </button>
      )}
      {payload ? (
        <canvas
          ref={canvasRef}
          className="paper-canvas"
          style={{ width: `${sheetW}px`, height: `${sheetH}px` }}
        />
      ) : error ? (
        <div className="scroll-sheet-placeholder">
          <span>{error}</span>
          <button
            type="button"
            className="bar-btn"
            onClick={() => {
              setError(null);
              void loadPageData(pageMeta.pageId).then(setPayload).catch((e) => setError(String(e)));
            }}
          >
            Retry
          </button>
        </div>
      ) : (
        <div className="scroll-sheet-placeholder">
          <RefreshCw size={18} className="spin" />
          <span>Loading page {pageNumber}…</span>
        </div>
      )}
    </div>
  );
};

export const PageReader: React.FC<PageReaderProps> = ({
  notebook,
  pages,
  activePageId,
  theme,
  eyeComfort,
  readingModeStyle,
  dimPdfInDark,
  connectionState,
  isArchiveMode,
  pageCacheVersion,
  loadPageData,
  getCachedPage,
  prefetchPage,
  onChangeTheme,
  onCycleEyeComfort,
  onChangeReadingMode,
  onToggleDimPdf,
  onBackToLibrary,
  onOpenIndex,
  onActivePageChange,
}) => {
  const viewportRef = useRef<HTMLDivElement | null>(null);
  const scrollHostRef = useRef<HTMLDivElement | null>(null);
  const stageRef = useRef<HTMLDivElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const railActiveRef = useRef<HTMLButtonElement | null>(null);

  const [focusMode, setFocusMode] = useState(false);
  const [showProblemDrawer, setShowProblemDrawer] = useState(false);
  const [showJumpModal, setShowJumpModal] = useState(false);
  const [jumpInput, setJumpInput] = useState("");
  const [showShortcuts, setShowShortcuts] = useState(false);
  const [flipDir, setFlipDir] = useState<"none" | "next" | "prev">("none");

  // Single-page mode active payload & backing canvas raster quality
  const [singlePayload, setSinglePayload] = useState<CachedPagePayload | null>(() => getCachedPage(activePageId));
  const [isLoadingSingle, setIsLoadingSingle] = useState(false);
  const [singleError, setSingleError] = useState<string | null>(null);
  const [displayZoom, setDisplayZoom] = useState(0.42);
  const [rasterScale, setRasterScale] = useState(0.65);
  const [scrollZoomFactor, setScrollZoomFactor] = useState(1);
  const [viewportSize, setViewportSize] = useState({ w: 1000, h: 720 });
  const [minimapVp, setMinimapVp] = useState({ left: 0, top: 0, w: 1, h: 1 });

  // Imperative spring/damped transform state (60/120fps with zero React re-renders per wheel frame)
  const targetRef = useRef({ zoom: 0.42, panX: 0, panY: 0 });
  const currentRef = useRef({ zoom: 0.42, panX: 0, panY: 0 });
  const rafRef = useRef<number | null>(null);
  const lastFrameTimeRef = useRef<number>(0);
  const rasterTimerRef = useRef<number | null>(null);
  const dragRef = useRef<{ startX: number; startY: number; origPanX: number; origPanY: number } | null>(null);
  const pinchRef = useRef<{ startDist: number; startZoom: number; midX: number; midY: number } | null>(null);
  const swipeFlipRef = useRef<{ startX: number; startY: number } | null>(null);

  const sortedPages = useMemo(
    () => [...pages].sort((a, b) => a.pageIndex - b.pageIndex),
    [pages]
  );

  const currentIdx = Math.max(
    0,
    sortedPages.findIndex((p) => p.pageId === activePageId)
  );
  const pageMeta = sortedPages[currentIdx];
  const hasPrev = currentIdx > 0;
  const hasNext = currentIdx < sortedPages.length - 1;
  const isNotebookStyle = notebook.pageLayoutMode !== "INFINITE";

  // Keep current page's neighbors prefetched silently for 0ms instant turns
  useEffect(() => {
    if (sortedPages[currentIdx + 1]) prefetchPage(sortedPages[currentIdx + 1].pageId);
    if (sortedPages[currentIdx - 1]) prefetchPage(sortedPages[currentIdx - 1].pageId);
  }, [currentIdx, sortedPages, prefetchPage]);

  // Auto-scroll thumbnail rail to keep active page card centered
  useEffect(() => {
    railActiveRef.current?.scrollIntoView({ behavior: "smooth", block: "nearest" });
  }, [activePageId]);

  // Observe container size cleanly
  useEffect(() => {
    const updateSize = () => {
      const vp = viewportRef.current ?? scrollHostRef.current;
      if (!vp) return;
      setViewportSize({ w: vp.clientWidth, h: vp.clientHeight });
    };
    updateSize();
    window.addEventListener("resize", updateSize);
    return () => window.removeEventListener("resize", updateSize);
  }, [focusMode, readingModeStyle]);

  // Load active page for single-page mode
  useEffect(() => {
    if (readingModeStyle !== "page") return;
    const cached = getCachedPage(activePageId);
    if (cached) {
      setSinglePayload(cached);
      setSingleError(null);
      setIsLoadingSingle(false);
      return;
    }
    let cancelled = false;
    setIsLoadingSingle(true);
    setSingleError(null);
    loadPageData(activePageId)
      .then((data) => {
        if (!cancelled) {
          setSinglePayload(data);
          setIsLoadingSingle(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setSingleError(err instanceof Error ? err.message : "Failed to load page.");
          setIsLoadingSingle(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [readingModeStyle, activePageId, pageCacheVersion, getCachedPage, loadPageData]);

  // Geometry classifies normal A4 (clamped PDF) vs Infinite Canvas (free-roam)
  const geometry = useMemo<PageGeometry>(() => {
    if (!singlePayload) {
      return { minX: 0, minY: 0, width: A4_WIDTH, height: A4_HEIGHT, isInfinite: false, contentBounds: null };
    }
    return classifyPageGeometry(singlePayload.parsed, notebook.pageLayoutMode);
  }, [singlePayload, notebook.pageLayoutMode]);

  const baseFitWidth = useMemo(() => {
    const vpW = Math.max(260, viewportSize.w - (viewportSize.w < 720 ? 28 : 80));
    const vpH = Math.max(260, viewportSize.h - 110);
    return computeFitScale(
      viewportSize.w < 640 ? "page" : "width",
      geometry.width,
      geometry.height,
      vpW,
      vpH,
      0,
      0
    );
  }, [viewportSize.w, viewportSize.h, geometry.width, geometry.height]);

  const minZoom = geometry.isInfinite ? 0.1 : Math.max(0.18, baseFitWidth * 0.55);
  const maxZoom = geometry.isInfinite ? 3.2 : Math.max(1.8, baseFitWidth * 4.0);

  const clampPan = useCallback(
    (panX: number, panY: number, zoom: number) => {
      const renderedW = geometry.width * zoom;
      const renderedH = geometry.height * zoom;
      const vp = viewportRef.current;
      const vpW = vp?.clientWidth ?? viewportSize.w;
      const vpH = vp?.clientHeight ?? viewportSize.h;
      return geometry.isInfinite
        ? clampInfinitePan(panX, panY, renderedW, renderedH, vpW, vpH, 160)
        : clampA4Pan(panX, panY, renderedW, renderedH, vpW, vpH, 28, 72);
    },
    [geometry.width, geometry.height, geometry.isInfinite, viewportSize.w, viewportSize.h]
  );

  const scheduleRasterRefresh = useCallback((zoomVal: number) => {
    if (rasterTimerRef.current !== null) window.clearTimeout(rasterTimerRef.current);
    rasterTimerRef.current = window.setTimeout(() => {
      const dpr = Math.min(2, window.devicePixelRatio || 1);
      setRasterScale(Math.max(0.45, Math.min(1.6, zoomVal * dpr * 1.15)));
      setDisplayZoom(zoomVal);
    }, 170);
  }, []);

  // Keep track of the zoom scale that the <canvas> CSS box is currently sized at
  const baseRasterZoomRef = useRef(0.42);

  const updateMinimapViewport = useCallback(() => {
    if (!geometry.isInfinite || !viewportRef.current) return;
    const vpW = viewportRef.current.clientWidth;
    const vpH = viewportRef.current.clientHeight;
    const { zoom, panX, panY } = currentRef.current;
    const rw = geometry.width * zoom;
    const rh = geometry.height * zoom;
    const viewLeft = (rw * 0.5 - panX - vpW * 0.5) / rw;
    const viewTop = (rh * 0.5 - panY - vpH * 0.5) / rh;
    setMinimapVp({
      left: Math.max(0, Math.min(1, viewLeft)),
      top: Math.max(0, Math.min(1, viewTop)),
      w: Math.max(0.04, Math.min(1, vpW / rw)),
      h: Math.max(0.04, Math.min(1, vpH / rh)),
    });
  }, [geometry.isInfinite, geometry.width, geometry.height]);

  const startAnimationLoop = useCallback(() => {
    if (rafRef.current !== null) return;
    lastFrameTimeRef.current = performance.now();

    const tick = (now: number) => {
      const dt = Math.min(0.05, Math.max(0.001, (now - lastFrameTimeRef.current) / 1000));
      lastFrameTimeRef.current = now;
      const alpha = 1 - Math.exp(-18 * dt);

      const cur = currentRef.current;
      const tgt = targetRef.current;
      cur.zoom += (tgt.zoom - cur.zoom) * alpha;
      cur.panX += (tgt.panX - cur.panX) * alpha;
      cur.panY += (tgt.panY - cur.panY) * alpha;

      const stage = stageRef.current;
      if (stage) {
        const s = cur.zoom / Math.max(0.01, baseRasterZoomRef.current);
        stage.style.transform = `translate3d(${cur.panX.toFixed(2)}px, ${cur.panY.toFixed(2)}px, 0) scale(${s.toFixed(4)})`;
      }
      if (geometry.isInfinite) {
        updateMinimapViewport();
      }

      const settled =
        Math.abs(tgt.zoom - cur.zoom) < 0.0008 &&
        Math.abs(tgt.panX - cur.panX) < 0.35 &&
        Math.abs(tgt.panY - cur.panY) < 0.35;

      if (settled) {
        cur.zoom = tgt.zoom;
        cur.panX = tgt.panX;
        cur.panY = tgt.panY;
        if (stage) {
          const s = cur.zoom / Math.max(0.01, baseRasterZoomRef.current);
          stage.style.transform = `translate3d(${cur.panX.toFixed(2)}px, ${cur.panY.toFixed(2)}px, 0) scale(${s.toFixed(4)})`;
        }
        rafRef.current = null;
        return;
      }
      rafRef.current = requestAnimationFrame(tick);
    };
    rafRef.current = requestAnimationFrame(tick);
  }, [geometry.isInfinite, updateMinimapViewport]);

  const setViewportTarget = useCallback(
    (nextZoom: number, nextPanX: number, nextPanY: number, immediate = false) => {
      const z = Math.min(maxZoom, Math.max(minZoom, nextZoom));
      const clamped = clampPan(nextPanX, nextPanY, z);
      targetRef.current = { zoom: z, panX: clamped.x, panY: clamped.y };
      if (immediate) {
        currentRef.current = { zoom: z, panX: clamped.x, panY: clamped.y };
        baseRasterZoomRef.current = z;
        if (stageRef.current) {
          stageRef.current.style.transform = `translate3d(${clamped.x.toFixed(2)}px, ${clamped.y.toFixed(2)}px, 0) scale(1)`;
        }
        const dpr = Math.min(2, window.devicePixelRatio || 1);
        setRasterScale(Math.max(0.45, Math.min(1.6, z * dpr * 1.15)));
        setDisplayZoom(z);
        updateMinimapViewport();
      } else {
        setDisplayZoom(z);
        scheduleRasterRefresh(z);
        startAnimationLoop();
      }
    },
    [maxZoom, minZoom, clampPan, scheduleRasterRefresh, startAnimationLoop, updateMinimapViewport]
  );

  // Sync base raster CSS dimensions when settled rasterScale updates
  useEffect(() => {
    if (readingModeStyle !== "page") return;
    const settledZoom = targetRef.current.zoom;
    baseRasterZoomRef.current = settledZoom;
    if (stageRef.current) {
      stageRef.current.style.transform = `translate3d(${currentRef.current.panX.toFixed(2)}px, ${currentRef.current.panY.toFixed(2)}px, 0) scale(1)`;
    }
  }, [rasterScale, readingModeStyle]);

  // Reset cleanly on page change or geometry classification change
  useEffect(() => {
    if (readingModeStyle !== "page") return;
    const vpH = viewportRef.current?.clientHeight ?? viewportSize.h;
    const renderedH = geometry.height * baseFitWidth;
    // Start aligned nicely at top of page when Fit Width makes A4 taller than viewport
    const initialY = renderedH > vpH - 120 ? (renderedH - vpH) * 0.5 + 32 : 0;
    setViewportTarget(baseFitWidth, 0, initialY, true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activePageId, readingModeStyle, geometry.width, geometry.height, geometry.isInfinite]);

  // Draw single-page canvas whenever payload / theme / settled zoom updates
  useEffect(() => {
    if (readingModeStyle !== "page") return;
    const canvas = canvasRef.current;
    if (!canvas || !singlePayload) return;
    renderInkPageToCanvas(
      canvas,
      singlePayload.parsed,
      {
        theme,
        isNotebookStyle,
        pageTitle: pageMeta?.title || singlePayload.parsed.title,
        pageNumberText: `${currentIdx + 1} / ${sortedPages.length}`,
        canTurnNext: hasNext,
        canTurnPrev: hasPrev,
        loadedImages: singlePayload.images,
        notebookLayoutMode: notebook.pageLayoutMode,
        dimEmbeddedPdfInDark: dimPdfInDark,
      },
      rasterScale
    );
  }, [
    readingModeStyle,
    singlePayload,
    theme,
    isNotebookStyle,
    pageMeta?.title,
    currentIdx,
    sortedPages.length,
    hasNext,
    hasPrev,
    notebook.pageLayoutMode,
    dimPdfInDark,
    rasterScale,
  ]);

  // Track active page automatically while scrolling in Scroll (PDF) mode
  useEffect(() => {
    if (readingModeStyle !== "scroll" || !scrollHostRef.current) return;
    const host = scrollHostRef.current;
    const nodes = host.querySelectorAll<HTMLElement>("[data-page-id]");
    if (nodes.length === 0) return;

    const ratios = new Map<string, number>();
    const io = new IntersectionObserver(
      (entries) => {
        for (const e of entries) {
          const pid = (e.target as HTMLElement).dataset.pageId;
          if (pid) ratios.set(pid, e.intersectionRatio);
        }
        let bestId: string | null = null;
        let bestScore = 0;
        for (const [pid, ratio] of ratios.entries()) {
          if (ratio > bestScore) {
            bestScore = ratio;
            bestId = pid;
          }
        }
        if (bestId && bestId !== activePageId && bestScore > 0.15) {
          onActivePageChange(bestId);
        }
      },
      { root: host, threshold: [0, 0.15, 0.35, 0.55, 0.75] }
    );
    nodes.forEach((n) => io.observe(n));
    return () => io.disconnect();
  }, [readingModeStyle, sortedPages, activePageId, onActivePageChange]);

  const jumpToPage = useCallback(
    (pageId: string, dir: "next" | "prev" | "none" = "none") => {
      if (dir !== "none" && readingModeStyle === "page") {
        setFlipDir(dir);
        window.setTimeout(() => setFlipDir("none"), 260);
      }
      onActivePageChange(pageId);
      if (readingModeStyle === "scroll") {
        const el = scrollHostRef.current?.querySelector<HTMLElement>(`[data-page-id="${pageId}"]`);
        el?.scrollIntoView({ behavior: "smooth", block: "start" });
      }
    },
    [readingModeStyle, onActivePageChange]
  );

  // Scroll to initial activePage when entering Scroll mode
  useEffect(() => {
    if (readingModeStyle !== "scroll") return;
    const id = window.setTimeout(() => {
      const el = scrollHostRef.current?.querySelector<HTMLElement>(`[data-page-id="${activePageId}"]`);
      el?.scrollIntoView({ behavior: "auto", block: "start" });
    }, 30);
    return () => window.clearTimeout(id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [readingModeStyle]);

  const goPrev = useCallback(() => {
    if (!hasPrev) return;
    jumpToPage(sortedPages[currentIdx - 1].pageId, "prev");
  }, [hasPrev, sortedPages, currentIdx, jumpToPage]);

  const goNext = useCallback(() => {
    if (!hasNext) return;
    jumpToPage(sortedPages[currentIdx + 1].pageId, "next");
  }, [hasNext, sortedPages, currentIdx, jumpToPage]);

  const zoomStep = useCallback(
    (factor: number) => {
      if (readingModeStyle === "scroll") {
        setScrollZoomFactor((z) => Math.min(2.4, Math.max(0.6, +(z * factor).toFixed(3))));
        return;
      }
      const nextZ = targetRef.current.zoom * factor;
      const vp = viewportRef.current;
      if (!vp) {
        setViewportTarget(nextZ, targetRef.current.panX, targetRef.current.panY);
        return;
      }
      const pt = zoomAroundPoint(
        targetRef.current.zoom,
        Math.min(maxZoom, Math.max(minZoom, nextZ)),
        targetRef.current.panX,
        targetRef.current.panY,
        vp.clientWidth * 0.5,
        vp.clientHeight * 0.5,
        vp.clientWidth * 0.5,
        vp.clientHeight * 0.5
      );
      setViewportTarget(nextZ, pt.x, pt.y);
    },
    [readingModeStyle, setViewportTarget, maxZoom, minZoom]
  );

  const resetFit = useCallback(
    (mode: "width" | "page" = "width") => {
      if (readingModeStyle === "scroll") {
        setScrollZoomFactor(1);
        return;
      }
      const vp = viewportRef.current;
      const fit = computeFitScale(
        mode,
        geometry.width,
        geometry.height,
        vp?.clientWidth ?? viewportSize.w,
        vp?.clientHeight ?? viewportSize.h,
        viewportSize.w < 720 ? 28 : 80,
        110
      );
      const vpH = vp?.clientHeight ?? viewportSize.h;
      const initialY = mode === "width" && geometry.height * fit > vpH - 120
        ? (geometry.height * fit - vpH) * 0.5 + 32
        : 0;
      setViewportTarget(fit, 0, initialY);
    },
    [readingModeStyle, geometry.width, geometry.height, viewportSize.w, viewportSize.h, setViewportTarget]
  );

  // Wheel / trackpad pinch zoom handler (non-passive so Ctrl+wheel zooms smoothly without browser zoom)
  useEffect(() => {
    if (readingModeStyle !== "page") return;
    const vp = viewportRef.current;
    if (!vp) return;

    const onWheel = (e: WheelEvent) => {
      // Always stop horizontal macOS trackpad back-swipe from exiting the site!
      if (Math.abs(e.deltaX) > Math.abs(e.deltaY)) {
        e.preventDefault();
      }
      if (e.ctrlKey || e.metaKey) {
        e.preventDefault();
        const factor = Math.exp(-e.deltaY * 0.0085);
        const nextZ = Math.min(maxZoom, Math.max(minZoom, targetRef.current.zoom * factor));
        const rect = vp.getBoundingClientRect();
        const nextPan = zoomAroundPoint(
          targetRef.current.zoom,
          nextZ,
          targetRef.current.panX,
          targetRef.current.panY,
          e.clientX - rect.left,
          e.clientY - rect.top,
          rect.width * 0.5,
          rect.height * 0.5
        );
        setViewportTarget(nextZ, nextPan.x, nextPan.y);
      } else {
        e.preventDefault();
        setViewportTarget(
          targetRef.current.zoom,
          targetRef.current.panX - e.deltaX,
          targetRef.current.panY - e.deltaY
        );
      }
    };

    vp.addEventListener("wheel", onWheel, { passive: false });
    return () => vp.removeEventListener("wheel", onWheel);
  }, [readingModeStyle, maxZoom, minZoom, setViewportTarget]);

  // Prevent browser zoom on scroll mode pinch while scaling smoothly
  useEffect(() => {
    if (readingModeStyle !== "scroll") return;
    const host = scrollHostRef.current;
    if (!host) return;
    const onWheel = (e: WheelEvent) => {
      if (e.ctrlKey || e.metaKey) {
        e.preventDefault();
        const factor = Math.exp(-e.deltaY * 0.006);
        setScrollZoomFactor((z) => Math.min(2.4, Math.max(0.6, z * factor)));
      }
    };
    host.addEventListener("wheel", onWheel, { passive: false });
    return () => host.removeEventListener("wheel", onWheel);
  }, [readingModeStyle]);

  // Pointer & touch handlers (mouse drag pan + mobile pinch zoom + horizontal swipe flip)
  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (e.button !== 0 || readingModeStyle !== "page") return;
    e.currentTarget.setPointerCapture(e.pointerId);
    dragRef.current = {
      startX: e.clientX,
      startY: e.clientY,
      origPanX: targetRef.current.panX,
      origPanY: targetRef.current.panY,
    };
    swipeFlipRef.current = { startX: e.clientX, startY: e.clientY };
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const drag = dragRef.current;
    if (!drag || readingModeStyle !== "page") return;
    setViewportTarget(
      targetRef.current.zoom,
      drag.origPanX + (e.clientX - drag.startX),
      drag.origPanY + (e.clientY - drag.startY)
    );
  };

  const handlePointerUp = (e: React.PointerEvent<HTMLDivElement>) => {
    const swipe = swipeFlipRef.current;
    dragRef.current = null;
    swipeFlipRef.current = null;
    if (!swipe || geometry.isInfinite) return;
    const dx = e.clientX - swipe.startX;
    const dy = e.clientY - swipe.startY;
    // Only turn pages on deliberate horizontal swipe when page fits horizontally
    const pageFitsX = geometry.width * targetRef.current.zoom <= (viewportRef.current?.clientWidth ?? 1000) + 24;
    if (pageFitsX && Math.abs(dx) > 95 && Math.abs(dx) > Math.abs(dy) * 1.8) {
      if (dx < 0 && hasNext) goNext();
      else if (dx > 0 && hasPrev) goPrev();
    }
  };

  const handleTouchStart = (e: React.TouchEvent<HTMLDivElement>) => {
    if (e.touches.length === 2 && readingModeStyle === "page") {
      const [a, b] = [e.touches[0], e.touches[1]];
      pinchRef.current = {
        startDist: Math.hypot(b.clientX - a.clientX, b.clientY - a.clientY),
        startZoom: targetRef.current.zoom,
        midX: (a.clientX + b.clientX) * 0.5,
        midY: (a.clientY + b.clientY) * 0.5,
      };
    }
  };

  const handleTouchMove = (e: React.TouchEvent<HTMLDivElement>) => {
    if (e.touches.length === 2 && pinchRef.current && viewportRef.current && readingModeStyle === "page") {
      const [a, b] = [e.touches[0], e.touches[1]];
      const dist = Math.hypot(b.clientX - a.clientX, b.clientY - a.clientY);
      const scaleFactor = dist / Math.max(10, pinchRef.current.startDist);
      const nextZ = Math.min(maxZoom, Math.max(minZoom, pinchRef.current.startZoom * scaleFactor));
      const rect = viewportRef.current.getBoundingClientRect();
      const nextPan = zoomAroundPoint(
        targetRef.current.zoom,
        nextZ,
        targetRef.current.panX,
        targetRef.current.panY,
        pinchRef.current.midX - rect.left,
        pinchRef.current.midY - rect.top,
        rect.width * 0.5,
        rect.height * 0.5
      );
      setViewportTarget(nextZ, nextPan.x, nextPan.y);
    }
  };

  const handleTouchEnd = () => {
    pinchRef.current = null;
  };

  // Keyboard shortcuts
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.target instanceof HTMLInputElement || e.target instanceof HTMLTextAreaElement) return;
      if (e.key === "ArrowLeft" || e.key === "k" || e.key === "K") {
        e.preventDefault();
        goPrev();
      } else if (e.key === "ArrowRight" || e.key === "j" || e.key === "J") {
        e.preventDefault();
        goNext();
      } else if (e.key === "f" || e.key === "F") {
        e.preventDefault();
        setFocusMode((v) => !v);
      } else if (e.key === "s" || e.key === "S") {
        onChangeReadingMode(readingModeStyle === "scroll" ? "page" : "scroll");
      } else if (e.key === "i" || e.key === "I") {
        onOpenIndex();
      } else if (e.key === "e" || e.key === "E") {
        onCycleEyeComfort();
      } else if (e.key === "1") {
        onChangeTheme("paper");
      } else if (e.key === "2") {
        onChangeTheme("sepia");
      } else if (e.key === "3") {
        onChangeTheme("night");
      } else if (e.key === "+" || e.key === "=") {
        zoomStep(1.16);
      } else if (e.key === "-") {
        zoomStep(0.86);
      } else if (e.key === "0") {
        resetFit("page");
      } else if (e.key === "g" || e.key === "G") {
        e.preventDefault();
        setJumpInput(String(currentIdx + 1));
        setShowJumpModal(true);
      } else if (e.key === "?") {
        setShowShortcuts((v) => !v);
      } else if (e.key === "Escape") {
        if (showShortcuts) setShowShortcuts(false);
        else if (showJumpModal) setShowJumpModal(false);
        else if (showProblemDrawer) setShowProblemDrawer(false);
        else if (focusMode) setFocusMode(false);
        else onOpenIndex();
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [
    goPrev,
    goNext,
    onChangeReadingMode,
    readingModeStyle,
    onOpenIndex,
    onCycleEyeComfort,
    onChangeTheme,
    zoomStep,
    resetFit,
    currentIdx,
    showShortcuts,
    showJumpModal,
    showProblemDrawer,
    focusMode,
  ]);

  const handleMinimapClick = (e: React.MouseEvent<HTMLDivElement>) => {
    if (!geometry.isInfinite || !viewportRef.current) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const fracX = (e.clientX - rect.left) / rect.width;
    const fracY = (e.clientY - rect.top) / rect.height;
    const rw = geometry.width * targetRef.current.zoom;
    const rh = geometry.height * targetRef.current.zoom;
    setViewportTarget(targetRef.current.zoom, (0.5 - fracX) * rw, (0.5 - fracY) * rh);
  };

  const sanitizedHtml = useMemo(
    () => (pageMeta?.problemDescriptionHtml ? sanitizeProblemHtml(pageMeta.problemDescriptionHtml) : null),
    [pageMeta?.problemDescriptionHtml]
  );

  // Scroll mode reading column width (fills reading column cleanly like mockup image 5!)
  const scrollColumnBaseW = Math.max(
    280,
    Math.min(
      focusMode ? 1120 : 940,
      viewportSize.w - (focusMode || viewportSize.w < 760 ? 32 : 148)
    )
  );
  const scrollDisplayWidth = Math.round(scrollColumnBaseW * scrollZoomFactor);

  const zoomPercent =
    readingModeStyle === "scroll"
      ? Math.round(scrollZoomFactor * 100)
      : Math.round((displayZoom / Math.max(0.01, baseFitWidth)) * 100);

  const remainingLayers = Math.min(3, Math.max(0, sortedPages.length - (currentIdx + 1)));
  const rasterW = geometry.width * baseRasterZoomRef.current;
  const rasterH = geometry.height * baseRasterZoomRef.current;

  const liveBadge = isArchiveMode
    ? "LOCAL"
    : connectionState === "live"
    ? "LIVE"
    : connectionState === "syncing"
    ? "SYNC"
    : "";

  return (
    <div className={`rm-shell ${focusMode ? "rm-focus" : ""}`}>
      {/* Top Reading Toolbar matching attached mockup + Index button at top-left! */}
      {!focusMode && (
        <header className="rm-topbar">
          <div className="rm-bar-left">
            <button type="button" className="bar-btn" onClick={onBackToLibrary} title="Back to Study Hub">
              <ArrowLeft size={15} />
              <span className="hide-xs">Library</span>
            </button>

            <button
              type="button"
              className="bar-btn bar-btn-index"
              onClick={onOpenIndex}
              title="Open Book Index (I)"
            >
              <BookOpen size={14} />
              <span>Index</span>
            </button>

            <div className="rm-title-block">
              <span className="rm-title-main">
                {notebook.title}, {pageMeta?.title || `Page ${currentIdx + 1}`}
              </span>
              {liveBadge && (
                <span className={`rm-mini-badge ${liveBadge === "LIVE" ? "rm-mini-live" : ""}`}>
                  {liveBadge}
                </span>
              )}
              {readingModeStyle === "page" && geometry.isInfinite && (
                <span className="rm-mini-badge rm-mini-inf" title="Free-roam Infinite Canvas enabled">
                  ∞ Infinite
                </span>
              )}
            </div>
          </div>

          <div className="rm-bar-right">
            <div className="mode-seg" role="group" aria-label="Paper reading physics">
              <button
                type="button"
                className={readingModeStyle === "scroll" ? "mode-seg-active" : ""}
                onClick={() => onChangeReadingMode("scroll")}
                title="Continuous vertical PDF scroll (S)"
              >
                <ScrollText size={13} />
                <span className="hide-md">Scroll</span>
              </button>
              <button
                type="button"
                className={readingModeStyle === "page" ? "mode-seg-active" : ""}
                onClick={() => onChangeReadingMode("page")}
                title="Single physical page mode (S)"
              >
                <StickyNote size={13} />
                <span className="hide-md">Page</span>
              </button>
            </div>

            <div className="zoom-cluster">
              <button type="button" className="bar-btn bar-btn-compact" onClick={() => zoomStep(0.86)} title="Zoom out (-)">
                A−
              </button>
              <button
                type="button"
                className="zoom-pct-btn hide-sm"
                onClick={() => resetFit(readingModeStyle === "page" ? "page" : "width")}
                title="Fit page (0)"
              >
                {zoomPercent}%
              </button>
              <button type="button" className="bar-btn bar-btn-compact" onClick={() => zoomStep(1.16)} title="Zoom in (+)">
                A+
              </button>
            </div>

            <ThemeSwitcher theme={theme} onChangeTheme={onChangeTheme} compact />

            <EyeComfortButton level={eyeComfort} onCycle={onCycleEyeComfort} />

            {theme !== "paper" && (
              <button
                type="button"
                className={`bar-btn bar-btn-icon ${dimPdfInDark ? "bar-btn-warm-active" : ""}`}
                onClick={onToggleDimPdf}
                title="Soften bright white embedded PDFs/photos in dark themes"
              >
                <MoonStar size={14} />
              </button>
            )}

            {pageMeta?.isProblemPage && (
              <button
                type="button"
                className={`bar-btn bar-btn-icon ${showProblemDrawer ? "bar-btn-warm-active" : ""}`}
                onClick={() => setShowProblemDrawer((v) => !v)}
                title="DSA Problem Details"
              >
                <Code2 size={15} />
              </button>
            )}

            <button
              type="button"
              className="bar-btn bar-btn-icon hide-sm"
              onClick={() => setShowShortcuts(true)}
              title="Keyboard shortcuts (?)"
            >
              <HelpCircle size={15} />
            </button>

            <button
              type="button"
              className="btn-focus-emerald"
              onClick={() => setFocusMode(true)}
              title="Distraction-free Focus Mode (F)"
            >
              Focus (F)
            </button>
          </div>
        </header>
      )}

      {/* Subtle Exit Focus Pill when Focus Mode is active */}
      {focusMode && (
        <button
          type="button"
          className="focus-exit-pill"
          onClick={() => setFocusMode(false)}
          title="Exit Focus Mode (F or Esc)"
        >
          Exit Focus (F)
        </button>
      )}

      <div className="rm-body">
        {/* Left Vertical Page Thumbnail Rail matching mockup image 5 */}
        {!focusMode && (
          <nav className="rm-page-rail hide-sm" aria-label="Notebook pages">
            {sortedPages.map((pg, idx) => {
              const isAct = pg.pageId === activePageId;
              return (
                <button
                  key={pg.pageId}
                  ref={isAct ? railActiveRef : undefined}
                  type="button"
                  className={`rail-card ${isAct ? "rail-card-active" : ""}`}
                  onClick={() => jumpToPage(pg.pageId, idx > currentIdx ? "next" : "prev")}
                  title={`${idx + 1}. ${pg.title || "Untitled"}`}
                  aria-current={isAct ? "page" : undefined}
                >
                  <span>{idx + 1}</span>
                </button>
              );
            })}
          </nav>
        )}

        {/* SCROLL MODE: Continuous PDF Reader Stack */}
        {readingModeStyle === "scroll" ? (
          <div ref={scrollHostRef} className="scroll-reader-host">
            <div className="scroll-reader-column">
              {sortedPages.map((pg, idx) => (
                <ScrollPageSheet
                  key={pg.pageId}
                  pageMeta={pg}
                  pageNumber={idx + 1}
                  totalPages={sortedPages.length}
                  theme={theme}
                  notebookLayoutMode={notebook.pageLayoutMode}
                  dimPdfInDark={dimPdfInDark}
                  displayWidth={scrollDisplayWidth}
                  cacheVersion={pageCacheVersion}
                  loadPageData={loadPageData}
                  getCachedPage={getCachedPage}
                  onEnterFullView={(pid) => {
                    onActivePageChange(pid);
                    onChangeReadingMode("page");
                  }}
                />
              ))}
            </div>
          </div>
        ) : (
          /* PAGE MODE: Physical Single-Page Book + Free-Roam Infinite Canvas */
          <div
            ref={viewportRef}
            className="reader-viewport"
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onPointerCancel={handlePointerUp}
            onTouchStart={handleTouchStart}
            onTouchMove={handleTouchMove}
            onTouchEnd={handleTouchEnd}
            onDoubleClick={() => resetFit(displayZoom > baseFitWidth * 1.12 ? "page" : "width")}
          >
            {isLoadingSingle && !singlePayload && (
              <div className="reader-status-card glass-panel">
                <RefreshCw size={20} className="spin" />
                <span>Opening page…</span>
              </div>
            )}

            {singleError && !singlePayload && (
              <div className="reader-status-card glass-panel" role="alert">
                <span>{singleError}</span>
                <button
                  type="button"
                  className="btn-primary-accent"
                  onClick={() => void loadPageData(activePageId).then(setSinglePayload)}
                >
                  Retry
                </button>
              </div>
            )}

            {singlePayload && (
              <div
                ref={stageRef}
                className={`a4-stage ${flipDir === "next" ? "flip-next" : flipDir === "prev" ? "flip-prev" : ""} ${
                  !geometry.isInfinite && remainingLayers > 0 ? `stack-depth-${remainingLayers}` : ""
                }`}
                style={{ width: `${rasterW}px`, height: `${rasterH}px` }}
              >
                <canvas
                  ref={canvasRef}
                  className="paper-canvas"
                  style={{ width: `${rasterW}px`, height: `${rasterH}px` }}
                />
              </div>
            )}

            {/* Infinite Canvas Free-Roam Mini-Map + Recenter button */}
            {geometry.isInfinite && singlePayload && (
              <div className="infinite-hud" onPointerDown={(e) => e.stopPropagation()}>
                <div className="minimap-box" onClick={handleMinimapClick} title="Click anywhere to jump">
                  <div
                    className="minimap-vp"
                    style={{
                      left: `${minimapVp.left * 100}%`,
                      top: `${minimapVp.top * 100}%`,
                      width: `${minimapVp.w * 100}%`,
                      height: `${minimapVp.h * 100}%`,
                    }}
                  />
                </div>
                <button
                  type="button"
                  className="bar-btn bar-btn-compact"
                  onClick={() => resetFit("page")}
                  title="Recenter Infinite Canvas (0)"
                >
                  <Maximize2 size={12} /> Fit All
                </button>
              </div>
            )}

            {/* Subtle edge arrows */}
            {hasPrev && !geometry.isInfinite && (
              <button
                type="button"
                className="edge-nav-btn edge-nav-left"
                onClick={(e) => {
                  e.stopPropagation();
                  goPrev();
                }}
                aria-label="Previous page"
              >
                <ChevronLeft size={20} />
              </button>
            )}
            {hasNext && !geometry.isInfinite && (
              <button
                type="button"
                className="edge-nav-btn edge-nav-right"
                onClick={(e) => {
                  e.stopPropagation();
                  goNext();
                }}
                aria-label="Next page"
              >
                <ChevronRight size={20} />
              </button>
            )}
          </div>
        )}
      </div>

      {/* Floating Bottom Centered Capsule matching mockup image 5 */}
      <div className="rm-floating-pill">
        <button
          type="button"
          className="pill-arrow-btn"
          disabled={!hasPrev}
          onClick={goPrev}
          aria-label="Previous page"
        >
          <ChevronLeft size={15} />
        </button>
        <button
          type="button"
          className="pill-label-btn"
          onClick={() => {
            setJumpInput(String(currentIdx + 1));
            setShowJumpModal(true);
          }}
          title="Jump to page number (G)"
        >
          Page {currentIdx + 1} of {sortedPages.length}
        </button>
        <button
          type="button"
          className="pill-arrow-btn"
          disabled={!hasNext}
          onClick={goNext}
          aria-label="Next page"
        >
          <ChevronRight size={15} />
        </button>
      </div>

      {/* Quick Page Jump Modal */}
      {showJumpModal && (
        <div className="modal-backdrop" onClick={() => setShowJumpModal(false)}>
          <form
            className="modal-card glass-panel"
            onClick={(e) => e.stopPropagation()}
            onSubmit={(e) => {
              e.preventDefault();
              const num = parseInt(jumpInput, 10);
              if (Number.isFinite(num) && num >= 1 && num <= sortedPages.length) {
                jumpToPage(sortedPages[num - 1].pageId, num - 1 > currentIdx ? "next" : "prev");
                setShowJumpModal(false);
              }
            }}
          >
            <h3>Jump to Page</h3>
            <p className="muted-sm">Enter a page number (1 – {sortedPages.length})</p>
            <input
              type="number"
              min={1}
              max={sortedPages.length}
              value={jumpInput}
              autoFocus
              onChange={(e) => setJumpInput(e.target.value)}
              className="modal-input"
            />
            <div className="modal-actions">
              <button type="button" className="btn-secondary-glass" onClick={() => setShowJumpModal(false)}>
                Cancel
              </button>
              <button type="submit" className="btn-primary-accent">
                Go
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Keyboard Shortcuts Cheat-Sheet */}
      {showShortcuts && (
        <div className="modal-backdrop" onClick={() => setShowShortcuts(false)}>
          <div className="modal-card glass-panel" onClick={(e) => e.stopPropagation()}>
            <div className="drawer-head">
              <h3>Reader Shortcuts</h3>
              <button type="button" className="icon-tiny-btn" onClick={() => setShowShortcuts(false)}>
                <X size={16} />
              </button>
            </div>
            <div className="shortcut-grid">
              <kbd>← / →</kbd><span>Previous / Next page (or J / K)</span>
              <kbd>S</kbd><span>Switch Scroll PDF ↔ Physical Page</span>
              <kbd>F</kbd><span>Focus distraction-free mode</span>
              <kbd>1 / 2 / 3</kbd><span>Paper / Sepia / Night theme</span>
              <kbd>E</kbd><span>Cycle Eye-Comfort filter</span>
              <kbd>+ / − / 0</kbd><span>Smooth zoom / Fit all</span>
              <kbd>I</kbd><span>Open Book Index</span>
              <kbd>G</kbd><span>Jump to page number</span>
            </div>
          </div>
        </div>
      )}

      {/* DSA Problem Side Drawer */}
      {showProblemDrawer && pageMeta?.isProblemPage && (
        <aside className="problem-drawer glass-panel" aria-label="Problem Details">
          <div className="drawer-head">
            <div>
              <h3>{pageMeta.title}</h3>
              <div className="drawer-pills">
                {pageMeta.difficulty && (
                  <span className={`pill pill-diff-${pageMeta.difficulty.toLowerCase()}`}>
                    {pageMeta.difficulty}
                  </span>
                )}
                <span className="pill pill-subtle">{pageMeta.problemStatus}</span>
              </div>
            </div>
            <button type="button" className="icon-tiny-btn" onClick={() => setShowProblemDrawer(false)}>
              <X size={16} />
            </button>
          </div>

          {pageMeta.sourceUrl && (
            <a className="drawer-source-link" href={pageMeta.sourceUrl} target="_blank" rel="noopener noreferrer">
              Open Original Problem <ExternalLink size={13} />
            </a>
          )}

          {(pageMeta.timeComplexity || pageMeta.spaceComplexity) && (
            <div className="drawer-complexity">
              {pageMeta.timeComplexity && (
                <div>
                  <span className="muted-xs">Time</span>
                  <strong>{pageMeta.timeComplexity}</strong>
                </div>
              )}
              {pageMeta.spaceComplexity && (
                <div>
                  <span className="muted-xs">Space</span>
                  <strong>{pageMeta.spaceComplexity}</strong>
                </div>
              )}
            </div>
          )}

          {pageMeta.approachSummary && (
            <div className="drawer-section">
              <h4>Approach Summary</h4>
              <p>{pageMeta.approachSummary}</p>
            </div>
          )}

          {sanitizedHtml && (
            <div className="drawer-section">
              <h4>Description</h4>
              <div className="drawer-html" dangerouslySetInnerHTML={{ __html: sanitizedHtml }} />
            </div>
          )}

          {pageMeta.codeSnippet && (
            <div className="drawer-section">
              <h4>Solution ({pageMeta.codeLanguage || "Code"})</h4>
              <pre className="drawer-code">
                <code>{pageMeta.codeSnippet}</code>
              </pre>
            </div>
          )}
        </aside>
      )}
    </div>
  );
};
