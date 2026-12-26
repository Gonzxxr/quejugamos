import { FEEDBACK_ANSWERS, MAX_FAVORITES, MAX_SEARCH_CHARS, MIN_FAVORITES, MIN_SEARCH_CHARS } from '../shared/api'
import type {
  ApiError,
  Favorites,
  FeedbackAnswer,
  GameCard,
  GpuOption,
  HardwareInput,
  IncomingInvite,
  Invitables,
  Invite,
  LibraryItem,
  LocalSystem,
  PcHardware,
  PendingFeedback,
  Me,
  RecommendationFilters,
  RecommendationResult,
  Result,
  MainApi,
  MetricsReport,
  StyleOption,
  Room,
  SyncProgress,
  SyncState,
  UpdateState
} from '../shared/api'
import type { Session } from './api/session'
import { loginWithSteam, type LoginDeps } from './auth/login'
import type { Invites } from './invites'

/** Steam lleva sola a la cuenta de quien tenga la sesión abierta en el navegador. */
export const STEAM_PRIVACY_URL = 'https://steamcommunity.com/my/edit/settings'

/**
 * Implementación de `window.api` en el proceso principal, sin depender de Electron (se prueba con un backend falso).
 * Valida lo que llega de la ventana: aunque es nuestro código, se trata como entrada no confiable.
 */
export class AppService implements MainApi {
  private loginAbort: AbortController | null = null

  constructor(
    private readonly http: Session,
    private readonly loginDeps: LoginDeps,
    private readonly persists: () => boolean,
    /** Para traer la ventana al frente cuando el usuario vuelve del navegador. */
    private readonly onLoginReturn: () => void = () => {},
    private readonly writeClipboard: (text: string) => void = () => {},
    private readonly readSystem: () => Promise<LocalSystem> = async () => ({ cpu: null, ramMb: null, gpuVendors: [] }),
    private readonly updates: { current(): UpdateState; install(): void } = {
      current: () => ({ kind: 'idle', currentVersion: '0.0.0', enabled: false }),
      install: () => {}
    },
    private readonly openSteam: (appId: string) => Promise<void> = async () => {},
    private readonly invites: Pick<Invites, 'pending' | 'dismiss'> = { pending: null, dismiss: () => {} }
  ) {}

  /**
   * "Ver en Steam" (D-19): primero abre el juego (que es lo que el usuario quiere) y después lo anota para la
   * métrica. Si anotarlo falla (sin conexión), el juego igual se abrió.
   */
  openGame = async (recommendationId: number, gameId: number, steamAppId: string): Promise<Result<void>> => {
    if (!isId(recommendationId) || !isId(gameId) || !isSteamAppId(steamAppId)) return invalid('Datos inválidos')
    await this.openSteam(steamAppId)
    return this.http.post<void>(`/api/v1/me/recommendations/${recommendationId}/open`, { gameId })
  }

  adminMetrics = (): Promise<Result<MetricsReport>> => this.http.get<MetricsReport>('/api/v1/admin/metrics')

  pendingFeedback = async (): Promise<Result<PendingFeedback | null>> => {
    const r = await this.http.get<PendingFeedback | undefined>('/api/v1/me/feedback/pending')
    return r.ok ? { ok: true, data: r.data ?? null } : r
  }

  answerFeedback = async (gameId: number, answer: FeedbackAnswer): Promise<Result<void>> =>
    isId(gameId) && isFeedbackAnswer(answer)
      ? this.http.post<void>('/api/v1/me/feedback', { gameId, answer })
      : invalid('Respuesta inválida')

  snoozeFeedback = async (gameId: number): Promise<Result<void>> =>
    isId(gameId) ? this.http.post<void>('/api/v1/me/feedback/snooze', { gameId }) : invalid('Juego inválido')

  favorites = (): Promise<Result<Favorites>> => this.http.get<Favorites>('/api/v1/me/favorites')

