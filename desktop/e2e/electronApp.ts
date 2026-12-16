import { _electron as electron, type ElectronApplication } from '@playwright/test'
import { join } from 'node:path'

/**
 * Abre la app compilada contra el backend falso. El navegador del sistema se reemplaza por un fetch desde
 * el proceso principal, que sigue la redirección del login hasta el loopback de la app.
 */
export async function launchApp(apiUrl: string, extraArgs: string[] = []): Promise<ElectronApplication> {
  const app = await electron.launch({
    // extraArgs: lo que el sistema le pasa a la app al abrir un link (quejugamos://join/...).
    args: [join(import.meta.dirname, '..'), ...extraArgs],
    env: { ...process.env, QJ_API_URL: apiUrl, ELECTRON_RENDERER_URL: '' }
  })
  await app.evaluate(({ shell }, api) => {
    // El login sigue la redirección hasta el loopback; Steam y cualquier otra cosa solo se anotan (sin salir a internet).
    const opened: string[] = []
    ;(globalThis as { __opened?: string[] }).__opened = opened
    shell.openExternal = async (url: string) => {
      if (url.startsWith(api)) await fetch(url, { redirect: 'follow' })
      else opened.push(url)
    }
  }, apiUrl)
  return app
}

/** Las URLs que la app pidió abrir fuera del login (por ejemplo, Steam). */
export async function openedUrls(app: ElectronApplication): Promise<string[]> {
  return app.evaluate(() => (globalThis as { __opened?: string[] }).__opened ?? [])
}
