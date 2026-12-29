import React, { useEffect, useRef, useState } from "react";
import { BookOpen, FolderOpen, Lock, ShieldCheck, Zap } from "lucide-react";
import { APP_VERSION, GOOGLE_WEB_CLIENT_ID, getRuntimeLabel } from "../platform/config";
import type { ThemeId } from "../types/models";
import { InkFlowLogo } from "./InkFlowLogo";
import { ThemeSwitcher } from "./ThemeSwitcher";

interface SignInScreenProps {
  theme: ThemeId;
  onChangeTheme: (theme: ThemeId) => void;
  onCredential: (idToken: string) => void;
  onOpenArchive: (file: File) => void;
  errorMessage: string | null;
  expiredEmail?: string | null;
}

export const SignInScreen: React.FC<SignInScreenProps> = ({
  theme,
  onChangeTheme,
  onCredential,
  onOpenArchive,
  errorMessage,
  expiredEmail,
}) => {
  const isDarkTheme = theme !== "paper";
  const gsiContainerRef = useRef<HTMLDivElement | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [gsiReady, setGsiReady] = useState(false);
  const [gsiError, setGsiError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    let attempts = 0;

    const tryInit = () => {
      if (cancelled) return;
      const gsi = window.google?.accounts?.id;
      if (!gsi || !gsiContainerRef.current) {
        if (attempts++ < 40) {
          window.setTimeout(tryInit, 150);
        } else {
          setGsiError(
            "Google Sign-In script could not load. Check your network or open a local .zip / .inkflow backup below."
          );
        }
        return;
      }

      try {
        gsi.initialize({
          client_id: GOOGLE_WEB_CLIENT_ID,
          callback: (resp) => {
            if (resp.credential) {
              onCredential(resp.credential);
            } else {
              setGsiError("Google Sign-In did not return a credential token.");
            }
          },
          auto_select: false,
          cancel_on_tap_outside: true,
        });

        gsiContainerRef.current.innerHTML = "";
        gsi.renderButton(gsiContainerRef.current, {
          theme: isDarkTheme ? "filled_black" : "outline",
          size: "large",
          text: "continue_with",
          shape: "pill",
          width: 300,
          logo_alignment: "left",
        });
        setGsiReady(true);
        setGsiError(null);
      } catch (e) {
        setGsiError(e instanceof Error ? e.message : "Failed to initialize Google Sign-In.");
      }
    };

    tryInit();
    return () => {
      cancelled = true;
    };
  }, [isDarkTheme, onCredential]);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (file) onOpenArchive(file);
    e.target.value = "";
  };

  return (
    <div className="signin-shell">
      <div className="signin-theme-btn">
        <ThemeSwitcher theme={theme} onChangeTheme={onChangeTheme} compact />
      </div>

      <div className="signin-card glass-panel">
        <div className="signin-brand">
          <InkFlowLogo size={68} className="signin-logo" />
          <div className="signin-badge-row">
            <span className="pill pill-teal">
              <Zap size={12} /> LIVE READ-ONLY
            </span>
            <span className="pill pill-blue">{getRuntimeLabel()}</span>
          </div>
          <h1>InkFlow Reader</h1>
          <p className="signin-subtitle">
            Read your live-synced handwritten notebooks, A4 Books, grouped Topic Indexes, and embedded PDFs right from your browser — with zero edit risk.
          </p>
        </div>

        {(errorMessage || expiredEmail || gsiError) && (
          <div className="signin-alert" role="alert">
            {expiredEmail && !errorMessage && (
              <span>Session for <strong>{expiredEmail}</strong> expired. Sign in again to refresh live sync.</span>
            )}
            {errorMessage && <span>{errorMessage}</span>}
            {!errorMessage && gsiError && <span>{gsiError}</span>}
          </div>
        )}

        <div className="signin-cta-area">
          <div ref={gsiContainerRef} className="gsi-button-slot" />
          {!gsiReady && !gsiError && (
            <div className="gsi-loading">Loading Google Sign-In…</div>
          )}

          <div className="signin-divider">
            <span>stays signed in for 90 days on this browser</span>
          </div>

          <button
            type="button"
            className="btn-secondary-glass signin-file-btn"
            onClick={() => fileInputRef.current?.click()}
          >
            <FolderOpen size={16} />
            Open Local .zip / .inkflow Backup
          </button>
          <input
            ref={fileInputRef}
            type="file"
            accept=".zip,.inkflow,application/zip"
            hidden
            onChange={handleFileChange}
          />
        </div>

        <div className="signin-features">
          <div className="feature-chip">
            <ShieldCheck size={15} />
            <span>$0.00 Guarded R2 Sync</span>
          </div>
          <div className="feature-chip">
            <BookOpen size={15} />
            <span>ISO A4 Book & Index Parity</span>
          </div>
          <div className="feature-chip">
            <Lock size={15} />
            <span>Strict Read-Only Viewer</span>
          </div>
        </div>

        <footer className="signin-footer">
          v{APP_VERSION} · Tauri v2 Desktop-Ready · IndexedDB Offline Cache
        </footer>
      </div>
    </div>
  );
};
