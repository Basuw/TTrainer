import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  // Pas de fichiers intégrés en data: ; la politique de sécurité du site les refuse.
  build: { assetsInlineLimit: 0 },
  server: { proxy: { '/api': 'http://localhost:8080' } },
})
