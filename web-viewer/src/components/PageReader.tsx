import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowLeft,
  BookOpen,
  ChevronLeft,
  ChevronRight,
  Code2,
  ExternalLink,
  Maximize2,
  Minus,
  Moon,
  Plus,
  RefreshCw,
  Sun,
  X,
} from "lucide-react";
import { A4_HEIGHT, A4_WIDTH, computePageBounds, renderInkPageToCanvas } from "../ink/renderA4Page";
import type {
  LiveConnectionState,
  ParsedInkPage,
  SyncNotebookRecord,
  SyncPageRecord,
} from "../types/models";

interface PageReaderProps {
  notebook: SyncNotebookRecord;
  pages: SyncPageRecord[];
  activePageId: string;
  parsedPage: ParsedInkPage | null;
  loadedImages: Map<string, HTMLImageElement>;
  isLoadingPage: boolean;
  pageError: string | null;
  connectionState: LiveConnectionState;
  isArchiveMode: boolean;
  isDarkMode: boolean;
  onToggleTheme: () => void;
  onBackToLibrary: () => void;
  onOpenIndex: () => void;
  onNavigatePage: (pageId: string) => void;
  onRetryLoad: () => void;
}

function sanitizeProblemHtml(rawHtml: string): string {
  const parser = new DOMParser();
  const doc = parser.parseFromString(rawHtml, "text/html");
  const blocked = doc.querySelectorAll("script, style, iframe, object, embed, link, meta");
  blocked.forEach((el) => el.remove());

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

export const PageReader: React.FC<PageReaderProps> = ({
  notebook,
  pages,
  activePageId,
  parsedPage,
  loadedImages,
  isLoadingPage,
  pageError,
  connectionState,
  isArchiveMode,
  isDarkMode,
  onToggleTheme,
  onBackToLibrary,
  onOpenIndex,
  onNavigatePage,
  onRetryLoad,
}) => {
  const viewportRef = useRef<HTMLDivElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const dragStateRef = useRef<{ startX: number; startY: number; origX: number; origY: number } | null>(null);

  const [zoom, setZoom] = useState(1);
  const [pan, setPan] = useState({ x: 0, y: 0 });
  const [showProblemDrawer, setShowProblemDrawer] = useState(false);
  const [flipDirection, setFlipDirection] = useState<"none" | "next" | "prev">("none");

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
  const isNotebookStyle =
    notebook.pageLayoutMode !== "INFINITE" && notebook.pageLayoutMode !== "FIXED_A4"
      ? true
      : notebook.pageLayoutMode === "FIXED_A4";

  const pageBounds = useMemo(
    () => (parsedPage ? computePageBounds(parsedPage, isNotebookStyle) : { minX: 0, minY: 0, width: A4_WIDTH, height: A4_HEIGHT }),
    [parsedPage, isNotebookStyle]
  );

  const computeFitZoom = useCallback(() => {
    const vp = viewportRef.current;
    if (!vp) return 0.34;
    const availW = Math.max(240, vp.clientWidth - 48);
    const availH = Math.max(240, vp.clientHeight - 160);
    return Math.min(availW / pageBounds.width, availH / pageBounds.height);
  }, [pageBounds.width, pageBounds.height]);

  const resetToFit = useCallback(() => {
    setZoom(computeFitZoom());
    setPan({ x: 0, y: 0 });
  }, [computeFitZoom]);

  // Fit on mount and on page change
  useEffect(() => {
    resetToFit();
  }, [activePageId, resetToFit]);

  // Re-fit gently on viewport resize
  useEffect(() => {
    const onResize = () => {
      setZoom((prev) => (prev <= computeFitZoom() * 1.05 ? computeFitZoom() : prev));
    };
    window.addEventListener("resize", onResize);
    return () => window.removeEventListener("resize", onResize);
  }, [computeFitZoom]);

  // Render InkPage onto Canvas 2D at crisp DPR
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas || !parsedPage) return;

    const dpr = Math.min(2, window.devicePixelRatio || 1);
    const renderScale = Math.min(1.5, Math.max(0.75, zoom * dpr * 1.15));

    renderInkPageToCanvas(
      canvas,
      parsedPage,
      {
        isDarkMode,
        isNotebookStyle,
        pageTitle: pageMeta?.title || parsedPage.title,
        pageNumberText: `${currentIdx + 1} / ${sortedPages.length}`,
        canTurnNext: hasNext,
        canTurnPrev: hasPrev,
        loadedImages,
      },
      renderScale
    );
  }, [
    parsedPage,
    loadedImages,
    isDarkMode,
    isNotebookStyle,
    pageMeta?.title,
    currentIdx,
    sortedPages.length,
    hasNext,
    hasPrev,
    zoom,
  ]);

  const goPrev = useCallback(() => {
    if (!hasPrev) return;
    setFlipDirection("prev");
    onNavigatePage(sortedPages[currentIdx - 1].pageId);
    window.setTimeout(() => setFlipDirection("none"), 260);
  }, [hasPrev, sortedPages, currentIdx, onNavigatePage]);

  const goNext = useCallback(() => {
    if (!hasNext) return;
    setFlipDirection("next");
    onNavigatePage(sortedPages[currentIdx + 1].pageId);
    window.setTimeout(() => setFlipDirection("none"), 260);
  }, [hasNext, sortedPages, currentIdx, onNavigatePage]);

  // Keyboard navigation
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.target instanceof HTMLInputElement || e.target instanceof HTMLTextAreaElement) return;
      if (e.key === "ArrowLeft") {
        e.preventDefault();
        goPrev();
      } else if (e.key === "ArrowRight") {
        e.preventDefault();
        goNext();
      } else if (e.key === "Escape") {
        if (showProblemDrawer) setShowProblemDrawer(false);
        else onOpenIndex();
      } else if (e.key === "i" || e.key === "I") {
        onOpenIndex();
      } else if (e.key === "d" || e.key === "D") {
        onToggleTheme();
      } else if (e.key === "+" || e.key === "=") {
        setZoom((z) => Math.min(2.8, z * 1.18));
      } else if (e.key === "-") {
        setZoom((z) => Math.max(0.15, z / 1.18));
      } else if (e.key === "0") {
        resetToFit();
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [goPrev, goNext, onOpenIndex, onToggleTheme, resetToFit, showProblemDrawer]);

  const handleWheel = (e: React.WheelEvent<HTMLDivElement>) => {
    if (e.ctrlKey || e.metaKey) {
      e.preventDefault();
      const factor = e.deltaY < 0 ? 1.1 : 0.91;
      setZoom((z) => Math.min(3.0, Math.max(0.15, z * factor)));
    } else {
      setPan((prev) => ({
        x: prev.x - e.deltaX,
        y: prev.y - e.deltaY,
      }));
    }
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (e.button !== 0) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    dragStateRef.current = {
      startX: e.clientX,
      startY: e.clientY,
      origX: pan.x,
      origY: pan.y,
    };
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const drag = dragStateRef.current;
    if (!drag) return;
    setPan({
      x: drag.origX + (e.clientX - drag.startX),
      y: drag.origY + (e.clientY - drag.startY),
    });
  };

  const handlePointerUp = () => {
    dragStateRef.current = null;
  };

  const sanitizedHtml = useMemo(
    () => (pageMeta?.problemDescriptionHtml ? sanitizeProblemHtml(pageMeta.problemDescriptionHtml) : null),
    [pageMeta?.problemDescriptionHtml]
  );

  const zoomPercent = Math.round((zoom / Math.max(0.01, computeFitZoom())) * 100);
  const liveLabel = isArchiveMode
    ? "LOCAL"
    : connectionState === "live"
    ? "LIVE"
    : connectionState === "syncing"
    ? "SYNCING"
    : "CACHED";

  return (
    <div className="reader-shell">
      {/* Floating Liquid-Glass Top Bar */}
      <header className="reader-bar reader-bar-top glass-bar">
        <div className="reader-bar-group">
          <button type="button" className="glass-pill-btn" onClick={onBackToLibrary}>
            <ArrowLeft size={15} /> <span className="hide-sm">Library</span>
          </button>
          <button type="button" className="glass-pill-btn amber-pill-btn" onClick={onOpenIndex}>
            <BookOpen size={15} /> Index
          </button>
          <div className="reader-topic-stack">
            <span className="reader-topic-title">
              {pageMeta?.title || parsedPage?.title || `Page ${currentIdx + 1}`}
            </span>
            <span className="reader-topic-sub hide-sm">{notebook.title}</span>
          </div>
        </div>

        <div className="reader-bar-group">
          <span className={`pill ${liveLabel === "LIVE" ? "pill-live" : "pill-subtle"} hide-sm`}>
            {liveLabel === "LIVE" && <span className="live-dot" />}
            {liveLabel}
          </span>

          {pageMeta?.isProblemPage && (
            <button
              type="button"
              className={`glass-pill-btn ${showProblemDrawer ? "active-blue-btn" : ""}`}
              onClick={() => setShowProblemDrawer((v) => !v)}
            >
              <Code2 size={15} /> <span className="hide-sm">Problem</span>
            </button>
          )}

          <button
            type="button"
            className="glass-icon-btn"
            onClick={onToggleTheme}
            title="Toggle Dark/Light Paper (D)"
            aria-label="Toggle theme"
          >
            {isDarkMode ? <Sun size={16} /> : <Moon size={16} />}
          </button>
        </div>
      </header>

      {/* Main Pan/Zoom A4 Desk Viewport */}
      <div
        ref={viewportRef}
        className="reader-viewport"
        onWheel={handleWheel}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        onPointerCancel={handlePointerUp}
        onDoubleClick={resetToFit}
      >
        {isLoadingPage && !parsedPage && (
          <div className="reader-status-card glass-panel">
            <RefreshCw size={22} className="spin" />
            <span>Loading page from vault…</span>
          </div>
        )}

        {pageError && !parsedPage && (
          <div className="reader-status-card glass-panel" role="alert">
            <span>{pageError}</span>
            <button type="button" className="btn-primary-glass" onClick={onRetryLoad}>
              Retry
            </button>
          </div>
        )}

        {parsedPage && (
          <div
            className={`a4-stage ${flipDirection === "next" ? "flip-next" : flipDirection === "prev" ? "flip-prev" : ""}`}
            style={{
              transform: `translate3d(${pan.x}px, ${pan.y}px, 0)`,
            }}
          >
            <canvas
              ref={canvasRef}
              className="a4-canvas"
              style={{
                width: `${pageBounds.width * zoom}px`,
                height: `${pageBounds.height * zoom}px`,
              }}
            />
          </div>
        )}

        {/* Side hover turn buttons */}
        {hasPrev && (
          <button
            type="button"
            className="edge-nav-btn edge-nav-left"
            onClick={(e) => {
              e.stopPropagation();
              goPrev();
            }}
            aria-label="Previous page"
          >
            <ChevronLeft size={22} />
          </button>
        )}
        {hasNext && (
          <button
            type="button"
            className="edge-nav-btn edge-nav-right"
            onClick={(e) => {
              e.stopPropagation();
              goNext();
            }}
            aria-label="Next page"
          >
            <ChevronRight size={22} />
          </button>
        )}
      </div>

      {/* Optional DSA Problem Drawer */}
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
            <button
              type="button"
              className="icon-tiny-btn"
              onClick={() => setShowProblemDrawer(false)}
              aria-label="Close problem panel"
            >
              <X size={16} />
            </button>
          </div>

          {pageMeta.sourceUrl && (
            <a
              className="drawer-source-link"
              href={pageMeta.sourceUrl}
              target="_blank"
              rel="noopener noreferrer"
            >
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
              <div
                className="drawer-html"
                dangerouslySetInnerHTML={{ __html: sanitizedHtml }}
              />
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

      {/* Floating Liquid-Glass Bottom Bar */}
      <footer className="reader-bar reader-bar-bottom glass-bar">
        <div className="reader-bar-group">
          <button
            type="button"
            className="glass-icon-btn"
            disabled={!hasPrev}
            onClick={goPrev}
            aria-label="Previous page"
          >
            <ChevronLeft size={16} />
          </button>
          <span className="page-counter">
            Page <strong>{currentIdx + 1}</strong> / {sortedPages.length}
          </span>
          <button
            type="button"
            className="glass-icon-btn"
            disabled={!hasNext}
            onClick={goNext}
            aria-label="Next page"
          >
            <ChevronRight size={16} />
          </button>
        </div>

        <div className="reader-bar-group">
          <button
            type="button"
            className="glass-icon-btn"
            onClick={() => setZoom((z) => Math.max(0.15, z / 1.18))}
            aria-label="Zoom out"
          >
            <Minus size={15} />
          </button>
          <span className="zoom-label">{zoomPercent}%</span>
          <button
            type="button"
            className="glass-icon-btn"
            onClick={() => setZoom((z) => Math.min(3.0, z * 1.18))}
            aria-label="Zoom in"
          >
            <Plus size={15} />
          </button>
          <button
            type="button"
            className="glass-icon-btn"
            onClick={resetToFit}
            title="Fit page (0)"
            aria-label="Fit page"
          >
            <Maximize2 size={14} />
          </button>
          <span className="pill pill-readonly hide-sm">READ-ONLY</span>
        </div>
      </footer>
    </div>
  );
};
