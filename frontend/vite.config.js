import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

const backendTarget = process.env.VITE_API_TARGET || "http://localhost:8080";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      "/api": {
        target: backendTarget,
        changeOrigin: true
      },
      "/actuator": {
        target: backendTarget,
        changeOrigin: true
      },
      "/swagger-ui": {
        target: backendTarget,
        changeOrigin: true
      },
      "/swagger-ui.html": {
        target: backendTarget,
        changeOrigin: true
      },
      "/v3": {
        target: backendTarget,
        changeOrigin: true
      }
    }
  }
});
