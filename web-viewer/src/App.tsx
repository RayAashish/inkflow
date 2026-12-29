import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { BookIndexView } from "./components/BookIndexView";
import { PageReader, type CachedPagePayload } from "./components/PageReader";
import { SignInScreen } from "./components/SignInScreen";
import { StudyHub } from "./components/StudyHub";
import { loadArchiveFile, parseInkPage } from "./ink/pageSerializer";
import { defaultStorage } from "./platform/storage";
import {
  decodeGoogleIdToken,
  isPersistentReaderToken,
  ReadOnlySyncClient,
  SyncApiError,
} from "./sync/syncClient";
import type {
  EyeComfortLevel,
  GoogleUserSession,
  LiveConnectionState,
  LoadedArchiveData,
  ReadingModeStyle,
  SyncLibrarySnapshot,
  SyncQuotaStatus,
  ThemeId,
} from "./types/models";

type ActiveView =
  | { kind: "hub" }
  | { kind: "index"; notebookId: string }
  | { kind: "reader"; notebookId: string; pageId: string };

const THEME_STORAGE_KEY = "inkflow-reader-theme-v2";
const EYE_STORAGE_KEY = "inkflow-eye-comfort";
const MODE_STORAGE_KEY = "inkflow-reading-mode-style";
const DIM_PDF_STORAGE_KEY = "inkflow-dim-pdf-dark";
const RESUME_MAP_KEY = "inkflow-resume-map";

const EYE_ORDER: EyeComfortLevel[] = ["off", "gentle", "warm", "reading"];

function guessMimeType(assetRef: string): string {
  const lower = assetRef.toLowerCase();
  if (lower.endsWith(".png")) return "image/png";
  if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
  return "image/webp";
}

async function bytesToImageElement(bytes: Uint8Array, assetRef: string): Promise<HTMLImageElement> {
  const copy = new Uint8Array(bytes);
  const blob = new Blob([copy], { type: guessMimeType(assetRef) });
  const url = URL.createObjectURL(blob);
  return await new Promise<HTMLImageElement>((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = (e) => {
      URL.revokeObjectURL(url);
      reject(e);
    };
    img.src = url;
  });
}

function loadSavedJson<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    return raw ? (JSON.parse(raw) as T) : fallback;
  } catch {
    return fallback;
  }
}

