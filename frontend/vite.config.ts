import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// The dev server forwards /api to the Spring Boot backend, so the browser sees one
// origin and the backend needs no CORS configuration for local development.
export default defineConfig({
  plugins: [react()],
  // Product pictures stay files of their own: a page loads only the ones it shows.
  build: { assetsInlineLimit: (file) => (file.endsWith('.webp') ? false : undefined) },
  server: {
    port: 5173,
    proxy: {
      '/api': process.env.NEXORA_API_URL ?? 'http://localhost:8080',
    },
  },
})
