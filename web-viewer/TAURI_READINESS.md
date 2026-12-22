# Tauri v2 Desktop Packaging Guide — InkFlow Reader

`web-viewer/` is intentionally engineered as a **pure static Vite SPA** (`base: "./"`, zero SSR routes, zero Node runtime dependencies in `src/`) so you can package the **exact same code** as a native macOS / Windows / Linux desktop app with **Tauri v2** whenever you are ready.

## Why It Works Out of the Box

- **Relative asset base (`base: "./"`)** in `vite.config.ts` works seamlessly under `tauri://localhost` and `https://tauri.localhost`.
- **Cloudflare Worker CORS** in `cloudflare-sync/src/index.ts` already allows `tauri://localhost` and `http(s)://tauri.localhost`.
- **Platform storage boundary** lives cleanly in `src/platform/storage.ts` and `src/platform/tauriAdapter.ts`. UI components never call `indexedDB` directly.
- **Runtime detection** via `isTauriRuntime()` in `src/platform/config.ts` switches UI labels automatically.
- **Strictly read-only sync client** (`src/sync/syncClient.ts`) uses standard Web `fetch`, `WebSocket`, and `DecompressionStream("gzip")`.

## 5-Minute Desktop Setup

From `dream-note-taking-app/web-viewer/`:

```bash
npm install -D @tauri-apps/cli
npx tauri init
```

When prompted by `tauri init`, enter:
- **App name:** `InkFlow Reader`
- **Window title:** `InkFlow Reader`
- **Web assets location (`frontendDist`):** `../dist`
- **Dev server URL (`devUrl`):** `http://localhost:5173`
- **Frontend dev command:** `npm run dev`
- **Frontend build command:** `npm run build`

Then build or run natively:

```bash
npx tauri dev     # Live desktop window with hot reload
npx tauri build   # Produces native .dmg / .msi / .AppImage
```

## Google Sign-In Note for Desktop

Google Identity Services (`gsi/client`) requires an HTTP(S) origin listed in **Authorized JavaScript origins** (popup flow doesn't work directly from `tauri://localhost`). For desktop packaging, pick either:
1. **Recommended:** Use Tauri's loopback redirect (`http://127.0.0.1:<port>`) with `@tauri-apps/plugin-shell` opening the system browser to Google OAuth + PKCE, then pass the returned ID token to `syncClient.saveSession(...)`.
2. Add `http://127.0.0.1:5173` in Google Cloud Console for local Tauri dev via `devUrl`.

## Optional: Native Disk Cache (`src/platform/tauriAdapter.ts`)

By default, Tauri's WebView already persists IndexedDB across launches. To store `.inkpage` blobs as real files under `AppData/inkflow-cache/`:

1. Install `@tauri-apps/plugin-fs` and `@tauri-apps/plugin-store`.
2. Replace `defaultStorage` in `src/App.tsx` with `createTauriStorage()`.
3. Map `kvGet`/`kvSet` to `Store` and `blobGet`/`blobSet` to `readFile`/`writeFile` inside `BaseDirectory.AppData`.
