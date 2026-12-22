import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { BookIndexView } from "./components/BookIndexView";
import { PageReader } from "./components/PageReader";
import { SignInScreen } from "./components/SignInScreen";
import { StudyHub } from "./components/StudyHub";
import { loadArchiveFile, parseInkPage } from "./ink/pageSerializer";
import { defaultStorage } from "./platform/storage";
import { decodeGoogleIdToken, ReadOnlySyncClient, SyncApiError } from "./sync/syncClient";
import type {
  GoogleUserSession,
  LiveConnectionState,
  LoadedArchiveData,
  ParsedInkPage,
  SyncLibrarySnapshot,
  SyncQuotaStatus,
} from "./types/models";

type ActiveView =
  | { kind: "hub" }
  | { kind: "index"; notebookId: string }
  | { kind: "reader"; notebookId: string; pageId: string };

const THEME_STORAGE_KEY = "inkflow-reader-theme";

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

export const App: React.FC = () => {
  const syncClientRef = useRef<ReadOnlySyncClient | null>(null);
  if (!syncClientRef.current) {
    syncClientRef.current = new ReadOnlySyncClient(defaultStorage);
  }
  const syncClient = syncClientRef.current;

  const [isDarkMode, setIsDarkMode] = useState<boolean>(() => {
    const saved = localStorage.getItem(THEME_STORAGE_KEY);
    if (saved === "dark") return true;
    if (saved === "light") return false;
    return window.matchMedia?.("(prefers-color-scheme: dark)").matches ?? false;
  });

  const [session, setSession] = useState<GoogleUserSession | null>(null);
  const [expiredEmail, setExpiredEmail] = useState<string | null>(null);
  const [bootDone, setBootDone] = useState(false);

  const [snapshot, setSnapshot] = useState<SyncLibrarySnapshot | null>(null);
  const [archive, setArchive] = useState<LoadedArchiveData | null>(null);
  const [quota, setQuota] = useState<SyncQuotaStatus | null>(null);
  const [connectionState, setConnectionState] = useState<LiveConnectionState>("idle");
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);
  const [syncError, setSyncError] = useState<string | null>(null);

  const [folderStack, setFolderStack] = useState<string[]>([]);
  const [activeView, setActiveView] = useState<ActiveView>({ kind: "hub" });
  const activeViewRef = useRef<ActiveView>(activeView);
  useEffect(() => {
    activeViewRef.current = activeView;
  }, [activeView]);

  // Active page state
  const [parsedPage, setParsedPage] = useState<ParsedInkPage | null>(null);
  const [loadedImages, setLoadedImages] = useState<Map<string, HTMLImageElement>>(new Map());
  const [isLoadingPage, setIsLoadingPage] = useState(false);
  const [pageError, setPageError] = useState<string | null>(null);
  const [pageLoadNonce, setPageLoadNonce] = useState(0);

  // Apply theme attribute to <html>
  useEffect(() => {
    document.documentElement.dataset.theme = isDarkMode ? "dark" : "light";
    localStorage.setItem(THEME_STORAGE_KEY, isDarkMode ? "dark" : "light");
  }, [isDarkMode]);

  // Revoke object URLs when changing images
  const prevImageUrlsRef = useRef<string[]>([]);
  useEffect(() => {
    return () => {
      for (const u of prevImageUrlsRef.current) URL.revokeObjectURL(u);
    };
  }, []);

  // Boot: restore cached session & IndexedDB snapshot immediately for instant load
  useEffect(() => {
    let active = true;
    (async () => {
      const [savedSession, cached] = await Promise.all([
        syncClient.loadPersistedSession(),
        syncClient.loadCachedState(),
      ]);
      if (!active) return;

      if (cached.snapshot) {
        setSnapshot(cached.snapshot);
      }

      if (savedSession) {
        const isExpired = savedSession.expMs > 0 && savedSession.expMs - Date.now() < 60_000;
        if (isExpired) {
          setExpiredEmail(savedSession.email);
          setSession(null);
          await syncClient.saveSession(null);
        } else {
          setSession(savedSession);
        }
      }
      setBootDone(true);
    })();
    return () => {
      active = false;
    };
  }, [syncClient]);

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
          setSyncError("Cloudflare $0.00 Free-Tier Guard paused live reads for this month. Showing cached notes.");
        }

        const libChanged =
          forceLibrary ||
          !snapshot ||
          changes.changes.some((c) => c.obj_key === "meta/library.json");

        if (libChanged) {
          const freshSnap = await syncClient.fetchLibrarySnapshot(true);
          if (freshSnap) setSnapshot(freshSnap);
        }

        // If viewing a page whose binary changed remotely, reload it seamlessly
        if (activeView.kind === "reader") {
          const pageKey = `pages/${activeView.notebookId}/${activeView.pageId}.inkpage`;
          if (changes.changes.some((c) => c.obj_key === pageKey)) {
            setPageLoadNonce((n) => n + 1);
          }
        }

        if (!q.guardTriggered) {
          setConnectionState("live");
        }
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
    [session, archive, syncClient, snapshot, activeView]
  );

  // Start initial sync & live WebSocket delta stream once signed in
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
        const currentView = activeViewRef.current;
        if (msg.objKey === "meta/library.json") {
          void syncClient.fetchLibrarySnapshot(true).then((fresh) => {
            if (fresh) setSnapshot(fresh);
          });
        } else if (
          currentView.kind === "reader" &&
          msg.objKey === `pages/${currentView.notebookId}/${currentView.pageId}.inkpage`
        ) {
          setPageLoadNonce((n) => n + 1);
        }
      },
    });

    return () => disposeWs();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [session?.idToken, archive]);

  // Load binary .inkpage & embedded assets when entering Reader view
  useEffect(() => {
    if (activeView.kind !== "reader") {
      setParsedPage(null);
      setPageError(null);
      return;
    }

    let cancelled = false;
    const { notebookId, pageId } = activeView;
    const canonicalKey = `pages/${notebookId}/${pageId}.inkpage`;

    (async () => {
      setIsLoadingPage(true);
      setPageError(null);
      try {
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
        if (cancelled) return;
        setParsedPage(parsed);

        // Load all embedded CanvasImage / page_bg assets in parallel
        const nextMap = new Map<string, HTMLImageElement>();
        const newUrls: string[] = [];
        await Promise.all(
          parsed.images.map(async (img) => {
            try {
              const assetKey = `assets/${notebookId}/${img.assetRef}`;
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
              if (assetBytes && !cancelled) {
                const el = await bytesToImageElement(assetBytes, img.assetRef);
                newUrls.push(el.src);
                nextMap.set(img.assetRef, el);
              }
            } catch {
              // Skip missing asset gracefully so strokes still render
            }
          })
        );

        if (!cancelled) {
          for (const old of prevImageUrlsRef.current) URL.revokeObjectURL(old);
          prevImageUrlsRef.current = newUrls;
          setLoadedImages(nextMap);
        }
      } catch (err) {
        if (!cancelled) {
          setPageError(err instanceof Error ? err.message : "Failed to decode page.");
        }
      } finally {
        if (!cancelled) setIsLoadingPage(false);
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [activeView, archive, syncClient, pageLoadNonce]);

  const handleGoogleCredential = useCallback(
    (idToken: string) => {
      const decoded = decodeGoogleIdToken(idToken);
      if (!decoded) {
        setAuthError("Could not parse Google Sign-In token.");
        return;
      }
      setAuthError(null);
      setExpiredEmail(null);
      setArchive(null);
      setSession(decoded);
      void syncClient.saveSession(decoded);
    },
    [syncClient]
  );

  const handleOpenArchive = useCallback(async (file: File) => {
    try {
      const loaded = await loadArchiveFile(file);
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
    window.google?.accounts?.id?.disableAutoSelect();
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

  if (!bootDone) {
    return (
      <div className="signin-shell">
        <div className="gsi-loading">Starting InkFlow Reader…</div>
      </div>
    );
  }

  if (!session && !archive) {
    return (
      <SignInScreen
        isDarkMode={isDarkMode}
        onToggleTheme={() => setIsDarkMode((v) => !v)}
        onCredential={handleGoogleCredential}
        onOpenArchive={(file) => void handleOpenArchive(file)}
        errorMessage={authError}
        expiredEmail={expiredEmail}
      />
    );
  }

  if (activeView.kind === "index" && activeNotebook) {
    return (
      <BookIndexView
        notebook={activeNotebook}
        subjectTitle={activeSubjectTitle}
        pages={activeNotebookPages}
        activePageId={activeNotebookPages[activeNotebook.lastPageIndex]?.pageId ?? null}
        isDarkMode={isDarkMode}
        onToggleTheme={() => setIsDarkMode((v) => !v)}
        onBackToLibrary={() => setActiveView({ kind: "hub" })}
        onOpenPage={(pageId) =>
          setActiveView({ kind: "reader", notebookId: activeNotebook.notebookId, pageId })
        }
      />
    );
  }

  if (activeView.kind === "reader" && activeNotebook) {
    return (
      <PageReader
        notebook={activeNotebook}
        pages={activeNotebookPages}
        activePageId={activeView.pageId}
        parsedPage={parsedPage}
        loadedImages={loadedImages}
        isLoadingPage={isLoadingPage}
        pageError={pageError}
        connectionState={connectionState}
        isArchiveMode={Boolean(archive)}
        isDarkMode={isDarkMode}
        onToggleTheme={() => setIsDarkMode((v) => !v)}
        onBackToLibrary={() => setActiveView({ kind: "hub" })}
        onOpenIndex={() => setActiveView({ kind: "index", notebookId: activeNotebook.notebookId })}
        onNavigatePage={(pageId) =>
          setActiveView({ kind: "reader", notebookId: activeNotebook.notebookId, pageId })
        }
        onRetryLoad={() => setPageLoadNonce((n) => n + 1)}
      />
    );
  }

  const displaySnapshot: SyncLibrarySnapshot = activeSnapshot ?? {
    version: 1,
    updatedAt: Date.now(),
    deviceId: "",
    folders: [],
    notebooks: [],
    pages: [],
  };

  return (
    <StudyHub
      snapshot={displaySnapshot}
      session={session}
      archiveSourceName={archive?.sourceName ?? null}
      connectionState={connectionState}
      quota={quota}
      isDarkMode={isDarkMode}
      isRefreshing={isRefreshing}
      syncError={syncError}
      folderStack={folderStack}
      onFolderStackChange={setFolderStack}
      onToggleTheme={() => setIsDarkMode((v) => !v)}
      onRefresh={() => void performSync(true)}
      onOpenArchive={(file) => void handleOpenArchive(file)}
      onSignOut={() => void handleSignOut()}
      onOpenNotebookPage={(notebookId, pageId) =>
        setActiveView({ kind: "reader", notebookId, pageId })
      }
      onOpenNotebookIndex={(notebookId) => setActiveView({ kind: "index", notebookId })}
    />
  );
};
