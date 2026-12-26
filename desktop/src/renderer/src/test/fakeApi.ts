import { vi, type Mock } from 'vitest'
import type { LibraryItem, Me, QueJugamosApi, RecommendationItem, MetricsReport, PcHardware, RecommendationResult, Result, Room, RoomMember } from '@shared/api'

export const ME: Me = {
  id: 1,
  displayName: 'Jugador de Prueba',
  avatarUrl: null,
  accounts: [{ provider: 'STEAM', externalId: '1', profileVisibility: 'PUBLIC', syncStatus: 'OK', lastSyncedAt: null }]
}

export const ok = <T,>(data: T): Result<T> => ({ ok: true, data })

export function game(id: number, name: string, minutes: number, twoWeeks = 0): LibraryItem {
  return { gameId: id, name, coverUrl: null, playtimeMinutes: minutes, playtime2WeeksMinutes: twoWeeks, lastPlayedAt: null }
}

export function rec(id: number, name: string, over: Partial<RecommendationItem> = {}): RecommendationItem {
  return {
    gameId: id,
    steamAppId: String(1000 + id),
    name,
    coverUrl: null,
    genres: ['Action'],
    tags: ['Roguelike', 'Co-op'],
    price: { free: false, usdCents: 799, discountPercent: 0, ars: 16000 },
    ownedBy: [],
    score: 0.8,
    reasons: ['Parecido a Vampire Survivors (47 horas)', 'US$ 7,99 · ≈ $ 16.000 con impuestos', 'Cooperativo online'],
    players: [{ userId: 1, displayName: 'Jugador de Prueba', score: 0.8 }],
    hardware: [],
    ...over
  }
}

export const PC: PcHardware = {
  detectedGpus: ['ANGLE (AMD, AMD Radeon RX 6600 (radeonsi navi23 ACO), OpenGL ES 3.2)'],
  gpuName: 'RX 6600',
  gpuTier: 9,
  gpuManual: false,
  cpu: 'AMD Ryzen 5 5500',
  cpuTier: 8,
  ramMb: 16384,
  updatedAt: new Date().toISOString()
}

export const METRICS: MetricsReport = {
  windowDays: 14,
  thresholdMinutes: 120,
  overall: { reached: 6, notReached: 4, pending: 3, rate: 0.6 },
  opened: { reached: 4, notReached: 4, pending: 2, rate: 0.5 },
  chosen: { reached: 2, notReached: 0, pending: 1, rate: 1 },
  groups: { succeeded: 1, failed: 0, pending: 1, rate: 1 },
  weeks: [
    { weekStart: '2026-12-07', reached: 2, notReached: 3 },
    { weekStart: '2026-12-14', reached: 4, notReached: 1 }
  ],
  recent: [
    { userName: 'Juan', gameName: 'Brotato', kind: 'CHOSEN', acceptedAt: '2026-12-20T20:00:00Z', minutesNow: 185, status: 'REACHED' },
    { userName: 'Jugador de Prueba', gameName: 'Hades', kind: 'OPENED', acceptedAt: '2026-12-19T18:00:00Z', minutesNow: 40, status: 'PENDING' }
  ],
  feedback: {
    loved: 3,
    ok: 2,
    notForMe: 1,
    reasons: [
      { answer: 'NO_ONE', count: 2 },
      { answer: 'TOO_EXPENSIVE', count: 1 }
    ],
    declined: 1
  },
  invites: { joinsByInvite: 4, broughtIn: 2, sent: 5, accepted: 3, declined: 1, topInviters: [{ displayName: 'Gonza', broughtIn: 2, joins: 3 }] }
}

export const GONZA: RoomMember = { userId: 1, displayName: 'Jugador de Prueba', avatarUrl: null }
export const JUAN: RoomMember = { userId: 2, displayName: 'Juan', avatarUrl: null }

export function room(over: Partial<Room> = {}): Room {
  return { id: 7, code: 'K7M2QX', ownerId: 1, expiresAt: new Date(Date.now() + 23 * 3600_000).toISOString(), members: [GONZA], latest: null, ...over }
}

export function result(items: RecommendationItem[], message: string | null = null): RecommendationResult {
  return { id: 1, mode: 'SOLO', items, message }
}

/** `window.api` falso: cada función es un mock que el test puede reconfigurar. */
export type FakeApi = Record<keyof QueJugamosApi, Mock>

/** Para simular avisos de actualización desde el proceso principal en los tests. */
export const updateListeners: ((s: unknown) => void)[] = []

/** Para simular una invitación que llega con la app abierta. */
export const inviteListeners: ((i: unknown) => void)[] = []

