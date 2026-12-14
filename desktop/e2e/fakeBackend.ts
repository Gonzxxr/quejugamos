import { readFileSync } from 'node:fs'
import { createServer } from 'node:http'
import type { AddressInfo } from 'node:net'
import { join } from 'node:path'

/**
 * Backend falso para la prueba de punta a punta: mismas rutas y formas que el real, datos de `fixtures/`.
 * El login no pasa por Steam: /auth/steam/login redirige directo al loopback de la app con un código.
 */
export async function startFakeBackend(fixturesDir = join(import.meta.dirname, 'fixtures')) {
  const load = (name: string) => JSON.parse(readFileSync(join(fixturesDir, `${name}.json`), 'utf8'))
  let syncs = 0
  const calls: string[] = []

  const server = createServer(async (req, res) => {
    const url = new URL(req.url ?? '/', 'http://x')
    calls.push(`${req.method} ${url.pathname}`)
    const send = (status: number, body?: unknown, headers: Record<string, string> = {}) => {
      res.writeHead(status, { 'Content-Type': 'application/json', ...headers })
      res.end(body === undefined ? '' : JSON.stringify(body))
    }
    const tokens = { accessToken: 'e2e-access', refreshToken: 'e2e-refresh', tokenType: 'Bearer', expiresInSeconds: 900 }

    switch (url.pathname) {
      case '/api/v1/auth/steam/login': {
        const target = new URL(url.searchParams.get('redirect_uri')!)
        target.searchParams.set('code', 'e2e-code')
        target.searchParams.set('state', url.searchParams.get('state')!)
        res.writeHead(302, { Location: target.toString() }).end()
        return
      }
      case '/api/v1/auth/token':
      case '/api/v1/auth/refresh':
        return send(200, tokens)
      case '/api/v1/auth/logout':
        return send(204)
    }

    if (req.headers.authorization !== 'Bearer e2e-access') return send(401)
    switch (url.pathname) {
      case '/api/v1/me':
        return send(200, load('me'))
      case '/api/v1/me/library':
        return send(200, load('library'))
      case '/api/v1/me/library/sync':
        return ++syncs === 1
          ? send(202, { status: 'QUEUED', nextSyncAt: null })
          : send(429, { status: 'COOLDOWN' }, { 'Retry-After': '14400' })
      case '/api/v1/me/recommendations': {
        const name = url.searchParams.get('freeOnly') === 'true' ? 'recs-free' : url.searchParams.get('mode') === 'COOP' ? 'recs-coop' : 'recs'
        const data = load(name)
        const max = url.searchParams.get('maxPriceArs')
        if (max) data.items = data.items.filter((i: { price: { free: boolean; ars: number | null } }) => i.price.free || (i.price.ars ?? Infinity) <= Number(max))
        data.items = data.items.slice(0, Number(url.searchParams.get('limit') ?? 3))
        return send(200, data)
      }
    }
    send(404)
  })

  await new Promise<void>((r) => server.listen(0, '127.0.0.1', () => r()))
  const { port } = server.address() as AddressInfo
  return {
    url: `http://127.0.0.1:${port}`,
    calls,
    close: () =>
      new Promise<void>((r) => {
        server.closeAllConnections()
        server.close(() => r())
      })
  }
}

export type FakeBackend = Awaited<ReturnType<typeof startFakeBackend>>

// Para mirar la app a mano: `node --experimental-strip-types e2e/fakeBackend.ts [carpeta-de-fixtures]`
if (process.argv[1] && import.meta.filename === process.argv[1]) {
  const b = await startFakeBackend(process.argv[2])
  console.log(b.url)
}
