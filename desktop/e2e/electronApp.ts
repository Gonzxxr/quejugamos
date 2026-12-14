import { _electron as electron, type ElectronApplication } from '@playwright/test'
import { join } from 'node:path'

/**
 * Abre la app compilada contra el backend falso. El navegador del sistema se reemplaza por un fetch desde
 * el proceso principal, que sigue la redirección del login hasta el loopback de la app.
 */
export async function launchApp(apiUrl: string): Promise<ElectronApplication> {
  const app = await electron.launch({
    args: [join(import.meta.dirname, '..')],
    env: { ...process.env, QJ_API_URL: apiUrl, ELECTRON_RENDERER_URL: '' }
  })
  await app.evaluate(({ shell }) => {
    shell.openExternal = async (url: string) => {
      await fetch(url, { redirect: 'follow' })
    }
  })
  return app
}
