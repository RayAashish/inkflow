import React from "react";
import { Eye } from "lucide-react";
import type { EyeComfortLevel, ThemeId } from "../types/models";

interface ThemeSwitcherProps {
  theme: ThemeId;
  onChangeTheme: (theme: ThemeId) => void;
  compact?: boolean;
  onDarkChrome?: boolean;
}

const THEMES: { id: ThemeId; label: string }[] = [
  { id: "paper", label: "Paper" },
  { id: "sepia", label: "Sepia" },
  { id: "night", label: "Night" },
];

export const ThemeSwitcher: React.FC<ThemeSwitcherProps> = ({
  theme,
  onChangeTheme,
  compact = false,
  onDarkChrome = false,
}) => (
  <div
    className={`theme-switcher ${compact ? "theme-switcher-compact" : ""} ${onDarkChrome ? "theme-switcher-dark" : ""}`}
    role="group"
    aria-label="Color theme"
  >
    {THEMES.map((t) => (
      <button
        key={t.id}
        type="button"
        className={`theme-seg-btn ${theme === t.id ? "theme-seg-active" : ""}`}
        aria-pressed={theme === t.id}
        onClick={() => onChangeTheme(t.id)}
        title={`${t.label} theme`}
      >
        {t.label}
      </button>
    ))}
  </div>
);

interface EyeComfortButtonProps {
  level: EyeComfortLevel;
  onCycle: () => void;
}

const EYE_LABELS: Record<EyeComfortLevel, string> = {
  off: "Eye Care",
  gentle: "Eye: Gentle",
  warm: "Eye: Warm",
  reading: "Eye: Max",
};

export const EyeComfortButton: React.FC<EyeComfortButtonProps> = ({ level, onCycle }) => (
  <button
    type="button"
    className={`bar-btn ${level !== "off" ? "bar-btn-warm-active" : ""}`}
    onClick={onCycle}
    title="Cycle Eye-Comfort blue-light reading filter (E)"
    aria-pressed={level !== "off"}
  >
    <Eye size={14} />
    <span className="hide-md">{EYE_LABELS[level]}</span>
  </button>
);
