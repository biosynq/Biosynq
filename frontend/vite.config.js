import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],

  // Impostazioni del server di sviluppo (quello acceso da "npm run dev").
  server: {
    // PROXY: ogni richiesta che inizia con /api (es. /api/v1/stazioni) Vite non la gestisce lui,
    // ma la gira al backend Spring Boot su localhost:8080 e poi ci restituisce la risposta.
    // Così per il browser esiste un solo server (localhost:5173): niente blocchi tra "siti diversi"
    // e il cookie del login viene mandato da solo.
    // Vale SOLO in sviluppo: su Render sito e backend saranno già lo stesso server.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