  saveFavorites = async (gameIds: number[]): Promise<Result<Favorites>> => {
    const valid =
      Array.isArray(gameIds) &&
      gameIds.every(isId) &&
      (gameIds.length === 0 || (gameIds.length >= MIN_FAVORITES && gameIds.length <= MAX_FAVORITES))
    return valid ? this.http.request<Favorites>('PUT', '/api/v1/me/favorites', { gameIds }) : invalid('Juegos inválidos')
  }

  gameSuggestions = (): Promise<Result<GameCard[]>> => this.http.get<GameCard[]>('/api/v1/games/suggestions')

  searchGames = async (query: string): Promise<Result<GameCard[]>> => {
    const q = typeof query === 'string' ? query.trim() : ''
    return q.length >= MIN_SEARCH_CHARS && q.length <= MAX_SEARCH_CHARS
      ? this.http.get<GameCard[]>(`/api/v1/games/search?q=${encodeURIComponent(q)}`)
      : invalid('Búsqueda inválida')
  }

  styles = (): Promise<Result<StyleOption[]>> => this.http.get<StyleOption[]>('/api/v1/styles')

  updateStatus = async (): Promise<UpdateState> => this.updates.current()

  installUpdate = async (): Promise<void> => this.updates.install()

  session = async (): Promise<Result<Me | null>> => {
    // Con la sesión abierta no se vuelve a leer del disco: sin llavero ahí no hay nada, y se perdería.
    if (this.http.loggedIn) return this.me()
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

  deleteAccount = async (): Promise<Result<void>> => {
    const r = await this.http.request<void>('DELETE', '/api/v1/me')
    // Solo si se borró: con un error, la sesión sigue para poder reintentar.
    if (r.ok) await this.http.forget()
    return r
  }

  sessionPersists = async (): Promise<boolean> => this.persists()

  library = (): Promise<Result<LibraryItem[]>> => this.http.get<LibraryItem[]>('/api/v1/me/library')

  syncLibrary = (): Promise<Result<SyncState>> => this.http.post<SyncState>('/api/v1/me/library/sync')

  syncProgress = (): Promise<Result<SyncProgress>> => this.http.get<SyncProgress>('/api/v1/me/library/sync')

  openSteamPrivacy = async (): Promise<void> => this.loginDeps.openExternal(STEAM_PRIVACY_URL)

  setRoomFilters = async (roomId: number, filters: RecommendationFilters): Promise<Result<Room>> =>
    isId(roomId)
      ? this.http.request<Room>('PUT', `/api/v1/rooms/${roomId}/filters`, recommendationBody(filters))
      : invalid('Sala inválida')

  recommendations = (filters: RecommendationFilters, limit?: number): Promise<Result<RecommendationResult>> => {
    const query = recommendationQuery(filters, limit)
    return this.http.get<RecommendationResult>(`/api/v1/me/recommendations${query}`)
  }

  // --- Modo grupo ---

  myRooms = (): Promise<Result<Room[]>> => this.http.get<Room[]>('/api/v1/me/rooms')

  createRoom = (): Promise<Result<Room>> => this.http.post<Room>('/api/v1/rooms')

  joinRoom = async (code: string, invitedBy?: number | null): Promise<Result<Room>> => {
    const normalized = normalizeRoomCode(code)
    if (!normalized) return invalid('El código tiene 6 letras y números.')
    // Quien compartió el link solo viaja si es un id válido; si no, se entra igual, sin anotar a nadie.
    return this.http.post<Room>('/api/v1/rooms/join', isId(invitedBy) ? { code: normalized, invitedBy } : { code: normalized })
  }

  room = async (roomId: number): Promise<Result<Room>> =>
    isId(roomId) ? this.http.get<Room>(`/api/v1/rooms/${roomId}`) : invalid('Sala inválida')

  leaveRoom = async (roomId: number): Promise<Result<void>> =>
    isId(roomId) ? this.http.post<void>(`/api/v1/rooms/${roomId}/leave`) : invalid('Sala inválida')

  roomRecommendations = async (
    roomId: number,
    filters: RecommendationFilters,
    limit?: number
  ): Promise<Result<RecommendationResult>> => {
    if (!isId(roomId)) return invalid('Sala inválida')
    return this.http.post<RecommendationResult>(`/api/v1/rooms/${roomId}/recommendations`, recommendationBody(filters, limit))
  }

  latestRoomRecommendation = async (roomId: number): Promise<Result<RecommendationResult>> =>
    isId(roomId)
      ? this.http.get<RecommendationResult>(`/api/v1/rooms/${roomId}/recommendations/latest`)
      : invalid('Sala inválida')

  chooseGame = async (roomId: number, recommendationId: number, gameId: number): Promise<Result<Room>> => {
    if (!isId(roomId) || !isId(recommendationId) || !isId(gameId)) return invalid('Datos inválidos')
    return this.http.post<Room>(`/api/v1/rooms/${roomId}/recommendations/${recommendationId}/accept`, { gameId })
  }

  /** Solo copia algo con forma de código de sala: la ventana no puede escribir cualquier cosa en el portapapeles. */
  copyRoomCode = async (code: string): Promise<boolean> => {
    const normalized = normalizeRoomCode(code)
    if (!normalized) return false
    this.writeClipboard(normalized)
    return true
  }

  /** El link de invitación lo arma el proceso principal con su dirección y mi id: la ventana solo pasa el código. */
  copyInviteLink = async (code: string): Promise<boolean> => {
    const normalized = normalizeRoomCode(code)
    if (!normalized) return false
    const me = await this.me()
    const url = new URL(`/unirme/${normalized}`, this.loginDeps.apiUrl)
    if (me.ok) url.searchParams.set('de', String(me.data.id))
    this.writeClipboard(url.toString())
    return true
  }

  pendingInvite = async (): Promise<Invite | null> => this.invites.pending

  dismissInvite = async (): Promise<void> => this.invites.dismiss()

  invitables = async (roomId: number): Promise<Result<Invitables>> =>
    isId(roomId) ? this.http.get<Invitables>(`/api/v1/rooms/${roomId}/invitables`) : invalid('Sala inválida')

  inviteToRoom = async (roomId: number, userId: number): Promise<Result<void>> =>
    isId(roomId) && isId(userId)
      ? this.http.post<void>(`/api/v1/rooms/${roomId}/invites`, { userId })
      : invalid('Datos inválidos')

  myInvites = (): Promise<Result<IncomingInvite[]>> => this.http.get<IncomingInvite[]>('/api/v1/me/invites')

  acceptInvite = async (inviteId: number): Promise<Result<Room>> =>
    isId(inviteId) ? this.http.post<Room>(`/api/v1/me/invites/${inviteId}/accept`) : invalid('Invitación inválida')

  declineInvite = async (inviteId: number): Promise<Result<void>> =>
    isId(inviteId) ? this.http.post<void>(`/api/v1/me/invites/${inviteId}/decline`) : invalid('Invitación inválida')

  // --- Mi PC ---

  localSystem = (): Promise<LocalSystem> => this.readSystem()

  myHardware = async (): Promise<Result<PcHardware | null>> => {
    const r = await this.http.get<PcHardware | undefined>('/api/v1/me/hardware')
    return r.ok ? { ok: true, data: r.data ?? null } : r
  }

  saveHardware = async (input: HardwareInput): Promise<Result<PcHardware>> => {
    const body = hardwareBody(input)
    return body ? this.http.request<PcHardware>('PUT', '/api/v1/me/hardware', body) : invalid('Datos de la PC inválidos')
  }

  forgetHardware = (): Promise<Result<void>> => this.http.request<void>('DELETE', '/api/v1/me/hardware')

  gpuCatalog = (): Promise<Result<GpuOption[]>> => this.http.get<GpuOption[]>('/api/v1/hardware/gpus')

  private me(): Promise<Result<Me>> {
    return this.http.get<Me>('/api/v1/me')
  }
}

/** Mismo alfabeto que el backend: sin 0/O, 1/I/L. */
const ROOM_CODE = /^[A-HJ-KM-NP-Z2-9]{6}$/

export function normalizeRoomCode(raw: unknown): string | null {
  if (typeof raw !== 'string') return null
  const code = raw.replace(/[\s-]/g, '').toUpperCase()
  return ROOM_CODE.test(code) ? code : null
}

const ALL_FEEDBACK_ANSWERS: readonly string[] = [...FEEDBACK_ANSWERS.LIKED, ...FEEDBACK_ANSWERS.WHY_NOT]

/** Solo las respuestas que existen: la ventana no puede mandar otra cosa. */
export function isFeedbackAnswer(v: unknown): v is FeedbackAnswer {
  return typeof v === 'string' && ALL_FEEDBACK_ANSWERS.includes(v)
}

/** Los números de juego de Steam son enteros (hasta 10 dígitos). */
export function isSteamAppId(v: unknown): v is string {
  return typeof v === 'string' && /^[1-9][0-9]{0,9}$/.test(v)
}

function isId(v: unknown): v is number {
  return typeof v === 'number' && Number.isSafeInteger(v) && v > 0
}

function invalid<T>(message: string): Result<T> {
  const error: ApiError = { kind: 'http', status: 400, message }
  return { ok: false, error }
}

/** Valida lo que manda la ventana antes de reenviarlo (mismos límites que el backend). */
export function hardwareBody(input: unknown): HardwareInput | null {
  if (!input || typeof input !== 'object') return null
  const i = input as Record<string, unknown>
  const text = (v: unknown, max: number) => (typeof v === 'string' && v.trim() && v.length <= max ? v.trim() : null)
  const gpus = Array.isArray(i['gpus']) ? i['gpus'].map((g) => text(g, 200)).filter((g): g is string => g !== null) : []
  if (gpus.length > 4) return null
  const ram = i['ramMb']
  const ramMb = typeof ram === 'number' && Number.isInteger(ram) && ram >= 256 && ram <= 4_194_304 ? ram : null
  return { gpus, cpu: text(i['cpu'], 200), ramMb, chosenGpu: text(i['chosenGpu'], 160) }
}

/** Mismas reglas que el query string del modo solo, como cuerpo JSON para la sala. */
export function recommendationBody(f: Partial<RecommendationFilters> | null | undefined, limit?: unknown) {
  const params = new URLSearchParams(recommendationQuery(f, limit).slice(1))
  const body: Record<string, unknown> = {}
  if (params.has('mode')) body['mode'] = params.get('mode')
  if (params.has('freeOnly')) body['freeOnly'] = true
  if (params.has('maxPriceArs')) body['maxPriceArs'] = Number(params.get('maxPriceArs'))
  if (params.has('limit')) body['limit'] = Number(params.get('limit'))
  if (params.has('runsOnly')) body['runsOnly'] = true
  if (params.has('styles')) body['styles'] = params.get('styles')!.split(',')
  if (params.has('ownership')) body['ownership'] = params.get('ownership')
  return body
}

/** Ids de estilo como los da el backend (ROGUELIKE, OPEN_WORLD...); lo raro se descarta. */
function validStyles(v: unknown): string[] {
  if (!Array.isArray(v)) return []
  return [...new Set(v.filter((s): s is string => typeof s === 'string' && /^[A-Z_]{2,20}$/.test(s)))].slice(0, 40)
}

const MODES = new Set(['ANY', 'COOP', 'PVP'])
const OWNERSHIPS = new Set(['ALL_OWN', 'SOME_OWN'])
const MAX_BUDGET = 100_000_000
export const MIN_LIMIT = 3
export const MAX_LIMIT = 48

/** Arma el query string validando cada filtro; lo que no tiene sentido se ignora en vez de mandarse. */
export function recommendationQuery(f: Partial<RecommendationFilters> | null | undefined, limit?: unknown): string {
  const params = new URLSearchParams()
  if (f && typeof f.mode === 'string' && MODES.has(f.mode) && f.mode !== 'ANY') params.set('mode', f.mode)
  if (f?.freeOnly === true) params.set('freeOnly', 'true')
  if (f?.runsOnly === true) params.set('runsOnly', 'true')
  const styles = validStyles(f?.styles)
  if (styles.length > 0) params.set('styles', styles.join(','))
  if (typeof f?.ownership === 'string' && OWNERSHIPS.has(f.ownership)) params.set('ownership', f.ownership)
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
