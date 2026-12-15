import { describe, expect, it } from 'vitest'
import { startLoopback } from './loopback'

const STATE = 'estado-de-prueba-1234567890'

async function get(url: string) {
  const res = await fetch(url)
  return { status: res.status, body: await res.text(), csp: res.headers.get('content-security-policy') }
}

describe('startLoopback', () => {
  it('escucha solo en 127.0.0.1, en un puerto elegido por el sistema', async () => {
    const lb = await startLoopback()
    expect(lb.redirectUri).toMatch(/^http:\/\/127\.0\.0\.1:\d+\/callback$/)
    await lb.close()
  })

  it('entrega el código cuando vuelve el navegador con el state correcto', async () => {
    const lb = await startLoopback()
    const waiting = lb.waitForCallback(STATE, 5_000)

    const page = await get(`${lb.redirectUri}?code=abc&state=${STATE}`)

    expect(await waiting).toEqual({ kind: 'code', code: 'abc' })
    expect(page.status).toBe(200)
    expect(page.body).toContain('<em>entraste</em>')
    expect(page.body).toContain('data:font/woff2;base64,')
    // Sin scripts; solo las tipografías y la textura incrustadas.
    expect(page.csp).toBe("default-src 'none'; style-src 'unsafe-inline'; font-src data:; img-src data:")
  })

  it('ignora un pedido con otro state y sigue esperando el verdadero', async () => {
    const lb = await startLoopback()
    const waiting = lb.waitForCallback(STATE, 5_000)

    const forged = await get(`${lb.redirectUri}?code=robado&state=otro-estado-1234567890`)
    expect(forged.status).toBe(400)

    await get(`${lb.redirectUri}?code=bueno&state=${STATE}`)
    expect(await waiting).toEqual({ kind: 'code', code: 'bueno' })
  })

  it('responde 404 a cualquier otra ruta', async () => {
    const lb = await startLoopback()
    const waiting = lb.waitForCallback(STATE, 5_000)
    const base = lb.redirectUri.replace('/callback', '')

    expect((await get(`${base}/otra?code=x&state=${STATE}`)).status).toBe(404)

    await get(`${lb.redirectUri}?code=ok&state=${STATE}`)
    await waiting
  })

  it('informa el error si Steam rechazó el login', async () => {
    const lb = await startLoopback()
    const waiting = lb.waitForCallback(STATE, 5_000)

    const page = await get(`${lb.redirectUri}?error=login_failed&state=${STATE}`)

    expect(await waiting).toEqual({ kind: 'error', error: 'login_failed' })
    expect(page.body).toContain('<em>entrar</em>')
  })

  it('se corta por tiempo', async () => {
    const lb = await startLoopback()
    expect(await lb.waitForCallback(STATE, 30)).toEqual({ kind: 'timeout' })
  })

  it('se puede cancelar y después deja de escuchar', async () => {
    const lb = await startLoopback()
    const abort = new AbortController()
    const waiting = lb.waitForCallback(STATE, 5_000, abort.signal)

    abort.abort()

    expect(await waiting).toEqual({ kind: 'cancelled' })
    await new Promise((r) => setTimeout(r, 20))
    await expect(fetch(`${lb.redirectUri}?code=tarde&state=${STATE}`)).rejects.toThrow()
  })
})
