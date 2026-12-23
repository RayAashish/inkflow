import React, { useMemo, useState } from "react";
import {
  ArrowLeft,
  ArrowRight,
  BookOpen,
  Search,
  Star,
  X,
} from "lucide-react";
import { formatPageRangeSummary, groupPagesByTopic } from "../ink/indexGrouping";
import type { EyeComfortLevel, SyncNotebookRecord, SyncPageRecord, ThemeId } from "../types/models";
import { EyeComfortButton, ThemeSwitcher } from "./ThemeSwitcher";

interface BookIndexViewProps {
  notebook: SyncNotebookRecord;
  subjectTitle: string | null;
  pages: SyncPageRecord[];
  activePageId: string | null;
  theme: ThemeId;
  eyeComfort: EyeComfortLevel;
  onChangeTheme: (theme: ThemeId) => void;
  onCycleEyeComfort: () => void;
  onBackToLibrary: () => void;
  onOpenPage: (pageId: string) => void;
}

export const BookIndexView: React.FC<BookIndexViewProps> = ({
  notebook,
  subjectTitle,
  pages,
  activePageId,
  theme,
  eyeComfort,
  onChangeTheme,
  onCycleEyeComfort,
  onBackToLibrary,
  onOpenPage,
}) => {
  const [searchQuery, setSearchQuery] = useState("");
  const [flatView, setFlatView] = useState(false);

  const sortedPages = useMemo(
    () => [...pages].sort((a, b) => a.pageIndex - b.pageIndex),
    [pages]
  );

  const topicGroups = useMemo(() => groupPagesByTopic(sortedPages), [sortedPages]);

  const filteredGroups = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return topicGroups;
    return topicGroups.filter(
      (grp) =>
        grp.baseTitle.toLowerCase().includes(q) ||
        grp.entries.some(
          ({ page }) =>
            page.title.toLowerCase().includes(q) ||
            page.tags.toLowerCase().includes(q) ||
            (page.difficulty?.toLowerCase().includes(q) ?? false)
        )
    );
  }, [topicGroups, searchQuery]);

  const filteredFlat = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return sortedPages;
    return sortedPages.filter(
      (page) =>
        page.title.toLowerCase().includes(q) ||
        page.tags.toLowerCase().includes(q) ||
        (page.difficulty?.toLowerCase().includes(q) ?? false)
    );
  }, [sortedPages, searchQuery]);

  const formatDate = (ts: number) => {
    if (!ts) return "";
    return new Date(ts).toLocaleDateString(undefined, { day: "2-digit", month: "short" });
  };

  return (
    <div className="index-desk">
      {/* Floating Liquid-Glass Top Bar */}
      <header className="reader-bar reader-bar-top glass-bar">
        <div className="reader-bar-group">
          <button type="button" className="glass-pill-btn" onClick={onBackToLibrary}>
            <ArrowLeft size={15} /> Library
          </button>
          <span className="pill pill-amber">
            <BookOpen size={12} /> INDEX
          </span>
          <span className="reader-bar-title hide-sm">{notebook.title}</span>
        </div>

        <div className="reader-bar-group">
          <ThemeSwitcher theme={theme} onChangeTheme={onChangeTheme} compact />
          <EyeComfortButton level={eyeComfort} onCycle={onCycleEyeComfort} />
        </div>
      </header>

      {/* Physical Book Table of Contents Sheet matching NotebookIndexPage.kt */}
      <article className="index-sheet">
        <div className="index-margin-rule" aria-hidden="true" />

        <div className="index-sheet-header">
          <div className="index-kicker-row">
            <span className="index-kicker">INDEX · TABLE OF CONTENTS</span>
            {subjectTitle && <span className="index-subject">{subjectTitle}</span>}
            {notebook.isStarred && <Star size={14} className="star-gold" fill="currentColor" />}
          </div>
          <h1 className="index-book-title">{notebook.title}</h1>

          <div className="index-controls-row">
            <div className="index-meta-pills">
              <span className="index-stat-pill">
                {sortedPages.length}p · {topicGroups.length} topics
              </span>
              <div className="segmented-toggle" role="tablist" aria-label="Index view mode">
                <button
                  type="button"
                  role="tab"
                  aria-selected={!flatView}
                  className={!flatView ? "seg-active" : ""}
                  onClick={() => setFlatView(false)}
                >
                  Chapters
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={flatView}
                  className={flatView ? "seg-active" : ""}
                  onClick={() => setFlatView(true)}
                >
                  Pages
                </button>
              </div>
            </div>

            <div className="index-filter-box">
              <Search size={14} className="index-filter-icon" />
              <input
                type="text"
                placeholder="Filter topics…"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                aria-label="Filter index topics"
              />
              {searchQuery && (
                <button
                  type="button"
                  className="icon-tiny-btn"
                  onClick={() => setSearchQuery("")}
                  aria-label="Clear filter"
                >
                  <X size={12} />
                </button>
              )}
            </div>
          </div>
        </div>

        <div className="index-table-head">
          <div className="idx-col-pg">PG</div>
          <div className="idx-col-topic">TOPIC / CHAPTER</div>
          <div className="idx-col-meta">DETAILS</div>
        </div>

        <div className="index-rows">
          {sortedPages.length === 0 ? (
            <div className="index-empty">This notebook has no pages yet.</div>
          ) : !flatView ? (
            filteredGroups.map((grp) => {
              const pageNums = grp.entries.map((e) => e.displayNumber);
              const rangeStr = formatPageRangeSummary(pageNums);
              const firstPage = grp.entries[0].page;
              const isActive = grp.entries.some((e) => e.page.pageId === activePageId);
              const latestMod = Math.max(...grp.entries.map((e) => e.page.modifiedAt || e.page.createdAt || 0));

              return (
                <div
                  key={grp.stableKey}
                  className={`index-row ${isActive ? "index-row-active" : ""}`}
                >
                  <div className="idx-col-pg idx-pg-label">{rangeStr}</div>
                  <div className="idx-col-topic">
                    <button
                      type="button"
                      className="index-row-link"
                      onClick={() => onOpenPage(firstPage.pageId)}
                    >
                      <span className="index-row-title">{grp.baseTitle}</span>
                      {grp.entries.length > 1 && (
                        <span className="idx-count-chip">{grp.entries.length} pgs</span>
                      )}
                    </button>
                    {grp.entries.length > 1 && (
                      <div className="idx-sub-pills">
                        {grp.entries.map(({ displayNumber, page }) => (
                          <button
                            key={page.pageId}
                            type="button"
                            className={`idx-page-pill ${page.pageId === activePageId ? "idx-page-pill-active" : ""}`}
                            onClick={() => onOpenPage(page.pageId)}
                          >
                            P{displayNumber}
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                  <div className="idx-col-meta">
                    <span className="idx-date">{formatDate(latestMod)}</span>
                    <button
                      type="button"
                      className="idx-jump-btn"
                      onClick={() => onOpenPage(firstPage.pageId)}
                      title={`Jump to ${grp.baseTitle}`}
                    >
                      <ArrowRight size={14} />
                    </button>
                  </div>
                </div>
              );
            })
          ) : (
            filteredFlat.map((pg, i) => {
              const displayIdx = sortedPages.findIndex((p) => p.pageId === pg.pageId) + 1 || i + 1;
              const isActive = pg.pageId === activePageId;
              return (
                <div
                  key={pg.pageId}
                  className={`index-row ${isActive ? "index-row-active" : ""}`}
                >
                  <div className="idx-col-pg idx-pg-label">
                    {String(displayIdx).padStart(2, "0")}
                  </div>
                  <div className="idx-col-topic">
                    <button
                      type="button"
                      className="index-row-link"
                      onClick={() => onOpenPage(pg.pageId)}
                    >
                      <span className="index-row-title">{pg.title || `Page ${displayIdx}`}</span>
                      {pg.isProblemPage && pg.difficulty && (
                        <span className={`pill pill-diff-${pg.difficulty.toLowerCase()}`}>
                          {pg.difficulty}
                        </span>
                      )}
                    </button>
                  </div>
                  <div className="idx-col-meta">
                    <span className="idx-date">{formatDate(pg.modifiedAt || pg.createdAt)}</span>
                    <button
                      type="button"
                      className="idx-jump-btn"
                      onClick={() => onOpenPage(pg.pageId)}
                      title={`Open page ${displayIdx}`}
                    >
                      <ArrowRight size={14} />
                    </button>
                  </div>
                </div>
              );
            })
          )}
        </div>

        <footer className="index-sheet-footer">
          <span className="muted-xs">Grouped automatically by topic · Live synced from InkFlow Android</span>
          {sortedPages.length > 0 && (
            <button
              type="button"
              className="btn-amber-ghost"
              onClick={() => onOpenPage(sortedPages[0].pageId)}
            >
              Turn to Page 1 <ArrowRight size={14} />
            </button>
          )}
        </footer>
      </article>
    </div>
  );
};
