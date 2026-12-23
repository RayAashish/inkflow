import React, { useMemo, useRef, useState } from "react";
import {
  BookOpen,
  ChevronRight,
  Cloud,
  Code2,
  FileText,
  Folder,
  FolderOpen,
  Home,
  Infinity as InfinityIcon,
  LogOut,
  RefreshCw,
  Search,
  ShieldCheck,
  Star,
  X,
} from "lucide-react";
import type {
  EyeComfortLevel,
  GoogleUserSession,
  LiveConnectionState,
  SyncFolderRecord,
  SyncLibrarySnapshot,
  SyncNotebookRecord,
  SyncPageRecord,
  SyncQuotaStatus,
  ThemeId,
} from "../types/models";
import { InkFlowLogo } from "./InkFlowLogo";
import { EyeComfortButton, ThemeSwitcher } from "./ThemeSwitcher";

interface StudyHubProps {
  snapshot: SyncLibrarySnapshot;
  session: GoogleUserSession | null;
  archiveSourceName: string | null;
  connectionState: LiveConnectionState;
  quota: SyncQuotaStatus | null;
  theme: ThemeId;
  eyeComfort: EyeComfortLevel;
  isRefreshing: boolean;
  syncError: string | null;
  folderStack: string[];
  onFolderStackChange: (next: string[]) => void;
  onChangeTheme: (theme: ThemeId) => void;
  onCycleEyeComfort: () => void;
  onRefresh: () => void;
  onOpenArchive: (file: File) => void;
  onSignOut: () => void;
  onOpenNotebookPage: (notebookId: string, pageId: string) => void;
  onOpenNotebookIndex: (notebookId: string) => void;
  resumeMap: Record<string, string>;
}

function layoutModeBadge(mode: string): { label: string; isInfinite: boolean } {
  switch (mode) {
    case "BOOK_INFINITE":
      return { label: "∞ Book + Infinite", isInfinite: true };
    case "FIXED_A4":
      return { label: "Plain A4", isInfinite: false };
    case "INFINITE":
      return { label: "Free Infinite", isInfinite: true };
    default:
      return { label: "Book A4", isInfinite: false };
  }
}

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}

function getDescendantFolderIds(folderId: string, folders: SyncFolderRecord[]): Set<string> {
  const visited = new Set<string>();
  const dfs = (cur: string) => {
    for (const f of folders) {
      if (f.parentFolderId === cur && !visited.has(f.folderId)) {
        visited.add(f.folderId);
        dfs(f.folderId);
      }
    }
  };
  dfs(folderId);
  return visited;
}

function statusPillInfo(state: LiveConnectionState, archiveName: string | null): { label: string; cls: string } {
  if (archiveName) return { label: "LOCAL ARCHIVE", cls: "pill-amber" };
  switch (state) {
    case "live":
      return { label: "LIVE", cls: "pill-live" };
    case "syncing":
      return { label: "SYNCING", cls: "pill-blue" };
    case "connecting":
      return { label: "CONNECTING", cls: "pill-blue" };
    case "guard_paused":
      return { label: "$0 GUARD PAUSED", cls: "pill-amber" };
    case "auth_expired":
      return { label: "SIGN IN NEEDED", cls: "pill-rose" };
    case "offline":
      return { label: "OFFLINE CACHE", cls: "pill-muted" };
    case "error":
      return { label: "SYNC ERROR", cls: "pill-rose" };
    default:
      return { label: "READY", cls: "pill-muted" };
  }
}

