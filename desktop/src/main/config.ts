/**
 * URL del backend, en este orden:
 * 1. `QJ_API_URL` al ejecutar (para desarrollo y pruebas);
 * 2. `MAIN_VITE_API_URL` al compilar, que queda fija dentro del instalador (así un amigo no configura nada);
 * 3. el backend local.
 * Se valida al arrancar: un valor raro no debería terminar mandando tokens a cualquier lado.
 */
export const apiUrl = resolveApiUrl(process.env['QJ_API_URL'] || import.meta.env.MAIN_VITE_API_URL)

export function resolveApiUrl(raw: string | undefined): string {
  const value = raw?.trim() || 'http://localhost:8080'
  const url = new URL(value)
  const local = url.hostname === 'localhost' || url.hostname === '127.0.0.1'
  if (url.protocol !== 'https:' && !(url.protocol === 'http:' && local)) {
    throw new Error(`QJ_API_URL tiene que ser https (o http local): ${value}`)
  }
  return url.origin
}
