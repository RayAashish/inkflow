import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// Pure static SPA build (base: "./") compatible with BOTH Vercel AND Tauri v2 (`frontendDist: "../dist"`)
export default defineConfig({
  base: "./",
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
  },
  build: {
    outDir: "dist",
    emptyOutDir: true,
    target: "es2022",
  },
});
