import { vi, type Mock } from 'vitest'
import type { LibraryItem, Me, QueJugamosApi, RecommendationItem, RecommendationResult, Result } from '@shared/api'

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
    name,
    coverUrl: null,
    genres: ['Action'],
    tags: ['Roguelike', 'Co-op'],
    price: { free: false, usdCents: 799, discountPercent: 0, ars: 16000 },
    ownedBy: [],
    score: 0.8,
    reasons: ['Parecido a Vampire Survivors (47 horas)', 'US$ 7,99 · ≈ $ 16.000 con impuestos', 'Cooperativo online'],
    players: [{ userId: 1, displayName: 'Jugador de Prueba', score: 0.8 }],
    ...over
  }
}

export function result(items: RecommendationItem[], message: string | null = null): RecommendationResult {
  return { id: 1, mode: 'SOLO', items, message }
}

/** `window.api` falso: cada función es un mock que el test puede reconfigurar. */
export type FakeApi = Record<keyof QueJugamosApi, Mock>

export function installApi(over: Partial<FakeApi> = {}): FakeApi {
  const api: FakeApi = {
    session: vi.fn().mockResolvedValue(ok(ME)),
    login: vi.fn().mockResolvedValue(ok(ME)),
    cancelLogin: vi.fn().mockResolvedValue(undefined),
    logout: vi.fn().mockResolvedValue(undefined),
    sessionPersists: vi.fn().mockResolvedValue(true),
    library: vi.fn().mockResolvedValue(ok([])),
    syncLibrary: vi.fn().mockResolvedValue(ok({ status: 'QUEUED' })),
    recommendations: vi.fn().mockResolvedValue(ok(result([rec(1, 'Brotato'), rec(2, 'Risk of Rain Returns'), rec(3, 'Deep Rock Galactic')]))),
    ...over
  }
  window.api = api as unknown as QueJugamosApi
  window.platform = 'linux'
  return api
}
