import { resolve } from 'node:path'
import { defineConfig } from 'electron-vite'
import react from '@vitejs/plugin-react'
import type { Plugin } from 'vite'

/**
 * Política de contenido de la ventana. Las imágenes solo vienen del CDN de Steam; la ventana no hace pedidos
 * de red (todo pasa por el proceso principal). En desarrollo Vite necesita scripts en línea y su websocket.
 */
function csp(): Plugin {
  const steamImages = 'https://*.steamstatic.com https://*.akamaihd.net'
  return {
    name: 'qj-csp',
    transformIndexHtml: {
      order: 'pre',
      handler(html, ctx) {
        const dev = Boolean(ctx.server)
        const policy = [
          "default-src 'self'",
          dev ? "script-src 'self' 'unsafe-inline'" : "script-src 'self'",
          "style-src 'self' 'unsafe-inline'",
          `img-src 'self' data: ${steamImages}`,
          "font-src 'self' data:",
          dev ? "connect-src 'self' ws://localhost:* http://localhost:*" : "connect-src 'none'",
          "object-src 'none'",
          "base-uri 'none'",
          "form-action 'none'",
          "frame-src 'none'"
        ].join('; ')
        return html.replace('%QJ_CSP%', policy)
      }
    }
  }
}

export default defineConfig({
  main: {
    build: { outDir: 'out/main' }
  },
  preload: {
    build: {
      outDir: 'out/preload',
      // La ventana corre con sandbox: el preload tiene que ser CommonJS y no puede importar dependencias
      // (solo 'electron'), así que se empaqueta todo adentro.
      externalizeDeps: false,
      rollupOptions: {
        output: { format: 'cjs', entryFileNames: '[name].cjs' }
      }
    }
  },
  renderer: {
    root: 'src/renderer',
    build: {
      outDir: 'out/renderer',
      rollupOptions: { input: resolve(import.meta.dirname, 'src/renderer/index.html') }
    },
    resolve: { alias: { '@shared': resolve(import.meta.dirname, 'src/shared') } },
    plugins: [csp(), react()]
  }
})
