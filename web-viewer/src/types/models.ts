export type ThemeId = "paper" | "sepia" | "night";

export type EyeComfortLevel = "off" | "gentle" | "warm" | "reading";

export type ReadingModeStyle = "scroll" | "page";

export type PaperTemplateName =
  | "BLANK"
  | "RULED"
  | "GRID"
  | "DOT"
  | "CORNELL"
  | "HEX"
  | "COORDINATE_GRAPH"
  | "ISOMETRIC"
  | "ENGINEERING_GRID"
  | "POLAR_GRAPH"
  | "WIDE_RULED"
  | "LEGAL_PAD"
  | "MUSIC_STAFF"
  | "TWO_COLUMN"
  | "SEYES";

export const PAPER_TEMPLATES: PaperTemplateName[] = [
  "BLANK",
  "RULED",
  "GRID",
  "DOT",
  "CORNELL",
  "HEX",
  "COORDINATE_GRAPH",
  "ISOMETRIC",
  "ENGINEERING_GRID",
  "POLAR_GRAPH",
  "WIDE_RULED",
  "LEGAL_PAD",
  "MUSIC_STAFF",
  "TWO_COLUMN",
  "SEYES",
];

export type StrokeFamily =
  | "PEN"
  | "HIGHLIGHTER"
  | "MARKER"
  | "NEON_GLOW"
  | "PENCIL";

export type FontStyleType = "SANS" | "SERIF" | "MONOSPACE";

export type LayoutMode =
  | "NOTEBOOK_A4"
  | "BOOK_INFINITE"
  | "FIXED_A4"
  | "INFINITE";

export interface SyncFolderRecord {
  folderId: string;
  parentFolderId: string | null;
  name: string;
  colorHex: string | null;
  isPinned: boolean;
  createdAt: number;
  modifiedAt: number;
  iconKey: string | null;
}

export interface SyncNotebookRecord {
  notebookId: string;
  folderId: string | null;
  title: string;
  pageCount: number;
  isStarred: boolean;
  createdAt: number;
  modifiedAt: number;
  iconKey: string | null;
  lastPageIndex: number;
  pageLayoutMode: string;
}

export interface SyncPageRecord {
  pageId: string;
  notebookId: string;
  pageIndex: number;
  title: string;
  template: string;
  strokeCount: number;
  createdAt: number;
  modifiedAt: number;
  isProblemPage: boolean;
  sourceUrl: string | null;
  difficulty: string | null;
  problemStatus: string;
  timeTakenMinutes: number;
  tags: string;
  approachSummary: string;
  timeComplexity: string;
  spaceComplexity: string;
  codeSnippet: string;
  codeLanguage: string;
  revisitIntervalDays: number;
  nextReviewTimestamp: number;
  isDeleted: boolean;
  deletedAt: number | null;
  problemDescriptionHtml: string | null;
  testCasesJson: string | null;
}

export interface SyncLibrarySnapshot {
  version: number;
  updatedAt: number;
  deviceId: string;
  folders: SyncFolderRecord[];
  notebooks: SyncNotebookRecord[];
  pages: SyncPageRecord[];
}

export interface SyncQuotaStatus {
  month: string;
  email: string;
  classAOps: number;
  maxClassAOps: number;
  classBOps: number;
  maxClassBOps: number;
  storedBytes: number;
  maxStorageBytes: number;
  currentRev: number;
  guardTriggered: boolean;
}

export interface SyncChangeEntry {
  rev: number;
  obj_key: string;
  op: string;
  sha256: string | null;
  size_bytes: number;
  updated_at: number;
  device_id: string | null;
}

export interface SyncChangesResponse {
  currentRev: number;
  changes: SyncChangeEntry[];
  hasMore: boolean;
}

export interface SyncWsTicketResponse {
  ticket: string;
  expiresInSec: number;
}

export interface WsDeltaMessage {
  type: "delta" | "pong" | "error";
  rev?: number;
  objKey?: string;
  op?: string;
  sha256?: string | null;
  sizeBytes?: number;
  deviceId?: string | null;
  message?: string;
}

export interface StrokePoint {
  x: number;
  y: number;
  pressure: number;
}

export interface ParsedStroke {
  strokeId: string;
  family: StrokeFamily;
  colorArgb: number;
  size: number;
  epsilon: number;
  points: StrokePoint[];
}

export interface CanvasImage {
  id: string;
  type: string; // "image" | "page_bg"
  assetRef: string;
  x: number;
  y: number;
  width: number;
  height: number;
  rotation: number;
  zIndex: number;
}

export interface CanvasTextBox {
  id: string;
  type: string;
  text: string;
  x: number;
  y: number;
  width: number;
  height: number;
  fontSizeSp: number;
  fontStyle: FontStyleType;
  isBold: boolean;
  isItalic: boolean;
  isUnderline: boolean;
  textColorArgb: number;
  isFilled: boolean;
  fillColorArgb: number;
  isBordered: boolean;
  borderColorArgb: number;
  rotation: number;
  zIndex: number;
}

export interface ParsedInkPage {
  version: number;
  pageId: string;
  notebookId: string;
  pageIndex: number;
  title: string;
  template: PaperTemplateName;
  createdAt: number;
  modifiedAt: number;
  strokes: ParsedStroke[];
  images: CanvasImage[];
  textBoxes: CanvasTextBox[];
}

export interface GoogleUserSession {
  idToken: string;
  email: string;
  name: string;
  picture: string | null;
  expMs: number;
  sessionKind?: "reader_session" | "google_id_token";
}

export type LiveConnectionState =
  | "idle"
  | "connecting"
  | "live"
  | "syncing"
  | "offline"
  | "guard_paused"
  | "auth_expired"
  | "error";

export interface LoadedArchiveData {
  sourceName: string;
  snapshot: SyncLibrarySnapshot;
  pagesByKey: Map<string, Uint8Array>;
  assetsByKey: Map<string, Uint8Array>;
}
