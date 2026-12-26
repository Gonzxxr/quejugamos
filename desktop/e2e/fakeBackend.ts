import { existsSync, readFileSync } from 'node:fs'
import { createServer } from 'node:http'
import type { AddressInfo } from 'node:net'
import { join } from 'node:path'

/** Un juego que no está entre las sugerencias: solo aparece al buscarlo. */
const ONLY_BY_SEARCH = { id: 600, name: 'Celeste', coverUrl: null }

/**
 * Backend falso para la prueba de punta a punta: mismas rutas y formas que el real, datos de `fixtures/`.
 * El login no pasa por Steam: /auth/steam/login redirige directo al loopback de la app con un código.
 */
export async function startFakeBackend(
  fixturesDir = join(import.meta.dirname, 'fixtures'),
  /** Cuántas consultas de la sala pasan hasta que el amigo entra solo (simula a otra persona). */
  friendJoinsAfterPolls = 2
) {
  const load = (name: string) => JSON.parse(readFileSync(join(fixturesDir, `${name}.json`), 'utf8'))
  let syncs = 0
  const calls: string[] = []

  // --- Salas: una sola, en memoria ---
  const me = load('me')
  const ME = { userId: me.id, displayName: me.displayName, avatarUrl: me.avatarUrl }
  const FRIEND = { userId: 2, displayName: 'Juan', avatarUrl: null }
  type Chosen = { gameId: number; name: string; chosenBy: string; chosenAt: string }
  let room: null | { id: number; code: string; ownerId: number; expiresAt: string; members: (typeof ME)[]; polls: number } = null
  let latest: null | { result: { id: number; items: { gameId: number; name: string }[] }; requestedBy: string; createdAt: string; chosen: Chosen | null } = null
  let nextRecId = 100
  // --- Filtros de la sala (D-47) y perfil de Steam (D-48) ---
  let filters: null | { version: number; changedById: number; changedBy: string; values: Record<string, unknown> } = null
  const changeFilters = (who: { userId: number; displayName: string }, values: Record<string, unknown>) => {
    filters = {
      version: (filters?.version ?? 0) + 1, changedById: who.userId, changedBy: who.displayName,
      values: { mode: 'ANY', freeOnly: false, maxPriceArs: null, runsOnly: false, styles: [], ownership: 'NEW', ...values }
    }
  }
  let steamPrivate = false
  let seenPrivate = false
  /** Cuántas bibliotecas van antes que la mía; null = ya está. */
  let queueAhead: number | null = null
  const openedGames: number[] = []
  /** Los cuerpos con los que la app pidió entrar a una sala (D-27: el código y quien compartió el link). */
  const joinBodies: Record<string, unknown>[] = []
  // --- Invitaciones dentro de la app (D-27, paso 2) ---
  const invitesSent: { roomId: number; userId: number }[] = []
  const declinedInvites: number[] = []
  let incoming: Record<string, unknown>[] = []
  // --- "¿Les gustó?" (D-26): sin pregunta hasta que el test la pida ---
  let pendingFeedback: null | Record<string, unknown> = null
  const feedbackAnswers: { gameId: number; answer: string }[] = []
  const snoozedGames: number[] = []
  // --- Juegos que te gustan (D-50) ---
  type Card = { id: number; name: string; coverUrl: string | null }
  let noHours = false
  let favorites: Card[] = []
  const gameCards = (): Card[] => (existsSync(join(fixturesDir, 'suggestions.json')) ? load('suggestions') : [])
  const favoritesView = () => ({ needed: noHours, active: noHours, games: favorites })
  // --- Mi PC ---
  let pc: null | Record<string, unknown> = null
  const GPUS = [
    { tier: 8, vendor: 'NVIDIA', name: 'GeForce GTX 980/1060/1650 Super/1660' },
    { tier: 9, vendor: 'AMD', name: 'Radeon RX Vega 64 / RX 5600 XT/5700 / RX 6600' }
  ]
  /** Con PC cargada: el primero corre, el segundo no llega; los demás corren. */
  const withFits = (items: { gameId: number; reasons: string[] }[]) =>
    items.map((it, i) => ({
      ...it,
      hardware: pc ? [{ userId: ME.userId, fit: i === 1 ? 'NO' : 'RUNS' }] : [],
      reasons: pc && i === 1 ? [...it.reasons, 'Tu PC no llega: pide RTX 3070 y tenés RX 6600'] : it.reasons
    }))
  const roomView = () => room && {
    id: room.id, code: room.code, ownerId: room.ownerId, expiresAt: room.expiresAt, members: room.members, filters,
    latest: latest && { id: latest.result.id, requestedBy: latest.requestedBy, createdAt: latest.createdAt, chosen: latest.chosen }
  }
  /** Lo que devolveria el backend para la sala: los juegos con el puntaje de cada integrante. */
  const groupItems = (limit: number) =>
    // Con datos de demo, el grupo puede tener sus propias razones ("lo que más juegan").
    load(existsSync(join(fixturesDir, 'recs-group.json')) ? 'recs-group' : 'recs').items.slice(0, limit).map((it: { gameId: number; score: number }, i: number) => ({
      ...it,
      hardware: [],
      players: room!.members.map((m) => ({ userId: m.userId, displayName: m.displayName, score: m.userId === FRIEND.userId ? Math.max(0.12, 0.85 - i * 0.07) : it.score }))
    }))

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
    const body = await new Promise<Record<string, unknown>>((resolve) => {
      let text = ''
      req.on('data', (c) => (text += c))
      req.on('end', () => resolve(text ? JSON.parse(text) : {}))
    })
    if (url.pathname === '/api/v1/me' && req.method === 'DELETE') return send(204)
    const roomPath = url.pathname.match(/^\/api\/v1\/rooms\/(\d+)(\/.*)?$/)
    if (url.pathname === '/api/v1/me/hardware') {
      if (req.method === 'GET') return pc ? send(200, pc) : send(204)
      if (req.method === 'DELETE') {
        pc = null
        return send(204)
      }
      const chosen = body['chosenGpu'] as string | undefined
      pc = {
        detectedGpus: body['gpus'] ?? [],
        gpuName: chosen ?? (((body['gpus'] as string[]) ?? []).length ? 'RX 6600' : null),
        gpuTier: chosen ? 8 : 9,
        gpuManual: !!chosen,
        cpu: body['cpu'] ?? null,
        cpuTier: 8,
        ramMb: body['ramMb'] ?? null,
        updatedAt: new Date().toISOString()
      }
      return send(200, pc)
    }
    if (url.pathname === '/api/v1/me/favorites') {
      if (req.method === 'PUT') {
        const all = [...gameCards(), ONLY_BY_SEARCH]
        favorites = (body['gameIds'] as number[]).map((id) => all.find((g) => g.id === id)!)
      }
      return send(200, favoritesView())
    }
    if (url.pathname === '/api/v1/games/suggestions') return send(200, gameCards())
    if (url.pathname === '/api/v1/games/search') {
      const q = url.searchParams.get('q')!.toLowerCase()
      return send(200, [...gameCards(), ONLY_BY_SEARCH].filter((g) => g.name.toLowerCase().includes(q)))
    }
    if (url.pathname === '/api/v1/hardware/gpus') return send(200, GPUS)
    if (url.pathname === '/api/v1/styles') return send(200, [{ id: 'ROGUELIKE', label: 'Roguelike' }, { id: 'FARMING', label: 'Granja' }])
    const opened = url.pathname.match(/^\/api\/v1\/me\/recommendations\/(\d+)\/open$/)
    if (opened) {
      openedGames.push(Number(body['gameId']))
      return send(204)
    }
    if (url.pathname === '/api/v1/me/feedback/pending') return pendingFeedback ? send(200, pendingFeedback) : send(204)
    if (url.pathname === '/api/v1/me/feedback' && req.method === 'POST') {
      feedbackAnswers.push({ gameId: Number(body['gameId']), answer: String(body['answer']) })
      pendingFeedback = null
      return send(204)
    }
    if (url.pathname === '/api/v1/me/feedback/snooze' && req.method === 'POST') {
      snoozedGames.push(Number(body['gameId']))
      pendingFeedback = null
      return send(204)
    }
    if (url.pathname === '/api/v1/admin/metrics') {
      return send(200, {
        windowDays: 14, thresholdMinutes: 120,
        overall: { reached: 6, notReached: 4, pending: 3, rate: 0.6 },
        opened: { reached: 4, notReached: 4, pending: 2, rate: 0.5 },
        chosen: { reached: 2, notReached: 0, pending: 1, rate: 1 },
        groups: { succeeded: 1, failed: 0, pending: 1, rate: 1 },
        weeks: [
          { weekStart: '2026-11-30', reached: 1, notReached: 2 },
          { weekStart: '2026-12-07', reached: 2, notReached: 1 },
          { weekStart: '2026-12-14', reached: 3, notReached: 1 }
        ],
        recent: [
          { userName: 'Juan', gameName: 'Brotato', kind: 'CHOSEN', acceptedAt: '2026-12-14T20:00:00Z', minutesNow: 185, status: 'REACHED' },
          { userName: ME.displayName, gameName: 'Deep Rock Galactic', kind: 'OPENED', acceptedAt: '2026-12-13T18:00:00Z', minutesNow: 40, status: 'PENDING' }
        ],
        feedback: { loved: 2, ok: 1, notForMe: 1, reasons: [{ answer: 'NO_ONE', count: 2 }], declined: 0 },
        invites: { joinsByInvite: 3, broughtIn: 1, sent: 2, accepted: 1, declined: 0, topInviters: [{ displayName: 'Juan', broughtIn: 1, joins: 2 }] }
      })
    }
    if (url.pathname === '/api/v1/me/invites') return send(200, incoming)
    const answer = url.pathname.match(/^\/api\/v1\/me\/invites\/(\d+)\/(accept|decline)$/)
    if (answer && req.method === 'POST') {
      const invite = incoming.find((i) => i['id'] === Number(answer[1]))
      if (!invite) return send(404, { detail: 'Invitación no encontrada' })
      incoming = incoming.filter((i) => i !== invite)
      if (answer[2] === 'decline') {
        declinedInvites.push(Number(answer[1]))
        return send(204)
      }
      room = { id: 9, code: 'ABC234', ownerId: FRIEND.userId, expiresAt: new Date(Date.now() + 24 * 3600_000).toISOString(), members: [FRIEND, ME], polls: 0 }
      latest = null
      return send(200, roomView())
    }
    if (url.pathname === '/api/v1/me/rooms') return send(200, room ? [roomView()] : [])
    if (url.pathname === '/api/v1/rooms' && req.method === 'POST') {
      room = { id: 7, code: 'K7M2QX', ownerId: ME.userId, expiresAt: new Date(Date.now() + 24 * 3600_000).toISOString(), members: [ME], polls: 0 }
      latest = null
      return send(201, roomView())
    }
    if (url.pathname === '/api/v1/rooms/join') {
      joinBodies.push(body)
      if (String(body['code']) !== 'K7M2QX') return send(404, { detail: 'Sala con código no encontrado' })
      room = { id: 7, code: 'K7M2QX', ownerId: FRIEND.userId, expiresAt: new Date(Date.now() + 24 * 3600_000).toISOString(), members: [FRIEND, ME], polls: 0 }
      return send(200, roomView())
    }
    if (roomPath) {
      if (!room || Number(roomPath[1]) !== room.id) return send(404, { detail: 'Sala no encontrada' })
      const rest = roomPath[2] ?? ''
      if (rest === '') {
        if (++room.polls >= friendJoinsAfterPolls && !room.members.some((m) => m.userId === FRIEND.userId)) room.members.push(FRIEND)
        return send(200, roomView())
      }
      if (rest === '/invitables') {
        const inRoom = room.members.some((m) => m.userId === FRIEND.userId)
        const invited = invitesSent.some((i) => i.roomId === room!.id && i.userId === FRIEND.userId)
        return send(200, {
          people: inRoom ? [] : [{ ...FRIEND, playedTogether: true, steamFriend: true, invited }],
          steamFriendsPrivate: false
        })
      }
      if (rest === '/invites' && req.method === 'POST') {
        invitesSent.push({ roomId: room.id, userId: Number(body['userId']) })
        return send(204)
      }
      if (rest === '/filters' && req.method === 'PUT') {
        changeFilters(ME, body)
        return send(200, roomView())
      }
      if (rest === '/leave') {
        room = null
        return send(204)
      }
      if (rest === '/recommendations' && req.method === 'POST') {
        const result = { id: nextRecId++, mode: 'GROUP', message: null, items: groupItems(Number(body['limit'] ?? 3)) }
        latest = { result, requestedBy: ME.displayName, createdAt: new Date().toISOString(), chosen: null }
        return send(200, result)
      }
      if (rest === '/recommendations/latest') return latest ? send(200, latest.result) : send(404)
      const accept = rest.match(/^\/recommendations\/(\d+)\/accept$/)
      if (accept && latest && Number(accept[1]) === latest.result.id) {
        const game = latest.result.items.find((i) => i.gameId === body['gameId'])
        if (!game) return send(400, { detail: 'Ese juego no está en la recomendación' })
        latest.chosen = { gameId: game.gameId, name: game.name, chosenBy: ME.displayName, chosenAt: new Date().toISOString() }
        return send(200, roomView())
      }
      return send(404)
    }
    switch (url.pathname) {
      case '/api/v1/me': {
        const data = { admin: true, ...load('me') }
        if (seenPrivate) data.accounts = [{ ...data.accounts[0], profileVisibility: 'PRIVATE', syncStatus: 'PRIVATE_PROFILE', lastSyncedAt: null }]
        if (queueAhead !== null) data.accounts = [{ ...data.accounts[0], profileVisibility: 'UNKNOWN', syncStatus: 'PENDING', lastSyncedAt: null }]
        return send(200, data)
      }
      case '/api/v1/me/library':
        return send(200, noHours ? [] : load('library'))
      case '/api/v1/me/library/sync':
        if (req.method === 'GET') return send(200, queueAhead === null ? { state: 'IDLE', ahead: 0 } : { state: 'QUEUED', ahead: queueAhead })
        if (seenPrivate) {
          seenPrivate = steamPrivate
          return send(202, { status: 'QUEUED', nextSyncAt: null })
        }
        return ++syncs === 1
          ? send(202, { status: 'QUEUED', nextSyncAt: null })
          : send(429, { status: 'COOLDOWN' }, { 'Retry-After': '14400' })
      case '/api/v1/me/recommendations': {
        const name = url.searchParams.get('freeOnly') === 'true' ? 'recs-free' : url.searchParams.get('mode') === 'COOP' ? 'recs-coop' : 'recs'
        const data = load(name)
        const max = url.searchParams.get('maxPriceArs')
        if (max) data.items = data.items.filter((i: { price: { free: boolean; ars: number | null } }) => i.price.free || (i.price.ars ?? Infinity) <= Number(max))
        data.items = withFits(data.items.slice(0, Number(url.searchParams.get('limit') ?? 3))).map((it: { gameId: number }) => ({ steamAppId: String(1000 + it.gameId), ...it }))
        if (favorites.length) data.items = data.items.map((i: object) => ({ ...i, reasons: [`Porque te gusta ${favorites[0]!.name}`] }))
        if (url.searchParams.get('runsOnly') === 'true') data.items = data.items.filter((i: { hardware: { fit: string }[] }) => !i.hardware.some((h) => h.fit === 'NO'))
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
    openedGames,
    joinBodies,
    invitesSent,
    declinedInvites,
    /** Para las pruebas: que Juan me invite a su sala desde su app. */
    friendInvitesMe() {
      incoming = [{ id: 41, roomId: 9, code: 'ABC234', from: FRIEND, members: 2, createdAt: new Date().toISOString() }]
    },
    /** Para las pruebas: una cuenta sin ningún juego jugado (D-50). */
    withoutGames() {
      noHours = true
    },
    favorites: () => favorites.map((g) => g.name),
    feedbackAnswers,
    snoozedGames,
    /** Para las pruebas: que la próxima vez que se abra la app haya una pregunta de "¿Les gustó?". */
    askFeedback(question: 'LIKED' | 'WHY_NOT', gameId = 10, gameName = 'Brotato') {
      pendingFeedback = { gameId, gameName, coverUrl: null, question, minutesPlayed: question === 'LIKED' ? 185 : 0 }
    },
    /** Para las pruebas: el amigo toca un filtro de la sala desde su app. */
    friendFilters: (values: Record<string, unknown>) => changeFilters(FRIEND, values),
    roomFilters: () => filters?.values,
    /** Para las pruebas: el perfil de Steam, privado o público (la app se entera al volver a sincronizar). */
    steamProfile(isPrivate: boolean) {
      steamPrivate = isPrivate
      if (isPrivate) seenPrivate = true
    },
    /** Para las pruebas: la primera biblioteca todavía no llegó (número en la fila), o ya está (null). */
    waitingLibrary(ahead: number | null) {
      queueAhead = ahead
    },
    /** Para las pruebas: simular que el amigo elige un juego desde su app. */
    friendChooses(gameId: number) {
      const game = latest?.result.items.find((i) => i.gameId === gameId)
      if (latest && game) latest.chosen = { gameId, name: game.name, chosenBy: FRIEND.displayName, chosenAt: new Date().toISOString() }
    },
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