export function installApi(over: Partial<FakeApi> = {}): FakeApi {
  const api: FakeApi = {
    session: vi.fn().mockResolvedValue(ok(ME)),
    login: vi.fn().mockResolvedValue(ok(ME)),
    cancelLogin: vi.fn().mockResolvedValue(undefined),
    logout: vi.fn().mockResolvedValue(undefined),
    deleteAccount: vi.fn().mockResolvedValue(ok(undefined)),
    sessionPersists: vi.fn().mockResolvedValue(true),
    library: vi.fn().mockResolvedValue(ok([])),
    syncLibrary: vi.fn().mockResolvedValue(ok({ status: 'QUEUED' })),
    syncProgress: vi.fn().mockResolvedValue(ok({ state: 'IDLE', ahead: 0 })),
    openSteamPrivacy: vi.fn().mockResolvedValue(undefined),
    setRoomFilters: vi.fn().mockResolvedValue(ok(room())),
    recommendations: vi.fn().mockResolvedValue(ok(result([rec(1, 'Brotato'), rec(2, 'Risk of Rain Returns'), rec(3, 'Deep Rock Galactic')]))),
    // Con biblioteca por defecto: no se le pide elegir juegos.
    favorites: vi.fn().mockResolvedValue(ok({ needed: false, active: false, games: [] })),
    saveFavorites: vi.fn(async (ids: number[]) => ok({ needed: true, active: true, games: ids.map((id) => ({ id, name: `Juego ${id}`, coverUrl: null })) })),
    gameSuggestions: vi.fn().mockResolvedValue(ok([])),
    searchGames: vi.fn().mockResolvedValue(ok([])),
    myRooms: vi.fn().mockResolvedValue(ok([])),
    createRoom: vi.fn().mockResolvedValue(ok(room())),
    joinRoom: vi.fn().mockResolvedValue(ok(room({ members: [JUAN, GONZA], ownerId: 2 }))),
    room: vi.fn().mockResolvedValue(ok(room())),
    leaveRoom: vi.fn().mockResolvedValue(ok(undefined)),
    roomRecommendations: vi.fn().mockResolvedValue(ok(result([rec(1, 'Brotato'), rec(2, 'Risk of Rain Returns'), rec(3, 'Deep Rock Galactic')]))),
    latestRoomRecommendation: vi.fn().mockResolvedValue(ok(result([rec(1, 'Brotato'), rec(2, 'Risk of Rain Returns'), rec(3, 'Deep Rock Galactic')]))),
    chooseGame: vi.fn().mockResolvedValue(ok(room())),
    copyRoomCode: vi.fn().mockResolvedValue(true),
    copyInviteLink: vi.fn().mockResolvedValue(true),
    // Sin invitación pendiente por defecto: los tests que la quieren la configuran.
    pendingInvite: vi.fn().mockResolvedValue(null),
    dismissInvite: vi.fn().mockResolvedValue(undefined),
    invitables: vi.fn().mockResolvedValue(ok({ people: [], steamFriendsPrivate: false })),
    inviteToRoom: vi.fn().mockResolvedValue(ok(undefined)),
    myInvites: vi.fn().mockResolvedValue(ok([])),
    acceptInvite: vi.fn().mockResolvedValue(ok(room({ members: [JUAN, GONZA], ownerId: 2 }))),
    declineInvite: vi.fn().mockResolvedValue(ok(undefined)),
    localSystem: vi.fn().mockResolvedValue({ cpu: 'AMD Ryzen 5 5500', ramMb: 16384, gpuVendors: ['AMD'] }),
    myHardware: vi.fn().mockResolvedValue(ok(null)),
    saveHardware: vi.fn().mockResolvedValue(ok(PC)),
    forgetHardware: vi.fn().mockResolvedValue(ok(undefined)),
    openGame: vi.fn().mockResolvedValue(ok(undefined)),
    styles: vi.fn().mockResolvedValue(ok([
      { id: 'ROGUELIKE', label: 'Roguelike' },
      { id: 'FARMING', label: 'Granja' },
      { id: 'HORROR', label: 'Terror' }
    ])),
    adminMetrics: vi.fn().mockResolvedValue(ok(METRICS)),
    // Sin pregunta pendiente por defecto: los tests que la quieren la configuran.
    pendingFeedback: vi.fn().mockResolvedValue(ok(null)),
    answerFeedback: vi.fn().mockResolvedValue(ok(undefined)),
    snoozeFeedback: vi.fn().mockResolvedValue(ok(undefined)),
    updateStatus: vi.fn().mockResolvedValue({ kind: 'idle', currentVersion: '0.1.0', enabled: true }),
    installUpdate: vi.fn().mockResolvedValue(undefined),
    onUpdateStatus: vi.fn((listener: (s: unknown) => void) => {
      updateListeners.push(listener)
      return () => updateListeners.splice(updateListeners.indexOf(listener), 1)
    }),
    onInvite: vi.fn((listener: (i: unknown) => void) => {
      inviteListeners.push(listener)
      return () => inviteListeners.splice(inviteListeners.indexOf(listener), 1)
    }),
    gpuCatalog: vi.fn().mockResolvedValue(ok([
      { tier: 8, vendor: 'NVIDIA', name: 'GeForce GTX 980/1060/1650 Super/1660' },
      { tier: 9, vendor: 'AMD', name: 'Radeon RX Vega 64 / RX 5600 XT/5700 / RX 6600' }
    ])),
    ...over
  }
  window.api = api as unknown as QueJugamosApi
  window.platform = 'linux'
  return api
}
