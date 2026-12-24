import { afterEach, describe, expect, it } from 'vitest'
import { AppService, normalizeRoomCode, recommendationBody } from './app'
import { Session } from './api/session'
import { TokenStore } from './auth/tokenStore'
import { fakeBackend, json } from './test/fakeBackend'
import { memoryBox, tempFile } from './test/memoryBox'

let backend: Awaited<ReturnType<typeof fakeBackend>>
afterEach(async () => backend?.close())

async function service(copied: string[] = []) {
  backend = await fakeBackend((req, res) => {
    if (req.path === '/api/v1/auth/refresh') return json(res, 200, { accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900 })
    json(res, 200, { ok: true })
  })
  const session = new Session(backend.url, new TokenStore(memoryBox(), tempFile()))
  await session.adopt({ accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900 })
  return new AppService(session, { apiUrl: backend.url, openExternal: async () => {} }, () => true, () => {}, (t) => copied.push(t))
}

describe('códigos de sala', () => {
  it('acepta minúsculas, espacios y guiones', () => {
    expect(normalizeRoomCode(' k7m-2qx ')).toBe('K7M2QX')
  })

  it('rechaza lo que no puede ser un código', () => {
    expect(normalizeRoomCode('K7M2Q')).toBeNull()
    expect(normalizeRoomCode('K7M2QO')).toBeNull() // la O no existe en el alfabeto
    expect(normalizeRoomCode('../../x')).toBeNull()
    expect(normalizeRoomCode(42)).toBeNull()
  })
})

describe('salas en AppService', () => {
  it('unirse manda el código normalizado', async () => {
    const s = await service()
    await s.joinRoom('k7m 2qx')
    expect(backend.requests.at(-1)).toMatchObject({ method: 'POST', path: '/api/v1/rooms/join', body: { code: 'K7M2QX' } })
  })

  it('entrar desde una invitación manda también quien compartió el link', async () => {
    const s = await service()
    await s.joinRoom('k7m2qx', 7)
    expect(backend.requests.at(-1)).toMatchObject({ path: '/api/v1/rooms/join', body: { code: 'K7M2QX', invitedBy: 7 } })
  })

  it('un "quien invita" que no es un id válido se ignora y se entra igual', async () => {
    const s = await service()
    for (const bad of [0, -3, 1.5, Number.NaN, '7' as unknown as number, null, undefined]) {
      await s.joinRoom('k7m2qx', bad)
      expect(backend.requests.at(-1)?.body, String(bad)).toEqual({ code: 'K7M2QX' })
    }
  })

  it('invitar desde la app usa las rutas de la sala y de mis invitaciones', async () => {
    const s = await service()
    await s.invitables(7)
    expect(backend.requests.at(-1)).toMatchObject({ method: 'GET', path: '/api/v1/rooms/7/invitables' })
    await s.inviteToRoom(7, 3)
    expect(backend.requests.at(-1)).toMatchObject({ method: 'POST', path: '/api/v1/rooms/7/invites', body: { userId: 3 } })
    await s.myInvites()
    expect(backend.requests.at(-1)).toMatchObject({ method: 'GET', path: '/api/v1/me/invites' })
    await s.acceptInvite(41)
    expect(backend.requests.at(-1)).toMatchObject({ method: 'POST', path: '/api/v1/me/invites/41/accept' })
    await s.declineInvite(41)
    expect(backend.requests.at(-1)).toMatchObject({ method: 'POST', path: '/api/v1/me/invites/41/decline' })
  })

  it('las invitaciones solo aceptan ids enteros positivos', async () => {
    const s = await service()
    for (const bad of [0, -1, 1.5, Number.NaN, '41/../../admin' as unknown as number]) {
      expect((await s.invitables(bad)).ok).toBe(false)
      expect((await s.inviteToRoom(7, bad)).ok).toBe(false)
      expect((await s.inviteToRoom(bad, 3)).ok).toBe(false)
      expect((await s.acceptInvite(bad)).ok).toBe(false)
      expect((await s.declineInvite(bad)).ok).toBe(false)
    }
    expect(backend.requests).toHaveLength(0)
  })

  it('un código inválido no llega al backend', async () => {
    const s = await service()
    expect((await s.joinRoom('hola')).ok).toBe(false)
    expect(backend.requests).toHaveLength(0)
  })

  it('los ids tienen que ser enteros positivos: nada de armar rutas con lo que mande la ventana', async () => {
    const s = await service()
    for (const bad of [0, -1, 1.5, Number.NaN, '7/../../me' as unknown as number]) {
      expect((await s.room(bad)).ok).toBe(false)
      expect((await s.chooseGame(7, bad, 3)).ok).toBe(false)
    }
    expect(backend.requests).toHaveLength(0)
  })

  it('recomendar en la sala manda los filtros y el límite como cuerpo', async () => {
    const s = await service()
    await s.roomRecommendations(7, { mode: 'COOP', freeOnly: false, maxPriceArs: 25000 }, 30)
    expect(backend.requests.at(-1)).toMatchObject({
      path: '/api/v1/rooms/7/recommendations',
      body: { mode: 'COOP', maxPriceArs: 25000, limit: 30 }
    })
  })

  it('elegir un juego', async () => {
    const s = await service()
    await s.chooseGame(7, 12, 99)
    expect(backend.requests.at(-1)).toMatchObject({ path: '/api/v1/rooms/7/recommendations/12/accept', body: { gameId: 99 } })
  })

  it('copiar solo acepta un código de sala', async () => {
    const copied: string[] = []
    const s = await service(copied)
    expect(await s.copyRoomCode('k7m2qx')).toBe(true)
    expect(await s.copyRoomCode('https://phishing.example')).toBe(false)
    expect(copied).toEqual(['K7M2QX'])
  })
})

