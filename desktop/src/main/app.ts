import type {
  LibraryItem,
  Me,
  QueJugamosApi,
  RecommendationFilters,
  RecommendationResult,
  Result,
  SyncState
} from '../shared/api'
import type { Session } from './api/session'
import { loginWithSteam, type LoginDeps } from './auth/login'

/**
 * Implementación de `window.api` en el proceso principal, sin depender de Electron (se prueba con un backend falso).
 * Valida lo que llega de la ventana: aunque es nuestro código, se trata como entrada no confiable.
 */
export class AppService implements QueJugamosApi {
  private loginAbort: AbortController | null = null

  constructor(
    private readonly http: Session,
    private readonly loginDeps: LoginDeps,
    private readonly persists: () => boolean,
    /** Para traer la ventana al frente cuando el usuario vuelve del navegador. */
    private readonly onLoginReturn: () => void = () => {}
  ) {}

  session = async (): Promise<Result<Me | null>> => {
    const restored = await this.http.restore()
    if (restored === 'none') return { ok: true, data: null }
    if (restored === 'offline') return { ok: false, error: { kind: 'offline' } }
    return this.me()
  }

  login = async (): Promise<Result<Me>> => {
    this.loginAbort?.abort()
    const abort = new AbortController()
    this.loginAbort = abort
    try {
      const tokens = await loginWithSteam(this.loginDeps, abort.signal)
      if (!tokens.ok) return tokens
      this.onLoginReturn()
      await this.http.adopt(tokens.data)
      return this.me()
    } finally {
      if (this.loginAbort === abort) this.loginAbort = null
    }
  }

  cancelLogin = async (): Promise<void> => {
    this.loginAbort?.abort()
  }

  logout = async (): Promise<void> => {
    await this.http.logout()
  }

  sessionPersists = async (): Promise<boolean> => this.persists()

  library = (): Promise<Result<LibraryItem[]>> => this.http.get<LibraryItem[]>('/api/v1/me/library')

  syncLibrary = (): Promise<Result<SyncState>> => this.http.post<SyncState>('/api/v1/me/library/sync')

  recommendations = (filters: RecommendationFilters, limit?: number): Promise<Result<RecommendationResult>> => {
    const query = recommendationQuery(filters, limit)
    return this.http.get<RecommendationResult>(`/api/v1/me/recommendations${query}`)
  }

  private me(): Promise<Result<Me>> {
    return this.http.get<Me>('/api/v1/me')
  }
}

const MODES = new Set(['ANY', 'COOP', 'PVP'])
const MAX_BUDGET = 100_000_000
export const MIN_LIMIT = 3
export const MAX_LIMIT = 48

/** Arma el query string validando cada filtro; lo que no tiene sentido se ignora en vez de mandarse. */
export function recommendationQuery(f: Partial<RecommendationFilters> | null | undefined, limit?: unknown): string {
  const params = new URLSearchParams()
  if (f && typeof f.mode === 'string' && MODES.has(f.mode) && f.mode !== 'ANY') params.set('mode', f.mode)
  if (f?.freeOnly === true) params.set('freeOnly', 'true')
  const budget = f?.maxPriceArs
  if (typeof budget === 'number' && Number.isInteger(budget) && budget >= 0 && budget <= MAX_BUDGET) {
    params.set('maxPriceArs', String(budget))
  }
  if (typeof limit === 'number' && Number.isInteger(limit) && limit > MIN_LIMIT && limit <= MAX_LIMIT) {
    params.set('limit', String(limit))
  }
  const s = params.toString()
  return s ? `?${s}` : ''
}
