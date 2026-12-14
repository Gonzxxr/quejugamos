import type { ServerResponse } from 'node:http'
import { afterEach, describe, expect, it } from 'vitest'
import { TokenStore } from '../auth/tokenStore'
import { fakeBackend, json, type Recorded } from '../test/fakeBackend'
import { memoryBox, tempFile } from '../test/memoryBox'
import { Session } from './session'

let backend: Awaited<ReturnType<typeof fakeBackend>>
afterEach(async () => backend?.close())

/**
 * Backend con rotación de tokens como el real: cada refresh invalida el anterior, y presentar uno ya usado
 * revoca todo (lo que haría un ladrón). Un pedido con un token de acceso que no es el vigente recibe 401.
 */
function rotatingBackend(opts: { delayMs?: number } = {}) {
  const state = { access: 'acc-1', refresh: 'ref-1', generation: 1, revoked: false, refreshCalls: 0 }
  const handler = async (req: Recorded, res: ServerResponse) => {
    if (req.path === '/api/v1/auth/refresh') {
      state.refreshCalls++
      if (opts.delayMs) await new Promise((r) => setTimeout(r, opts.delayMs))
      const body = req.body as { refreshToken: string }
      if (state.revoked || body.refreshToken !== state.refresh) {
        state.revoked = true
        return json(res, 401, { detail: 'Token de refresco invalido' })
      }
      state.generation++
      state.access = `acc-${state.generation}`
      state.refresh = `ref-${state.generation}`
      return json(res, 200, { accessToken: state.access, refreshToken: state.refresh, tokenType: 'Bearer', expiresInSeconds: 900 })
    }
    if (req.path === '/api/v1/auth/logout') return json(res, 204)
    if (req.auth !== `Bearer ${state.access}`) return json(res, 401)
    if (req.path === '/api/v1/me') return json(res, 200, { id: 1, displayName: 'gonza' })
    if (req.path === '/api/v1/me/library/sync') return json(res, 429, { status: 'COOLDOWN' }, { 'Retry-After': '14400' })
    if (req.path === '/api/v1/boom') return json(res, 500, { detail: 'Error interno' })
    if (req.path === '/api/v1/bad') return json(res, 400, { detail: 'Presupuesto invalido' })
    return json(res, 404)
  }
  return { state, handler }
}

async function loggedIn(baseUrl: string, now = () => Date.now()) {
  const store = new TokenStore(memoryBox(), tempFile())
  const s = new Session(baseUrl, store, fetch, now)
  await s.adopt({ accessToken: 'acc-1', refreshToken: 'ref-1', expiresInSeconds: 900 })
  return { s, store }
}