export const StudyHub: React.FC<StudyHubProps> = ({
  snapshot,
  session,
  archiveSourceName,
  connectionState,
  quota,
  theme,
  eyeComfort,
  isRefreshing,
  syncError,
  folderStack,
  onFolderStackChange,
  onChangeTheme,
  onCycleEyeComfort,
  onRefresh,
  onOpenArchive,
  onSignOut,
  onOpenNotebookPage,
  onOpenNotebookIndex,
  resumeMap,
}) => {
  const [browsingNotebookId, setBrowsingNotebookId] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState("");
  const [starredOnly, setStarredOnly] = useState(false);
  const [showQuotaPopover, setShowQuotaPopover] = useState(false);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const activeFolderId = folderStack.length > 0 ? folderStack[folderStack.length - 1] : null;
  const activeFolder = useMemo(
    () => snapshot.folders.find((f) => f.folderId === activeFolderId) ?? null,
    [snapshot.folders, activeFolderId]
  );

  const livePages = useMemo(
    () => snapshot.pages.filter((p) => !p.isDeleted),
    [snapshot.pages]
  );

  const pagesByNotebook = useMemo(() => {
    const map = new Map<string, SyncPageRecord[]>();
    for (const p of livePages) {
      const list = map.get(p.notebookId);
      if (list) list.push(p);
      else map.set(p.notebookId, [p]);
    }
    for (const list of map.values()) {
      list.sort((a, b) => a.pageIndex - b.pageIndex);
    }
    return map;
  }, [livePages]);

  const childFolders = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return snapshot.folders
      .filter((f) => {
        if (q) return f.name.toLowerCase().includes(q);
        return (f.parentFolderId ?? null) === activeFolderId;
      })
      .sort((a, b) => Number(b.isPinned) - Number(a.isPinned) || a.name.localeCompare(b.name));
  }, [snapshot.folders, activeFolderId, searchQuery]);

  const visibleNotebooks = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return snapshot.notebooks
      .filter((nb) => {
        if (starredOnly && !nb.isStarred) return false;
        if (q) {
          if (nb.title.toLowerCase().includes(q)) return true;
          const nPages = pagesByNotebook.get(nb.notebookId) ?? [];
          return nPages.some(
            (p) =>
              p.title.toLowerCase().includes(q) ||
              p.tags.toLowerCase().includes(q)
          );
        }
        return (nb.folderId ?? null) === activeFolderId;
      })
      .sort((a, b) => Number(b.isStarred) - Number(a.isStarred) || b.modifiedAt - a.modifiedAt);
  }, [snapshot.notebooks, activeFolderId, searchQuery, starredOnly, pagesByNotebook]);

  const matchingPages = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return [];
    return livePages
      .filter(
        (p) =>
          p.title.toLowerCase().includes(q) ||
          p.tags.toLowerCase().includes(q) ||
          (p.difficulty?.toLowerCase().includes(q) ?? false)
      )
      .slice(0, 24);
  }, [livePages, searchQuery]);

  const browsingNotebook = useMemo(
    () => snapshot.notebooks.find((n) => n.notebookId === browsingNotebookId) ?? null,
    [snapshot.notebooks, browsingNotebookId]
  );

  const browsingPages = useMemo(
    () => (browsingNotebookId ? pagesByNotebook.get(browsingNotebookId) ?? [] : []),
    [browsingNotebookId, pagesByNotebook]
  );

  const notebookTitleById = useMemo(() => {
    const map = new Map<string, string>();
    for (const nb of snapshot.notebooks) map.set(nb.notebookId, nb.title);
    return map;
  }, [snapshot.notebooks]);

  const folderBookCount = (folderId: string): number => {
    const ids = getDescendantFolderIds(folderId, snapshot.folders);
    ids.add(folderId);
    return snapshot.notebooks.filter((nb) => nb.folderId && ids.has(nb.folderId)).length;
  };

  const openNotebookResume = (nb: SyncNotebookRecord) => {
    const nbPages = pagesByNotebook.get(nb.notebookId) ?? [];
    if (nbPages.length === 0) return;
    const savedId = resumeMap[nb.notebookId];
    const target =
      (savedId ? nbPages.find((p) => p.pageId === savedId) : undefined) ??
      nbPages.find((p) => p.pageIndex === nb.lastPageIndex) ??
      nbPages[Math.min(Math.max(0, nb.lastPageIndex), nbPages.length - 1)] ??
      nbPages[0];
    onOpenNotebookPage(nb.notebookId, target.pageId);
  };

  const statusPill = statusPillInfo(connectionState, archiveSourceName);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (file) onOpenArchive(file);
    e.target.value = "";
  };

  return (
    <div className="hub-shell">
      {/* Dark Frosted Liquid-Glass Top Header Bar matching LibraryHubScreen.kt */}
      <header className="hub-header">
        <div className="hub-header-left">
          <button
            type="button"
            className="hub-brand-btn"
            onClick={() => {
              setBrowsingNotebookId(null);
              onFolderStackChange([]);
              setSearchQuery("");
            }}
          >
            <InkFlowLogo size={36} />
            <div className="hub-brand-text">
              <div className="hub-brand-title">InkFlow</div>
              <div className="hub-brand-sub">
                {archiveSourceName ? `Offline · ${archiveSourceName}` : "Read-Only Study Hub"}
              </div>
            </div>
          </button>

          <button
            type="button"
            className={`pill ${statusPill.cls} status-pill-btn`}
            onClick={() => setShowQuotaPopover((v) => !v)}
            title="View $0.00 Free-Tier Guard usage"
          >
            {statusPill.cls === "pill-live" && <span className="live-dot" />}
            {statusPill.label}
          </button>

          {quota && (
            <button
              type="button"
              className="pill pill-guard hide-sm"
              onClick={() => setShowQuotaPopover((v) => !v)}
            >
              <ShieldCheck size={12} /> $0.00 Guard · {formatBytes(quota.storedBytes)}
            </button>
          )}
        </div>

        <div className="hub-header-right">
          <div className="hub-search-box">
            <Search size={15} className="hub-search-icon" />
            <input
              type="text"
              placeholder="Search notebooks, topics, tags…"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              aria-label="Search library"
            />
            {searchQuery && (
              <button
                type="button"
                className="hub-search-clear"
                onClick={() => setSearchQuery("")}
                aria-label="Clear search"
              >
                <X size={13} />
              </button>
            )}
          </div>

          {!archiveSourceName && (
            <button
              type="button"
              className="header-icon-btn"
              onClick={onRefresh}
              disabled={isRefreshing}
              title="Sync latest changes"
              aria-label="Refresh notes"
            >
              <RefreshCw size={16} className={isRefreshing ? "spin" : ""} />
            </button>
          )}

          <button
            type="button"
            className="header-icon-btn"
            onClick={() => fileInputRef.current?.click()}
            title="Open local .zip / .inkflow backup"
            aria-label="Open backup archive"
          >
            <FolderOpen size={16} />
          </button>
          <input
            ref={fileInputRef}
            type="file"
            accept=".zip,.inkflow,application/zip"
            hidden
            onChange={handleFileChange}
          />

          <ThemeSwitcher theme={theme} onChangeTheme={onChangeTheme} compact />

          <EyeComfortButton level={eyeComfort} onCycle={onCycleEyeComfort} />

          <button
            type="button"
            className="header-user-btn"
            onClick={onSignOut}
            title={session ? `Sign out (${session.email})` : "Close archive / Sign in"}
          >
            {session?.picture ? (
              <img src={session.picture} alt="" className="user-avatar" referrerPolicy="no-referrer" />
            ) : (
              <Cloud size={15} />
            )}
            <LogOut size={14} />
          </button>
        </div>
      </header>

      {/* $0.00 Guard Popover */}
      {showQuotaPopover && quota && (
        <div className="quota-popover glass-panel" role="dialog" aria-label="Cloud Sync Quota">
          <div className="quota-head">
            <span>
              <ShieldCheck size={15} /> Cloudflare Free-Tier Guard ({quota.month})
            </span>
            <button type="button" className="icon-tiny-btn" onClick={() => setShowQuotaPopover(false)}>
              <X size={14} />
            </button>
          </div>
          <div className="quota-email">{quota.email} · Rev #{quota.currentRev}</div>
          <QuotaBar label="Storage" used={quota.storedBytes} max={quota.maxStorageBytes} format={formatBytes} />
          <QuotaBar label="Class A Ops (Writes)" used={quota.classAOps} max={quota.maxClassAOps} />
          <QuotaBar label="Class B Ops (Reads)" used={quota.classBOps} max={quota.maxClassBOps} />
          <div className="quota-note">
            Web reader is strictly read-only and caches objects in IndexedDB by SHA-256 to spend zero duplicate R2 reads.
          </div>
        </div>
      )}

      <main className="hub-main">
        {syncError && (
          <div className="hub-banner-warn" role="alert">
            <span>{syncError}</span>
            {!archiveSourceName && (
              <button type="button" className="btn-link-inline" onClick={onRefresh}>
                Retry
              </button>
            )}
          </div>
        )}

        {/* Inside a specific notebook's page browser */}
        {browsingNotebook ? (
          <section className="hub-section">
            <div className="breadcrumbs">
              <button
                type="button"
                className="crumb-btn"
                onClick={() => setBrowsingNotebookId(null)}
              >
                <Home size={14} /> Library
              </button>
              <ChevronRight size={14} className="crumb-sep" />
              <span className="crumb-active">{browsingNotebook.title}</span>
            </div>

            <div className="notebook-hero glass-panel">
              <div>
                <div className="hero-title-row">
                  <h2>{browsingNotebook.title}</h2>
                  <span className="pill pill-blue">{layoutModeBadge(browsingNotebook.pageLayoutMode).label}</span>
                </div>
                <p className="muted-sm">
                  {browsingPages.length} {browsingPages.length === 1 ? "page" : "pages"} · Read-only view
                </p>
              </div>
              <div className="hero-actions">
                <button
                  type="button"
                  className="btn-secondary-glass"
                  onClick={() => onOpenNotebookIndex(browsingNotebook.notebookId)}
                >
                  <BookOpen size={15} /> Book Index
                </button>
                {browsingPages.length > 0 && (
                  <button
                    type="button"
                    className="btn-primary-glass"
                    onClick={() => openNotebookResume(browsingNotebook)}
                  >
                    Open Notebook
                  </button>
                )}
              </div>
            </div>

            {browsingPages.length === 0 ? (
              <div className="empty-state glass-panel">
                <FileText size={32} />
                <p>No pages synced in this notebook yet.</p>
              </div>
            ) : (
              <div className="page-card-grid">
                {browsingPages.map((pg, idx) => (
                  <button
                    key={pg.pageId}
                    type="button"
                    className="page-card glass-panel"
                    onClick={() => onOpenNotebookPage(browsingNotebook.notebookId, pg.pageId)}
                  >
                    <div className="page-card-top">
                      <span className="page-num-chip">{String(idx + 1).padStart(2, "0")}</span>
                      <span className="pill pill-subtle">{pg.template}</span>
                      {pg.isProblemPage && pg.difficulty && (
                        <span className={`pill pill-diff-${pg.difficulty.toLowerCase()}`}>
                          {pg.difficulty}
                        </span>
                      )}
                    </div>
                    <div className="page-card-title">{pg.title || `Page ${idx + 1}`}</div>
                    <div className="page-card-meta">
                      <span>{pg.strokeCount} strokes</span>
                      <span>{new Date(pg.modifiedAt || pg.createdAt || Date.now()).toLocaleDateString()}</span>
                    </div>
                  </button>
                ))}
              </div>
            )}
          </section>
        ) : (
          <>
            {/* Breadcrumb bar & Starred filter */}
            <div className="hub-toolbar-row">
              <div className="breadcrumbs">
                <button
                  type="button"
                  className={`crumb-btn ${folderStack.length === 0 ? "crumb-active" : ""}`}
                  onClick={() => onFolderStackChange([])}
                >
                  <Home size={14} /> Library
                </button>
                {folderStack.map((fid, idx) => {
                  const f = snapshot.folders.find((item) => item.folderId === fid);
                  if (!f) return null;
                  const isLast = idx === folderStack.length - 1;
                  return (
                    <React.Fragment key={fid}>
                      <ChevronRight size={14} className="crumb-sep" />
                      <button
                        type="button"
                        className={`crumb-btn ${isLast ? "crumb-active" : ""}`}
                        onClick={() => onFolderStackChange(folderStack.slice(0, idx + 1))}
                      >
                        {f.name}
                      </button>
                    </React.Fragment>
                  );
                })}
              </div>

              <div className="hub-filter-pills">
                <button
                  type="button"
                  className={`filter-chip ${starredOnly ? "filter-chip-active" : ""}`}
                  onClick={() => setStarredOnly((v) => !v)}
                >
                  <Star size={13} fill={starredOnly ? "currentColor" : "none"} /> Starred
                </button>
                <span className="muted-sm hide-sm">
                  {snapshot.notebooks.length} books · {livePages.length} pages
                </span>
              </div>
            </div>

            {activeFolder && !searchQuery && (
              <div className="folder-hero glass-panel">
                <div
                  className="folder-hero-icon"
                  style={{ background: activeFolder.colorHex || "#2563EB" }}
                >
                  <Folder size={22} color="#fff" />
                </div>
                <div>
                  <h2>{activeFolder.name}</h2>
                  <p className="muted-sm">
                    {visibleNotebooks.length} direct books · {childFolders.length} subfolders
                  </p>
                </div>
              </div>
            )}

            {/* Folders Grid */}
            {childFolders.length > 0 && (
              <section className="hub-section">
                <div className="section-heading">
                  <h3>{activeFolder ? "Subtopics & Subfolders" : "Study Folders"}</h3>
                  <span className="count-badge">{childFolders.length}</span>
                </div>
                <div className="folder-grid">
                  {childFolders.map((f) => {
                    const accent = f.colorHex || "#2563EB";
                    const count = folderBookCount(f.folderId);
                    return (
                      <button
                        key={f.folderId}
                        type="button"
                        className="folder-card glass-panel"
                        onClick={() => {
                          setSearchQuery("");
                          onFolderStackChange([...folderStack, f.folderId]);
                        }}
                      >
                        <div className="folder-icon-wrap" style={{ background: `${accent}22`, color: accent }}>
                          <Folder size={24} fill={`${accent}33`} />
                        </div>
                        <div className="folder-card-name">{f.name}</div>
                        <span className="pill pill-teal-soft">
                          {count} {count === 1 ? "Book" : "Books"}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </section>
            )}

            {/* Notebooks Grid */}
            <section className="hub-section">
              <div className="section-heading">
                <h3>
                  {searchQuery
                    ? "Matching Notebooks"
                    : activeFolder
                    ? `Books in ${activeFolder.name}`
                    : "All Notebooks"}
                </h3>
                <span className="count-badge">{visibleNotebooks.length}</span>
              </div>

              {visibleNotebooks.length === 0 ? (
                <div className="empty-state glass-panel">
                  <BookOpen size={34} />
                  <p>
                    {searchQuery
                      ? "No notebooks matched your search."
                      : snapshot.notebooks.length === 0
                      ? "Your cloud vault is ready — sync from the InkFlow Android tablet app to see notebooks here."
                      : "No notebooks in this folder."}
                  </p>
                </div>
              ) : (
                <div className="notebook-grid">
                  {visibleNotebooks.map((nb) => {
                    const nbPages = pagesByNotebook.get(nb.notebookId) ?? [];
                    const total = nbPages.length || nb.pageCount || 1;
                    const savedIdx = resumeMap[nb.notebookId]
                      ? nbPages.findIndex((p) => p.pageId === resumeMap[nb.notebookId])
                      : -1;
                    const resumedPage = Math.min(
                      total,
                      Math.max(1, (savedIdx >= 0 ? savedIdx : nb.lastPageIndex) + 1)
                    );
                    const progress = Math.round((resumedPage / total) * 100);
                    const badge = layoutModeBadge(nb.pageLayoutMode);

                    return (
                      <div key={nb.notebookId} className="notebook-card glass-panel">
                        <div className="nb-card-top">
                          <button
                            type="button"
                            className="nb-card-main"
                            onClick={() => openNotebookResume(nb)}
                            disabled={nbPages.length === 0}
                          >
                            <div className="nb-icon-box">
                              {badge.isInfinite ? <InfinityIcon size={20} /> : <BookOpen size={20} />}
                            </div>
                            <div className="nb-title-col">
                              <div className="nb-title-row">
                                <span className="nb-title">{nb.title}</span>
                                {nb.isStarred && (
                                  <Star size={14} className="star-gold" fill="currentColor" />
                                )}
                              </div>
                              <div className="nb-badges">
                                <span className="pill pill-blue">{badge.label}</span>
                                <span className="muted-xs">
                                  {nbPages.length} {nbPages.length === 1 ? "page" : "pages"}
                                </span>
                              </div>
                            </div>
                          </button>
                        </div>

                        <div className="nb-progress-wrap">
                          <div className="nb-progress-meta">
                            <span>Resume: Page {resumedPage} of {total}</span>
                            <span>{progress}%</span>
                          </div>
                          <div className="nb-progress-track">
                            <div className="nb-progress-fill" style={{ width: `${progress}%` }} />
                          </div>
                        </div>

                        <div className="nb-card-actions">
                          <button
                            type="button"
                            className="nb-action-btn"
                            onClick={() => onOpenNotebookIndex(nb.notebookId)}
                          >
                            <BookOpen size={13} /> Index
                          </button>
                          <button
                            type="button"
                            className="nb-action-btn"
                            onClick={() => setBrowsingNotebookId(nb.notebookId)}
                          >
                            <FileText size={13} /> Browse Pages
                          </button>
                          <button
                            type="button"
                            className="nb-action-btn nb-action-primary"
                            onClick={() => openNotebookResume(nb)}
                            disabled={nbPages.length === 0}
                          >
                            Read
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </section>

            {/* Quick Page Search Results */}
            {searchQuery && matchingPages.length > 0 && (
              <section className="hub-section">
                <div className="section-heading">
                  <h3>Matching Pages & Topics</h3>
                  <span className="count-badge">{matchingPages.length}</span>
                </div>
                <div className="page-card-grid">
                  {matchingPages.map((pg) => (
                    <button
                      key={pg.pageId}
                      type="button"
                      className="page-card glass-panel"
                      onClick={() => onOpenNotebookPage(pg.notebookId, pg.pageId)}
                    >
                      <div className="page-card-top">
                        <span className="pill pill-subtle">
                          {notebookTitleById.get(pg.notebookId) ?? "Notebook"}
                        </span>
                        {pg.isProblemPage && <Code2 size={14} className="muted-icon" />}
                      </div>
                      <div className="page-card-title">{pg.title || `Page ${pg.pageIndex + 1}`}</div>
                      <div className="page-card-meta">
                        <span>Page {pg.pageIndex + 1}</span>
                        <span>{pg.strokeCount} strokes</span>
                      </div>
                    </button>
                  ))}
                </div>
              </section>
            )}
          </>
        )}
      </main>
    </div>
  );
};

const QuotaBar: React.FC<{
  label: string;
  used: number;
  max: number;
  format?: (n: number) => string;
}> = ({ label, used, max, format }) => {
  const pct = max > 0 ? Math.min(100, (used / max) * 100) : 0;
  const f = format ?? ((n: number) => n.toLocaleString());
  return (
    <div className="quota-row">
      <div className="quota-row-meta">
        <span>{label}</span>
        <span>
          {f(used)} / {f(max)}
        </span>
      </div>
      <div className="nb-progress-track">
        <div
          className={`nb-progress-fill ${pct > 85 ? "fill-warn" : ""}`}
          style={{ width: `${Math.max(pct, used > 0 ? 1 : 0)}%` }}
        />
      </div>
    </div>
  );
};
