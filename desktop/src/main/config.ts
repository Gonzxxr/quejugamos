/**
 * URL del backend. En desarrollo, el local; se cambia con QJ_API_URL.
 * Se valida al arrancar: un valor raro no debería terminar mandando tokens a cualquier lado.
 */
export const apiUrl = resolveApiUrl(process.env['QJ_API_URL'])

export function resolveApiUrl(raw: string | undefined): string {
  const value = raw?.trim() || 'http://localhost:8080'
  const url = new URL(value)
  const local = url.hostname === 'localhost' || url.hostname === '127.0.0.1'
  if (url.protocol !== 'https:' && !(url.protocol === 'http:' && local)) {
    throw new Error(`QJ_API_URL tiene que ser https (o http local): ${value}`)
  }
  return url.origin
}
