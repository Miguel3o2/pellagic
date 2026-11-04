import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Where the Spring Boot API lives during development. Override with
// VITE_BACKEND_URL when the backend runs somewhere other than :8080.
const backend = process.env.VITE_BACKEND_URL || 'http://localhost:8080'

const proxy = {
  target: backend,
  changeOrigin: true,
}

export default defineConfig({
  plugins: [react()],
  assetsInclude: ['**/*.pdf'],
  server: {
    port: 5173,
    proxy: {
      '/api': proxy,
      '/oauth2': proxy,
      '/login/oauth2': proxy,
    },
  },
  // The browser smoke suite serves this build, so the preview server keeps the
  // same API proxy as development: a page that calls /api/config sees the same
  // failure it would in dev when no backend is running, rather than the SPA
  // fallback answering with HTML.
  preview: {
    port: 4173,
    proxy: {
      '/api': proxy,
      '/oauth2': proxy,
      '/login/oauth2': proxy,
    },
  },
})
