import { defineConfig } from '@playwright/test'

// Graba los clips de la página web (web/media) con la app real y datos de demo. No es una prueba: se corre a mano con
// `npm run capture` cuando cambia la app.
export default defineConfig({
  testDir: '.',
  testMatch: '*.capture.ts',
  timeout: 120_000,
  workers: 1,
  reporter: 'list'
})