export const App: React.FC = () => {
  const syncClientRef = useRef<ReadOnlySyncClient | null>(null);
  if (!syncClientRef.current) {
    syncClientRef.current = new ReadOnlySyncClient(defaultStorage);
  }
  const syncClient = syncClientRef.current;

  const [theme, setTheme] = useState<ThemeId>(() => {
    const saved = localStorage.getItem(THEME_STORAGE_KEY);
    if (saved === "paper" || saved === "sepia" || saved === "night") return saved;
    return "night";
  });

  const [eyeComfort, setEyeComfort] = useState<EyeComfortLevel>(() => {
    const saved = localStorage.getItem(EYE_STORAGE_KEY) as EyeComfortLevel | null;
    return saved && EYE_ORDER.includes(saved) ? saved : "off";
  });

  const [readingModeStyle, setReadingModeStyle] = useState<ReadingModeStyle>(() => {
    const saved = localStorage.getItem(MODE_STORAGE_KEY);
    return saved === "page" ? "page" : "scroll";
  });

  const [dimPdfInDark, setDimPdfInDark] = useState<boolean>(() => {
    return localStorage.getItem(DIM_PDF_STORAGE_KEY) !== "false";
  });

  const [resumeMap, setResumeMap] = useState<Record<string, string>>(() =>
    loadSavedJson<Record<string, string>>(RESUME_MAP_KEY, {})
  );

  const [session, setSession] = useState<GoogleUserSession | null>(() => {
    const syncSaved = syncClient.loadPersistedSessionSync();
    if (!syncSaved) return null;
    const isExpired = syncSaved.expMs > 0 && syncSaved.expMs - Date.now() < 60_000;
    return isExpired ? null : syncSaved;
  });
  const [expiredEmail, setExpiredEmail] = useState<string | null>(null);
  const [bootDone, setBootDone] = useState(false);
  const authEpochRef = useRef(0);

  const [snapshot, setSnapshot] = useState<SyncLibrarySnapshot | null>(null);
  const [archive, setArchive] = useState<LoadedArchiveData | null>(null);
  const [quota, setQuota] = useState<SyncQuotaStatus | null>(null);
  const [connectionState, setConnectionState] = useState<LiveConnectionState>("idle");
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);
  const [syncError, setSyncError] = useState<string | null>(null);

  const [folderStack, setFolderStack] = useState<string[]>([]);
  const [activeView, setActiveView] = useState<ActiveView>({ kind: "hub" });
  const [showLeaveConfirm, setShowLeaveConfirm] = useState(false);
  const allowNextPopRef = useRef(false);

  const activeViewRef = useRef<ActiveView>(activeView);
  useEffect(() => {
    activeViewRef.current = activeView;
  }, [activeView]);

  // Multi-page decoded memory cache for instant 0ms turns & Scroll PDF stack
  const pageCacheRef = useRef<Map<string, { payload: CachedPagePayload; urls: string[] }>>(new Map());
  const inflightRef = useRef<Map<string, Promise<CachedPagePayload>>>(new Map());
  const [pageCacheVersion, setPageCacheVersion] = useState(0);

  // Persist visual preferences
  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    localStorage.setItem(THEME_STORAGE_KEY, theme);
  }, [theme]);

  useEffect(() => {
    localStorage.setItem(EYE_STORAGE_KEY, eyeComfort);
  }, [eyeComfort]);

  useEffect(() => {
    localStorage.setItem(MODE_STORAGE_KEY, readingModeStyle);
  }, [readingModeStyle]);

  useEffect(() => {
    localStorage.setItem(DIM_PDF_STORAGE_KEY, String(dimPdfInDark));
  }, [dimPdfInDark]);

  useEffect(() => {
    localStorage.setItem(RESUME_MAP_KEY, JSON.stringify(resumeMap));
  }, [resumeMap]);

  const cycleEyeComfort = useCallback(() => {
    setEyeComfort((prev) => EYE_ORDER[(EYE_ORDER.indexOf(prev) + 1) % EYE_ORDER.length]);
  }, []);

  // Revoke object URLs on full unmount
  useEffect(() => {
    const cache = pageCacheRef.current;
    return () => {
      for (const entry of cache.values()) {
        for (const u of entry.urls) URL.revokeObjectURL(u);
      }
      cache.clear();
    };
  }, []);

  // Accidental back-swipe / browser-Back protection while reading
  useEffect(() => {
    if (!session && !archive) return;

    window.history.pushState({ inkflowGuard: true }, "");
    const onPopState = () => {
      if (allowNextPopRef.current) {
        allowNextPopRef.current = false;
        return;
      }
      // Re-push sentinel immediately so site stays open, then ask cleanly!
      window.history.pushState({ inkflowGuard: true }, "");
      setShowLeaveConfirm(true);
    };

    const onBeforeUnload = (e: BeforeUnloadEvent) => {
      if (activeViewRef.current.kind === "reader") {
        e.preventDefault();
        e.returnValue = "";
      }
    };

    window.addEventListener("popstate", onPopState);
    window.addEventListener("beforeunload", onBeforeUnload);
    return () => {
      window.removeEventListener("popstate", onPopState);
      window.removeEventListener("beforeunload", onBeforeUnload);
    };
  }, [session, archive]);

  // Boot: restore cached session & IndexedDB snapshot immediately
  useEffect(() => {
    let active = true;
    (async () => {
      const [savedSession, cached] = await Promise.all([
        syncClient.loadPersistedSession(),
        syncClient.loadCachedState(),
      ]);
      if (!active) return;

      if (cached.snapshot) setSnapshot(cached.snapshot);

      if (savedSession) {
        const isExpired = savedSession.expMs > 0 && savedSession.expMs - Date.now() < 60_000;
        if (isExpired) {
          setExpiredEmail(savedSession.email);
          setSession(null);
          await syncClient.saveSession(null);
        } else {
          setSession(savedSession);
          const epochAtBoot = authEpochRef.current;
          const needsUpgrade = !isPersistentReaderToken(savedSession.idToken);
          const needsSlidingRefresh = savedSession.expMs - Date.now() < 60 * 24 * 60 * 60 * 1000;
          if (needsUpgrade || needsSlidingRefresh) {
            void syncClient
              .exchangeForPersistentSession(savedSession.idToken, savedSession)
              .then((persistent) => {
                if (active && authEpochRef.current === epochAtBoot) {
                  setSession(persistent);
                }
              })
              .catch(() => {
                // Keep valid current session active if offline / temporarily unreachable
              });
          }
        }
      }
      setBootDone(true);
    })();
    return () => {
      active = false;
    };
  }, [syncClient]);

  const invalidateCachedPage = useCallback((notebookId: string, pageId: string) => {
    const key = `${notebookId}/${pageId}`;
    const existing = pageCacheRef.current.get(key);
    if (existing) {
      for (const u of existing.urls) URL.revokeObjectURL(u);
      pageCacheRef.current.delete(key);
      setPageCacheVersion((v) => v + 1);
    }
  }, []);

  const performSync = useCallback(
    async (forceLibrary = false) => {
      if (!session || archive) return;
      setIsRefreshing(true);
      setConnectionState("syncing");
      setSyncError(null);

      try {
        const [q, changes] = await Promise.all([
          syncClient.fetchQuota(),
          syncClient.fetchChanges(),
        ]);
        setQuota(q);

        if (q.guardTriggered) {
          setConnectionState("guard_paused");
          setSyncError("Cloudflare $0.00 Free-Tier Guard paused live reads. Showing cached notes.");
        }

        const libChanged =
          forceLibrary ||
          !snapshot ||
          changes.changes.some((c) => c.obj_key === "meta/library.json");

        if (libChanged) {
          const freshSnap = await syncClient.fetchLibrarySnapshot(true);
          if (freshSnap) setSnapshot(freshSnap);
        }

        for (const ch of changes.changes) {
          const m = ch.obj_key.match(/^pages\/([^/]+)\/([^/]+)\.inkpage$/);
          if (m) invalidateCachedPage(m[1], m[2]);
        }

        if (!q.guardTriggered) setConnectionState("live");
      } catch (err) {
        if (err instanceof SyncApiError) {
          if (err.status === 401) {
            setExpiredEmail(session.email);
            setSession(null);
            await syncClient.saveSession(null);
            setConnectionState("auth_expired");
            return;
          }
          if (err.status === 403) {
            setAuthError("This Google account is not authorized to read this InkFlow vault.");
            setSession(null);
            await syncClient.saveSession(null);
            return;
          }
          if (err.status === 429) {
            setConnectionState("guard_paused");
            setSyncError("Rate limit or $0.00 Guard active — showing locally cached notes.");
            return;
          }
        }
        setConnectionState(navigator.onLine ? "error" : "offline");
        setSyncError(err instanceof Error ? err.message : "Could not reach sync server.");
      } finally {
        setIsRefreshing(false);
      }
    },
    [session, archive, syncClient, snapshot, invalidateCachedPage]
  );

  useEffect(() => {
    if (!session || archive) return;
    void performSync(false);

    const disposeWs = syncClient.openLiveSocket({
      onConnected: () => setConnectionState("live"),
      onDisconnected: () => setConnectionState(navigator.onLine ? "connecting" : "offline"),
      onAuthExpired: () => {
        setExpiredEmail(session.email);
        setSession(null);
        void syncClient.saveSession(null);
        setConnectionState("auth_expired");
      },
      onDelta: (msg) => {
        if (!msg.objKey) return;
        if (msg.objKey === "meta/library.json") {
          void syncClient.fetchLibrarySnapshot(true).then((fresh) => {
            if (fresh) setSnapshot(fresh);
          });
        } else {
          const m = msg.objKey.match(/^pages\/([^/]+)\/([^/]+)\.inkpage$/);
          if (m) invalidateCachedPage(m[1], m[2]);
        }
      },
    });

    return () => disposeWs();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [session?.idToken, archive]);

  const activeNotebookId = activeView.kind !== "hub" ? activeView.notebookId : null;

  const getCachedPage = useCallback(
    (pageId: string): CachedPagePayload | null => {
      if (!activeNotebookId) return null;
      return pageCacheRef.current.get(`${activeNotebookId}/${pageId}`)?.payload ?? null;
    },
    [activeNotebookId]
  );

  const loadPageData = useCallback(
    async (pageId: string): Promise<CachedPagePayload> => {
      if (!activeNotebookId) throw new Error("No active notebook selected.");
      const cacheKey = `${activeNotebookId}/${pageId}`;
      const existing = pageCacheRef.current.get(cacheKey);
      if (existing) return existing.payload;

      const inflight = inflightRef.current.get(cacheKey);
      if (inflight) return inflight;

      const promise = (async () => {
        const canonicalKey = `pages/${activeNotebookId}/${pageId}.inkpage`;
        let bytes: Uint8Array | null = null;
        if (archive) {
          bytes = archive.pagesByKey.get(canonicalKey) ?? null;
          if (!bytes) {
            for (const [k, v] of archive.pagesByKey.entries()) {
              if (k.endsWith(`/${pageId}.inkpage`) || k.endsWith(`${pageId}.inkpage`)) {
                bytes = v;
                break;
              }
            }
          }
          if (!bytes) throw new Error("Page file not found inside the opened backup archive.");
        } else {
          bytes = await syncClient.fetchObjectBytes(canonicalKey, syncClient.getKnownHash(canonicalKey));
        }

        const parsed = await parseInkPage(bytes);
        const images = new Map<string, HTMLImageElement>();
        const urls: string[] = [];

        await Promise.all(
          parsed.images.map(async (img) => {
            try {
              const assetKey = `assets/${activeNotebookId}/${img.assetRef}`;
              let assetBytes: Uint8Array | null = null;
              if (archive) {
                assetBytes =
                  archive.assetsByKey.get(assetKey) ??
                  archive.assetsByKey.get(img.assetRef) ??
                  null;
              } else {
                assetBytes = await syncClient.fetchObjectBytes(
                  assetKey,
                  syncClient.getKnownHash(assetKey)
                );
              }
              if (assetBytes) {
                const el = await bytesToImageElement(assetBytes, img.assetRef);
                urls.push(el.src);
                images.set(img.assetRef, el);
              }
            } catch {
              // Ignore missing asset so ink still renders
            }
          })
        );

        const payload: CachedPagePayload = { parsed, images };
        pageCacheRef.current.set(cacheKey, { payload, urls });
        return payload;
      })().finally(() => {
        inflightRef.current.delete(cacheKey);
      });

      inflightRef.current.set(cacheKey, promise);
      return promise;
    },
    [activeNotebookId, archive, syncClient]
  );

  const prefetchPage = useCallback(
    (pageId: string) => {
      if (!activeNotebookId) return;
      if (pageCacheRef.current.has(`${activeNotebookId}/${pageId}`)) return;
      void loadPageData(pageId).catch(() => {});
    },
    [activeNotebookId, loadPageData]
  );

  const openNotebookPage = useCallback((notebookId: string, pageId: string) => {
    setResumeMap((prev) => ({ ...prev, [notebookId]: pageId }));
    setActiveView({ kind: "reader", notebookId, pageId });
  }, []);

  const handleGoogleCredential = useCallback(
    (idToken: string) => {
      const decoded = decodeGoogleIdToken(idToken);
      if (!decoded) {
        setAuthError("Could not parse Google Sign-In token.");
        return;
      }
      const epoch = ++authEpochRef.current;
      const tempSession: GoogleUserSession = { ...decoded, sessionKind: "google_id_token" };
      setAuthError(null);
      setExpiredEmail(null);
      setArchive(null);
      setSession(tempSession);
      void syncClient.saveSession(tempSession);

      // Immediately upgrade the 1-hour Google ID token to a 90-day read-only browser session
      void syncClient
        .exchangeForPersistentSession(idToken, tempSession)
        .then((persistent) => {
          if (authEpochRef.current === epoch) {
            setSession(persistent);
          }
        })
        .catch(() => {
          // Leave temporary Google session usable; next boot retries the upgrade automatically
        });
    },
    [syncClient]
  );

  const handleOpenArchive = useCallback(async (file: File) => {
    try {
      const loaded = await loadArchiveFile(file);
      for (const entry of pageCacheRef.current.values()) {
        for (const u of entry.urls) URL.revokeObjectURL(u);
      }
      pageCacheRef.current.clear();
      setArchive(loaded);
      setAuthError(null);
      setSyncError(null);
      setActiveView({ kind: "hub" });
      setFolderStack([]);
    } catch (err) {
      const msg = err instanceof Error ? err.message : "Could not open backup archive.";
      setAuthError(msg);
      setSyncError(msg);
    }
  }, []);

  const handleSignOut = useCallback(async () => {
    authEpochRef.current++;
    window.google?.accounts?.id?.disableAutoSelect();
    await syncClient.revokePersistentSession();
    for (const entry of pageCacheRef.current.values()) {
      for (const u of entry.urls) URL.revokeObjectURL(u);
    }
    pageCacheRef.current.clear();
    setArchive(null);
    setSession(null);
    setQuota(null);
    setExpiredEmail(null);
    setActiveView({ kind: "hub" });
    await syncClient.saveSession(null);
  }, [syncClient]);

  const activeSnapshot = archive ? archive.snapshot : snapshot;

  const activeNotebook = useMemo(() => {
    if (!activeSnapshot || activeView.kind === "hub") return null;
    return activeSnapshot.notebooks.find((n) => n.notebookId === activeView.notebookId) ?? null;
  }, [activeSnapshot, activeView]);

  const activeNotebookPages = useMemo(() => {
    if (!activeSnapshot || !activeNotebook) return [];
    return activeSnapshot.pages
      .filter((p) => p.notebookId === activeNotebook.notebookId && !p.isDeleted)
      .sort((a, b) => a.pageIndex - b.pageIndex);
  }, [activeSnapshot, activeNotebook]);

  const activeSubjectTitle = useMemo(() => {
    if (!activeSnapshot || !activeNotebook?.folderId) return null;
    return activeSnapshot.folders.find((f) => f.folderId === activeNotebook.folderId)?.name ?? null;
  }, [activeSnapshot, activeNotebook]);

  const eyeOverlayEl =
    eyeComfort !== "off" ? (
      <div className={`eye-comfort-overlay eye-level-${eyeComfort}`} aria-hidden="true" />
    ) : null;

  if (!bootDone) {
    return (
      <div className="signin-shell">
        <div className="gsi-loading">Starting InkFlow Reader…</div>
        {eyeOverlayEl}
      </div>
    );
  }

  if (!session && !archive) {
    return (
      <>
        <SignInScreen
          theme={theme}
          onChangeTheme={setTheme}
          onCredential={handleGoogleCredential}
          onOpenArchive={(file) => void handleOpenArchive(file)}
          errorMessage={authError}
          expiredEmail={expiredEmail}
        />
        {eyeOverlayEl}
      </>
    );
  }

  return (
    <>
      {activeView.kind === "index" && activeNotebook ? (
        <BookIndexView
          notebook={activeNotebook}
          subjectTitle={activeSubjectTitle}
          pages={activeNotebookPages}
          activePageId={resumeMap[activeNotebook.notebookId] ?? activeNotebookPages[activeNotebook.lastPageIndex]?.pageId ?? null}
          theme={theme}
          eyeComfort={eyeComfort}
          onChangeTheme={setTheme}
          onCycleEyeComfort={cycleEyeComfort}
          onBackToLibrary={() => setActiveView({ kind: "hub" })}
          onOpenPage={(pageId) => openNotebookPage(activeNotebook.notebookId, pageId)}
        />
      ) : activeView.kind === "reader" && activeNotebook ? (
        <PageReader
          notebook={activeNotebook}
          pages={activeNotebookPages}
          activePageId={activeView.pageId}
          theme={theme}
          eyeComfort={eyeComfort}
          readingModeStyle={readingModeStyle}
          dimPdfInDark={dimPdfInDark}
          connectionState={connectionState}
          isArchiveMode={Boolean(archive)}
          pageCacheVersion={pageCacheVersion}
          loadPageData={loadPageData}
          getCachedPage={getCachedPage}
          prefetchPage={prefetchPage}
          onChangeTheme={setTheme}
          onCycleEyeComfort={cycleEyeComfort}
          onChangeReadingMode={setReadingModeStyle}
          onToggleDimPdf={() => setDimPdfInDark((v) => !v)}
          onBackToLibrary={() => setActiveView({ kind: "hub" })}
          onOpenIndex={() => setActiveView({ kind: "index", notebookId: activeNotebook.notebookId })}
          onActivePageChange={(pageId) => openNotebookPage(activeNotebook.notebookId, pageId)}
        />
      ) : (
        <StudyHub
          snapshot={
            activeSnapshot ?? {
              version: 1,
              updatedAt: Date.now(),
              deviceId: "",
              folders: [],
              notebooks: [],
              pages: [],
            }
          }
          session={session}
          archiveSourceName={archive?.sourceName ?? null}
          connectionState={connectionState}
          quota={quota}
          theme={theme}
          eyeComfort={eyeComfort}
          isRefreshing={isRefreshing}
          syncError={syncError}
          folderStack={folderStack}
          onFolderStackChange={setFolderStack}
          onChangeTheme={setTheme}
          onCycleEyeComfort={cycleEyeComfort}
          onRefresh={() => void performSync(true)}
          onOpenArchive={(file) => void handleOpenArchive(file)}
          onSignOut={() => void handleSignOut()}
          onOpenNotebookPage={openNotebookPage}
          onOpenNotebookIndex={(notebookId) => setActiveView({ kind: "index", notebookId })}
          resumeMap={resumeMap}
        />
      )}

      {/* Accidental Back-Swipe / Exit Confirmation Modal */}
      {showLeaveConfirm && (
        <div className="modal-backdrop" onClick={() => setShowLeaveConfirm(false)}>
          <div className="modal-card glass-panel" onClick={(e) => e.stopPropagation()} role="alertdialog" aria-modal="true">
            <h3>{activeView.kind === "hub" ? "Leave InkFlow Reader?" : "Leave reading session?"}</h3>
            <p className="muted-sm">
              You triggered a browser back gesture. Do you want to stay on this page, return to Library, or exit the site?
            </p>
            <div className="modal-actions modal-actions-wrap">
              <button
                type="button"
                className="btn-primary-accent"
                onClick={() => setShowLeaveConfirm(false)}
              >
                Stay Here
              </button>
              {activeView.kind !== "hub" && (
                <button
                  type="button"
                  className="btn-secondary-glass"
                  onClick={() => {
                    setShowLeaveConfirm(false);
                    setActiveView({ kind: "hub" });
                  }}
                >
                  Go to Library
                </button>
              )}
              <button
                type="button"
                className="btn-danger-ghost"
                onClick={() => {
                  setShowLeaveConfirm(false);
                  allowNextPopRef.current = true;
                  window.history.go(-2);
                }}
              >
                Leave Site
              </button>
            </div>
          </div>
        </div>
      )}

      {eyeOverlayEl}
    </>
  );
};
