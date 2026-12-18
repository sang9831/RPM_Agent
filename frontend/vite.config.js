import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";

// 개발 서버는 3000번 (서버 CORS 기본값 FRONTEND_ORIGIN=http://localhost:3000과 맞춤).
// 개발 중에는 /api를 로컬 Spring 서버로 넘겨서 CORS 없이 붙습니다.
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 3000,
    strictPort: true,
    proxy: {
      "/api": "http://localhost:8080",
    },
  },
});