describe('Ver en Steam', () => {
  it('abre el juego primero y después lo anota', async () => {
    const opened: string[] = []
    backend = await fakeBackend((req, res) => {
      if (req.path === '/api/v1/auth/refresh') return json(res, 200, { accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900 })
      json(res, 204)
    })
    const session = new Session(backend.url, new TokenStore(memoryBox(), tempFile()))
    await session.adopt({ accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900 })
    const s = new AppService(session, { apiUrl: backend.url, openExternal: async () => {} }, () => true, () => {}, () => {},
      undefined, undefined, async (id) => void opened.push(id))

    expect((await s.openGame(9, 3, '1794680')).ok).toBe(true)

    expect(opened).toEqual(['1794680'])
    expect(backend.requests.at(-1)).toMatchObject({ path: '/api/v1/me/recommendations/9/open', body: { gameId: 3 } })
  })

  it('solo abre números de juego: nada de URLs armadas por la ventana', async () => {
    const opened: string[] = []
    const s = new AppService(new Session('http://127.0.0.1:9', new TokenStore(memoryBox(), tempFile())),
      { apiUrl: 'http://127.0.0.1:9', openExternal: async () => {} }, () => true, () => {}, () => {},
      undefined, undefined, async (id) => void opened.push(id))

    for (const bad of ['https://evil.example', '123/../x', '0', '', '12345678901']) {
      expect((await s.openGame(9, 3, bad)).ok).toBe(false)
    }
    expect(opened).toEqual([])
  })
})

describe('recommendationBody', () => {
  it('sin filtros es un cuerpo vacío', () => {
    expect(recommendationBody({ mode: 'ANY', freeOnly: false, maxPriceArs: null })).toEqual({})
  })
})

