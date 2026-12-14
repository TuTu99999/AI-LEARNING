import { defineConfig, loadEnv } from "vite";
import react from "@vitejs/plugin-react";

// https://vitejs.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "VITE_");
  return {
  server: {
    host: "0.0.0.0", // Bind to all network interfaces
    proxy: {
      '/api': {
        target: env.VITE_BASE_URL || 'http://localhost:8081',
        changeOrigin: true,
        secure: false,
      }
    }
  },
  optimizeDeps: {
    include: [
      'react-slick',
      'react-h5-audio-player',
      'react-quill',
      'axios',
      'react-router-dom'
    ]
  },
  plugins: [react()],
  build: {
    sourcemap: env.VITE_BUILD_SOURCEMAP === "true",
    outDir: "build", // Specify the output directory (relative to project root).
  },
  };
});
