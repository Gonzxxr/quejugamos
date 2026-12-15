import { afterEach, describe, expect, it } from 'vitest'
import { fakeBackend, json } from '../test/fakeBackend'
import { loginWithSteam, newState } from './login'

const TOKENS = { accessToken: 'acc', refreshToken: 'ref', tokenType: 'Bearer', expiresInSeconds: 900 }
let backend: Awaited<ReturnType<typeof fakeBackend>>

afterEach(async () => backend?.close())

/** Simula el navegador: entra a la URL del login y "vuelve de Steam" al redirect_uri con lo que diga el test. */
function browser(back: (state: string) => string) {
  const opened: URL[] = []
  return {
    opened,
    openExternal: async (url: string) => {
      const u = new URL(url)
      opened.push(u)
      const redirect = u.searchParams.get('redirect_uri')!
      const state = u.searchParams.get('state')!
      setTimeout(() => void fetch(`${redirect}?${back(state)}`), 5)
    }
  }
}

/** La comprobación previa de que el servidor responde no es parte de lo que se quiere mirar en estos tests. */
const withoutHealthCheck = (requests: { path: string }[]) => requests.filter((r) => r.path !== '/actuator/health')

describe('loginWithSteam', () => {
  it('abre el login del backend con un state al azar y canjea el código con ese mismo state', async () => {
    backend = await fakeBackend((req, res) => json(res, 200, TOKENS))
    const b = browser((state) => `code=codigo-1&state=${state}`)

    const r = await loginWithSteam({ apiUrl: backend.url, openExternal: b.openExternal, newState: () => 'state-fijo-de-prueba-123' })

    expect(r).toEqual({ ok: true, data: TOKENS })
    const opened = b.opened[0]!
    expect(opened.origin + opened.pathname).toBe(`${backend.url}/api/v1/auth/steam/login`)
    expect(opened.searchParams.get('state')).toBe('state-fijo-de-prueba-123')
    expect(opened.searchParams.get('redirect_uri')).toMatch(/^http:\/\/127\.0\.0\.1:\d+\/callback$/)
    expect(withoutHealthCheck(backend.requests)).toEqual([
      { method: 'POST', path: '/api/v1/auth/token', auth: null, body: { code: 'codigo-1', state: 'state-fijo-de-prueba-123' } }
    ])
  })

  it('si Steam rechaza, no pide tokens', async () => {
    backend = await fakeBackend((req, res) => json(res, 200, TOKENS))
    const b = browser((state) => `error=login_failed&state=${state}`)

    const r = await loginWithSteam({ apiUrl: backend.url, openExternal: b.openExternal })

    expect(r).toEqual({ ok: false, error: { kind: 'login_failed', reason: 'rejected' } })
    expect(withoutHealthCheck(backend.requests)).toHaveLength(0)
  })

  it('si el servidor está apagado avisa y no abre el navegador', async () => {
    const b = browser((state) => `code=x&state=${state}`)

    // Un puerto donde no escucha nadie, como cuando el backend de Gonza está apagado.
    const r = await loginWithSteam({ apiUrl: 'http://127.0.0.1:1', openExternal: b.openExternal })

    expect(r).toEqual({ ok: false, error: { kind: 'offline' } })
    expect(b.opened).toHaveLength(0)
  })

  it('con el servidor vivo, aunque conteste con error, sigue con el login', async () => {
    backend = await fakeBackend((req, res) => json(res, req.path === '/actuator/health' ? 503 : 200, TOKENS))
    const b = browser((state) => `code=codigo-2&state=${state}`)

    const r = await loginWithSteam({ apiUrl: backend.url, openExternal: b.openExternal })

    expect(r).toEqual({ ok: true, data: TOKENS })
  })

  it('un código vencido o ya usado es un login rechazado', async () => {
    backend = await fakeBackend((req, res) => json(res, 400, { detail: 'Codigo invalido' }))
    const b = browser((state) => `code=viejo&state=${state}`)

    const r = await loginWithSteam({ apiUrl: backend.url, openExternal: b.openExternal })

    expect(r).toEqual({ ok: false, error: { kind: 'login_failed', reason: 'rejected' } })
  })

  it('se corta por tiempo si el usuario nunca vuelve', async () => {
    backend = await fakeBackend((req, res) => json(res, 200, TOKENS))

    const r = await loginWithSteam({ apiUrl: backend.url, openExternal: async () => {}, timeoutMs: 30 })

    expect(r).toEqual({ ok: false, error: { kind: 'login_failed', reason: 'timeout' } })
  })

  it('se puede cancelar', async () => {
    backend = await fakeBackend((req, res) => json(res, 200, TOKENS))
    const abort = new AbortController()

    const pending = loginWithSteam({ apiUrl: backend.url, openExternal: async () => void setTimeout(() => abort.abort(), 5) }, abort.signal)

    expect(await pending).toEqual({ ok: false, error: { kind: 'login_failed', reason: 'cancelled' } })
  })
})

describe('newState', () => {
  it('cumple el formato que acepta el backend y no se repite', () => {
    const a = newState()
    expect(a).toMatch(/^[A-Za-z0-9_-]{16,128}$/)
    expect(newState()).not.toBe(a)
  })
})
