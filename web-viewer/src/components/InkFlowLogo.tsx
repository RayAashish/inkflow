import React from "react";

interface InkFlowLogoProps {
  size?: number;
  className?: string;
}

/**
 * Exact vector replica of the InkFlow v2026.12.08+ app icon
 * (liquid aurora ribbons + obsidian-gold fountain nib on a frosted pearl squircle).
 */
export const InkFlowLogo: React.FC<InkFlowLogoProps> = ({ size = 40, className }) => {
  const uid = React.useId().replace(/:/g, "");
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="0 0 108 108"
      width={size}
      height={size}
      className={className}
      aria-hidden="true"
    >
      <defs>
        <radialGradient id={`pearl_${uid}`} cx="50%" cy="38%" r="70%">
          <stop offset="0%" stopColor="#FFFFFF" />
          <stop offset="72%" stopColor="#F8FAFC" />
          <stop offset="100%" stopColor="#E8F0FA" />
        </radialGradient>
        <linearGradient id={`wave1_${uid}`} x1="22" y1="66" x2="85" y2="32" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#4F46E5" />
          <stop offset="52%" stopColor="#06B6D4" />
          <stop offset="100%" stopColor="#10B981" />
        </linearGradient>
        <linearGradient id={`wave2_${uid}`} x1="25" y1="75" x2="85" y2="68" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#EC4899" />
          <stop offset="45%" stopColor="#F43F5E" />
          <stop offset="100%" stopColor="#F59E0B" />
        </linearGradient>
        <linearGradient id={`nib_${uid}`} x1="43" y1="20" x2="65" y2="53" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#0F172A" />
          <stop offset="55%" stopColor="#1E293B" />
          <stop offset="100%" stopColor="#312E81" />
        </linearGradient>
        <linearGradient id={`gold_${uid}`} x1="46" y1="52" x2="62" y2="52" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#F59E0B" />
          <stop offset="50%" stopColor="#FDE047" />
          <stop offset="100%" stopColor="#D97706" />
        </linearGradient>
      </defs>
      <rect
        x="8"
        y="8"
        width="92"
        height="92"
        rx="22"
        fill={`url(#pearl_${uid})`}
        stroke="#DCE6F5"
        strokeWidth="1.8"
      />
      <path
        d="M24,65 C24,44 39,34 53,48 C66,60 79,50 84,32"
        fill="none"
        stroke={`url(#wave1_${uid})`}
        strokeWidth="11.5"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path
        d="M26,75 C40,79 51,66 57,55 C63,42 76,39 82,56 C86,65 73,77 58,77"
        fill="none"
        stroke={`url(#wave2_${uid})`}
        strokeWidth="9.2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path
        d="M26.5,62 C27,47 39.5,40.5 51,51"
        fill="none"
        stroke="#FFFFFF"
        strokeOpacity="0.34"
        strokeWidth="2.1"
        strokeLinecap="round"
      />
      <path
        d="M54,20 L67,42.5 L61,52 L47,52 L41,42.5 Z"
        fill={`url(#nib_${uid})`}
        stroke="#FFFFFF"
        strokeOpacity="0.9"
        strokeWidth="1.5"
        strokeLinejoin="round"
      />
      <line x1="54" y1="23.2" x2="54" y2="37.8" stroke="#FBBF24" strokeWidth="1.3" strokeLinecap="round" />
      <circle cx="54" cy="40.8" r="2.5" fill="#38BDF8" />
      <path d="M46.8,50 L61.2,50 L60.1,53.8 L47.9,53.8 Z" fill={`url(#gold_${uid})`} />
    </svg>
  );
};