describe('Session', () => {
  it('manda el token de acceso y devuelve los datos', async () => {
    const b = rotatingBackend()
    backend = await fakeBackend(b.handler)
    const { s } = await loggedIn(backend.url)

    expect(await s.get('/api/v1/me')).toEqual({ ok: true, data: { id: 1, displayName: 'gonza' } })
    expect(backend.requests[0]!.auth).toBe('Bearer acc-1')
  })

  it('si vence el acceso, renueva UNA sola vez aunque haya varios pedidos a la vez (si no, el backend revoca todo)', async () => {
    const b = rotatingBackend({ delayMs: 30 })
    backend = await fakeBackend(b.handler)
    const { s, store } = await loggedIn(backend.url)
    b.state.access = 'acc-vencido' // el backend ya no acepta acc-1

    const results = await Promise.all([s.get('/api/v1/me'), s.get('/api/v1/me'), s.get('/api/v1/me')])

    expect(results.every((r) => r.ok)).toBe(true)
    expect(b.state.refreshCalls).toBe(1)
    expect(b.state.revoked).toBe(false)
    expect(await store.load()).toBe('ref-2')
  })

  it('un 401 que llega después de que otro pedido ya renovó reintenta con el token nuevo, sin renovar otra vez', async () => {
    const b = rotatingBackend()
    backend = await fakeBackend(b.handler)
    const { s } = await loggedIn(backend.url)
    b.state.access = 'acc-vencido'

    await s.get('/api/v1/me') // renueva: acc-2
    const again = await s.get('/api/v1/me')

    expect(again.ok).toBe(true)
    expect(b.state.refreshCalls).toBe(1)
  })

  it('renueva antes de que venza, sin gastar un 401', async () => {
    const b = rotatingBackend()
    backend = await fakeBackend(b.handler)
    let now = 1_000_000
    const { s } = await loggedIn(backend.url, () => now)
    now += 880_000 // faltan 20 s para que venza

    b.state.access = 'acc-1'
    await s.get('/api/v1/me')

    expect(backend.requests.map((r) => r.path)).toEqual(['/api/v1/auth/refresh', '/api/v1/me'])
  })

  it('si el refresh es rechazado, la sesión termina y se borra el token guardado', async () => {
    const b = rotatingBackend()
    backend = await fakeBackend(b.handler)
    const { s, store } = await loggedIn(backend.url)
    b.state.access = 'acc-vencido'
    b.state.revoked = true

    expect(await s.get('/api/v1/me')).toEqual({ ok: false, error: { kind: 'unauthenticated' } })
    expect(s.loggedIn).toBe(false)
    expect(await store.load()).toBeNull()
  })

  it('restore recupera la sesión guardada', async () => {
    const b = rotatingBackend()
    backend = await fakeBackend(b.handler)
    const store = new TokenStore(memoryBox(), tempFile())
    await store.save('ref-1')

    const s = new Session(backend.url, store)

    expect(await s.restore()).toBe('ok')
    expect((await s.get('/api/v1/me')).ok).toBe(true)
  })

  it('restore sin nada guardado no llama al backend', async () => {
    backend = await fakeBackend((_r, res) => json(res, 500))
    const s = new Session(backend.url, new TokenStore(memoryBox(), tempFile()))

    expect(await s.restore()).toBe('none')
    expect(backend.requests).toHaveLength(0)
  })

  it('sin backend devuelve offline y conserva la sesión para reintentar', async () => {
    const store = new TokenStore(memoryBox(), tempFile())
    await store.save('ref-1')
    const s = new Session('http://127.0.0.1:9', store)

    expect(await s.restore()).toBe('offline')
    expect(await store.load()).toBe('ref-1')
  })

  it('429 trae cuánto esperar', async () => {
    const b = rotatingBackend()
    backend = await fakeBackend(b.handler)
    const { s } = await loggedIn(backend.url)

    expect(await s.post('/api/v1/me/library/sync')).toEqual({ ok: false, error: { kind: 'rate_limited', retryAfterSeconds: 14400 } })
  })

  it('los errores del backend traen el detalle del ProblemDetail', async () => {
    const b = rotatingBackend()
    backend = await fakeBackend(b.handler)
    const { s } = await loggedIn(backend.url)

    expect(await s.get('/api/v1/bad')).toEqual({ ok: false, error: { kind: 'http', status: 400, message: 'Presupuesto invalido' } })
  })

  it('sin sesión no llama al backend', async () => {
    backend = await fakeBackend((_r, res) => json(res, 200, {}))
    const s = new Session(backend.url, new TokenStore(memoryBox(), tempFile()))

    expect(await s.get('/api/v1/me')).toEqual({ ok: false, error: { kind: 'unauthenticated' } })
    expect(backend.requests).toHaveLength(0)
  })

  it('logout revoca en el backend y borra lo local', async () => {
    const b = rotatingBackend()
    backend = await fakeBackend(b.handler)
    const { s, store } = await loggedIn(backend.url)

    await s.logout()

    expect(backend.requests.at(-1)).toMatchObject({ path: '/api/v1/auth/logout', body: { refreshToken: 'ref-1' } })
    expect(await store.load()).toBeNull()
    expect(s.loggedIn).toBe(false)
  })
})
