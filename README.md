<p align="center">
  <img src="web-viewer/public/logo.svg" width="96" alt="InkFlow logo" />
</p>

<h1 align="center">InkFlow</h1>

<p align="center">
  Ultra-low-latency native Android handwriting &amp; DSA notebook studio with live Cloudflare R2 sync, Google Drive backups, and a Tauri-ready read-only Web Reader — built to scale cleanly from <strong>5&quot; phones to 14&quot; tablets</strong>.
</p>

<p align="center">
  <a href="https://github.com/RayAashish/inkflow/releases/latest"><strong>Download Latest APK</strong></a>
  ·
  <a href="https://inkflow-reader.vercel.app"><strong>Open Live Web Reader</strong></a>
  ·
  <a href="docs/RESPONSIVE_DESIGN.md">Responsive Guide</a>
  ·
  <a href="ARCHITECTURE.md">Architecture</a>
  ·
  <a href="CHANGELOG.md">Changelog</a>
</p>

---

## Highlights

- **Near-Zero-Latency Native Ink Engine (`ink-engine/`)**: Powered by AndroidX Ink (`FrontBufferedRenderer`), pressure-sensitive Fountain Pen, Chisel Highlighter (zero lag), Bold Marker, textured Graphite Pencil (`2H`/`HB`/`2B`/`6B`), and instant 4-pass Neon Glow.
- **Responsive Liquid-Glass UI (5&quot; Phones → 14&quot; Tablets)**: Adaptive Study Hub header, wrapping breadcrumbs & hero cards, responsive Book Index (`INDEX`), constrained dialogs, and scrollable toolbars — see [docs/RESPONSIVE_DESIGN.md](docs/RESPONSIVE_DESIGN.md).
- **Real-World Book Mode + Infinite Mode**: Physical ISO A4 (`2100×2970`) notebooks with interactive page-curl, grouped multi-page Book Index with drag-to-reorder, continuation insertion, and Book PDF export — plus optional `Book + Infinite` pages.
- **Multi-Page PDF & Photo Embedding**: Import multi-page syllabus PDFs or multiple notebook photos directly as standalone pages you can annotate over and export back to PDF.
- **Pro UML Studio & DSA Problem Companion**: Built-in UML diagramming engine, LeetCode/Codeforces/GFG/Code360 problem fetcher, floating reference drawer, and spaced-repetition review queue.
- **Live Cloud Sync with `$0.00` Hard Guard (`cloudflare-sync/`)**: Cloudflare Worker + D1 metadata + private R2 bucket + Durable Object WebSocket Hibernation with hard monthly circuit breakers (`8.5 GB` storage, `800k` Class A, `8M` Class B) so you are never billed a single penny.
- **Read-Only Web & Tauri v2 Desktop Reader (`web-viewer/`)**: Google Sign-In read-only React/TypeScript viewer deployed at [inkflow-reader.vercel.app](https://inkflow-reader.vercel.app) with live WebSocket deltas, IndexedDB SHA-256 caching, `.zip`/`.inkflow` offline backup mode, and zero-rewrite Tauri v2 packaging ([web-viewer/TAURI_READINESS.md](web-viewer/TAURI_READINESS.md)).

## Screen-Size Compatibility Matrix

| Device Class | Viewport Width | Study Hub Layout | Book Index (`INDEX`) | Dialogs & Drawers |
| --- | --- | --- | --- | --- |
| Compact Phone (5&quot;–6.9&quot;) | `< 600 dp` | 2-row frosted header, stacked breadcrumbs & utilities, 2-col folder tiles, full-width book cards | Full-bleed sheet, `50dp` margin rule, wrapped `FlowRow` actions & filter | `fillMaxWidth` + `14dp` side inset |
| Foldable / Mini Tablet (7&quot;–8&quot;) | `600–719 dp` | 2-row header, inline breadcrumbs, adaptive 3–4 col grid | Centered ISO A4 sheet (`76dp` margin rule) | Centered, `widthIn(max)` |
| Tablet Portrait / Landscape (10&quot;–11&quot;) | `720–999 dp` | Single-row header (`widthIn` title guard), inline actions & utilities | Centered ISO A4 sheet (`max 840dp`) | Centered, `widthIn(max)` |
| Large Tablet (12&quot;–14&quot;) | `≥ 1000 dp` | Spacious `28dp` margins, single-row header, `176dp` adaptive grid | Centered ISO A4 sheet (`max 840dp`) | Centered, `widthIn(max)` |

## Repository Structure

```text
inkflow/
├── app/                # Jetpack Compose Android app (Study Hub, Canvas, Index, UML, Sync UI)
├── ink-engine/         # AndroidX Ink canvas, paper templates, page curl & PDF/PNG rendering
├── document/           # .inkpage v1–v4 binary format, CRC32 serializer, images & text boxes
├── library/            # Room DB, repositories, CloudSyncEngine, Google Drive & GitHub backup
├── design-system/      # Liquid-Glass Material 3 theme tokens
├── cloudflare-sync/    # $0.00-guarded Cloudflare Worker + D1 + R2 + Durable Object WebSocket
├── web-viewer/         # Read-only React/Vite/TS Web & Tauri v2 Desktop Reader
├── docs/               # Responsive design guide, binary format spec, backup & test docs
├── scripts/            # Safe device install & helper scripts
└── .github/workflows/  # CI/CD: Android unit tests, Worker guard, Web Reader build & APK releases
```

## Quick Start

### Android App
Requires **JDK 21** and **Android SDK 36** (`minSdk 33`).

```bash
./gradlew testDebugUnitTest --console=plain
./gradlew :app:assembleRelease
```

The signed (when `local.properties` defines `RELEASE_KEYSTORE_*`) R8 APK is generated at `app/build/outputs/apk/release/InkFlow.apk`.

> **Signing & secrets hygiene:** `local.properties`, `secrets/`, `*.jks`, `*.keystore`, and `*.env*` are strictly gitignored. See `.env.example` for template keys.

### Read-Only Web Reader (`web-viewer/`)
```bash
cd web-viewer
npm install
npm test
npm run dev      # http://localhost:5173
npm run build    # Static dist/ for Vercel or Tauri v2
```

### Cloudflare Free-Tier Sync Worker (`cloudflare-sync/`)
```bash
cd cloudflare-sync
npm install
npm test
npm run typecheck
```

## Documentation Index

- [docs/MATH_AND_SYLLABUS_TOOLS.md](docs/MATH_AND_SYLLABUS_TOOLS.md) — Coordinate Graph, Ruler/Protractor/Set Square/Compass, Scientific Calculator &amp; Floating Syllabus Watcher
- [docs/RESPONSIVE_DESIGN.md](docs/RESPONSIVE_DESIGN.md) — Breakpoints, Compose layout safeguards & phone/tablet QA checklist
- [ARCHITECTURE.md](ARCHITECTURE.md) — Multi-module Android architecture
- [PERFORMANCE.md](PERFORMANCE.md) — Low-latency ink pipeline notes
- [docs/FORMAT.md](docs/FORMAT.md) — `.inkpage` binary specification (v1–v4)
- [docs/backup-design.md](docs/backup-design.md) — Backup & restore strategy
- [web-viewer/TAURI_READINESS.md](web-viewer/TAURI_READINESS.md) — Packaging the web reader as a native desktop app with Tauri v2
- [CHANGELOG.md](CHANGELOG.md) — Full version history

## Versioning & Releases

InkFlow uses date-based releases (`vYYYY.MM.DD[.patch]`). Pushing a tag matching `v*` triggers `.github/workflows/android-ci-cd.yml`, which runs all Android, Worker, and Web Reader checks before building `InkFlow.apk` and publishing a GitHub Release automatically.

## License

MIT — see [LICENSE](LICENSE).
