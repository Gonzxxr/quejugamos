import { afterEach, describe, expect, it } from 'vitest'
import { AppService } from './app'
import { Session } from './api/session'
import { TokenStore } from './auth/tokenStore'
import { fakeBackend, json } from './test/fakeBackend'
import { memoryBox, tempFile } from './test/memoryBox'

let backend: Awaited<ReturnType<typeof fakeBackend>>
afterEach(async () => backend?.close())

async function service() {
  backend = await fakeBackend((_req, res) => json(res, 200, []))
  const session = new Session(backend.url, new TokenStore(memoryBox(), tempFile()))
  await session.adopt({ accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900 })
  return new AppService(session, { apiUrl: backend.url, openExternal: async () => {} }, () => true)
}

describe('Juegos que te gustan (D-50)', () => {
  it('guarda la lista y la puede vaciar', async () => {
    const s = await service()
    expect((await s.saveFavorites([4, 5, 6])).ok).toBe(true)
    expect(backend.requests.at(-1)).toMatchObject({ method: 'PUT', path: '/api/v1/me/favorites', body: { gameIds: [4, 5, 6] } })
    expect((await s.saveFavorites([])).ok).toBe(true)
    expect(backend.requests.at(-1)).toMatchObject({ body: { gameIds: [] } })
  })

  it('no reenvía listas ni búsquedas inválidas', async () => {
    const s = await service()
    const before = backend.requests.length
    for (const bad of [[1, 2], [1, 2, -3], [1, 2, '3'], Array.from({ length: 11 }, (_, i) => i + 1), 'x', null] as unknown as number[][]) {
      expect((await s.saveFavorites(bad)).ok).toBe(false)
    }
    for (const bad of ['', ' a ', 'x'.repeat(61), 42, null] as unknown as string[]) {
      expect((await s.searchGames(bad)).ok).toBe(false)
    }
    expect(backend.requests.length).toBe(before)
  })

  it('escapa lo que se busca: no puede agregar otros parámetros', async () => {
    const s = await service()
    expect((await s.searchGames(' ori & q=x#/ ')).ok).toBe(true)
    expect(backend.requests.at(-1)!.path).toContain('/api/v1/games/search')
    expect(JSON.stringify(backend.requests.at(-1))).not.toContain('& q=x#')
  })
})