describe('link de invitación', () => {
  async function withMe(copied: string[], me: number | null) {
    backend = await fakeBackend((req, res) => {
      if (req.path === '/api/v1/auth/refresh') return json(res, 200, { accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900 })
      if (req.path === '/api/v1/me') return me === null ? json(res, 500, {}) : json(res, 200, { id: me, displayName: 'Gonza', avatarUrl: null, accounts: [] })
      json(res, 200, { ok: true })
    })
    const session = new Session(backend.url, new TokenStore(memoryBox(), tempFile()))
    await session.adopt({ accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900 })
    return new AppService(session, { apiUrl: backend.url, openExternal: async () => {} }, () => true, () => {}, (t) => copied.push(t))
  }

  it('lo arma el proceso principal con la dirección del backend y mi id', async () => {
    const copied: string[] = []
    const s = await withMe(copied, 7)

    expect(await s.copyInviteLink('k7m 2qx')).toBe(true)

    expect(copied).toEqual([`${backend.url}/unirme/K7M2QX?de=7`])
  })

  it('si no se puede saber quién soy, el link sale igual, sin quien invita', async () => {
    const copied: string[] = []
    const s = await withMe(copied, null)

    expect(await s.copyInviteLink('K7M2QX')).toBe(true)

    expect(copied).toEqual([`${backend.url}/unirme/K7M2QX`])
  })

  it('no copia nada que no tenga forma de código', async () => {
    const copied: string[] = []
    const s = await withMe(copied, 7)

    expect(await s.copyInviteLink('../../etc/passwd')).toBe(false)
    expect(await s.copyInviteLink('K7M2QO')).toBe(false)

    expect(copied).toEqual([])
  })

  it('la invitación pendiente se lee y se descarta por el servicio', async () => {
    const pending = { code: 'K7M2QX', invitedBy: 7 as number | null }
    const holder = { pending: pending as typeof pending | null, dismiss: () => { holder.pending = null } }
    backend = await fakeBackend((_req, res) => json(res, 200, {}))
    const session = new Session(backend.url, new TokenStore(memoryBox(), tempFile()))
    const s = new AppService(session, { apiUrl: backend.url, openExternal: async () => {} }, () => true, () => {}, () => {}, undefined, undefined, undefined, holder)

    expect(await s.pendingInvite()).toEqual(pending)
    await s.dismissInvite()
    expect(await s.pendingInvite()).toBeNull()
  })
})

describe('sesión y Steam en AppService', () => {
  it('volver a pedir mis datos no cierra la sesión en una PC sin llavero', async () => {
    backend = await fakeBackend((_req, res) => json(res, 200, { id: 5 }))
    const session = new Session(backend.url, new TokenStore(memoryBox('basic_text', false), tempFile()))
    await session.adopt({ accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900 })
    const s = new AppService(session, { apiUrl: backend.url, openExternal: async () => {} }, () => false)

    expect(await s.session()).toEqual({ ok: true, data: { id: 5 } })
    expect(await s.session()).toEqual({ ok: true, data: { id: 5 } })
    expect(backend.requests.map((r) => r.path)).toEqual(['/api/v1/me', '/api/v1/me'])
  })

  it('los filtros de la sala van por PUT, validados', async () => {
    const s = await service()
    await s.setRoomFilters(7, { mode: 'COOP', freeOnly: true, maxPriceArs: null, styles: ['x;DROP', 'ROGUELIKE'] })
    expect(backend.requests.at(-1)).toMatchObject({
      method: 'PUT', path: '/api/v1/rooms/7/filters', body: { mode: 'COOP', freeOnly: true, styles: ['ROGUELIKE'] }
    })
    expect((await s.setRoomFilters(-1, { mode: 'ANY', freeOnly: false, maxPriceArs: null })).ok).toBe(false)
  })

  it('la privacidad de Steam abre siempre la misma dirección', async () => {
    const opened: string[] = []
    const s = new AppService(new Session('http://127.0.0.1:9', new TokenStore(memoryBox(), tempFile())),
      { apiUrl: 'http://127.0.0.1:9', openExternal: async (u) => void opened.push(u) }, () => true)
    await s.openSteamPrivacy()
    expect(opened).toEqual(['https://steamcommunity.com/my/edit/settings'])
  })
})
