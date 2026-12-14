/**
 * Contrato entre la ventana (React) y el proceso principal. La ventana nunca ve tokens ni hace pedidos de red:
 * solo puede llamar a estas funciones, que el preload expone como `window.api`.
 */

export type ApiError =
  /** No hay sesión o venció y no se pudo renovar: hay que volver a entrar. */
  | { kind: 'unauthenticated' }
  /** El backend no responde (apagado, sin red). */
  | { kind: 'offline' }
  /** El backend pide esperar (por ejemplo, sincronizar de nuevo antes de 6 h). */
  | { kind: 'rate_limited'; retryAfterSeconds: number }
  /** El login en el navegador falló, se canceló o pasó el tiempo. */
  | { kind: 'login_failed'; reason: 'rejected' | 'cancelled' | 'timeout' }
  | { kind: 'http'; status: number; message: string }

export type Result<T> = { ok: true; data: T } | { ok: false; error: ApiError }

export interface LinkedAccount {
  provider: string
  externalId: string
  profileVisibility: 'PUBLIC' | 'PRIVATE' | 'UNKNOWN' | string
  syncStatus: string
  lastSyncedAt: string | null
}

export interface Me {
  id: number
  displayName: string
  avatarUrl: string | null
  accounts: LinkedAccount[]
}

export interface LibraryItem {
  gameId: number
  name: string
  coverUrl: string | null
  playtimeMinutes: number
  playtime2WeeksMinutes: number
  lastPlayedAt: string | null
}

export type SyncState = { status: 'QUEUED' | 'ALREADY_QUEUED' | string }

export type Mode = 'ANY' | 'COOP' | 'PVP'

export interface RecommendationFilters {
  mode: Mode
  freeOnly: boolean
  /** Presupuesto por persona en pesos con impuestos; null = sin límite. */
  maxPriceArs: number | null
}

export interface Price {
  free: boolean
  usdCents: number | null
  discountPercent: number | null
  /** Estimación con impuestos; null si es gratis o falta la cotización. */
  ars: number | null
}

/** Cuánto encaja el juego con lo que juega cada integrante, de 0 a 1. */
export interface PlayerScore {
  userId: number
  displayName: string
  score: number
}

export interface RecommendationItem {
  gameId: number
  name: string
  coverUrl: string | null
  genres: string[]
  tags: string[]
  price: Price
  ownedBy: string[]
  score: number
  reasons: string[]
  players: PlayerScore[]
}

export interface RecommendationResult {
  id: number
  mode: string
  items: RecommendationItem[]
  /** Explicación cuando hay menos de 3 juegos; null si está todo bien. */
  message: string | null
}

export interface RoomMember {
  userId: number
  displayName: string
  avatarUrl: string | null
}

/** El juego que eligió el grupo con "¡Jugamos este!". */
export interface ChosenGame {
  gameId: number
  name: string
  chosenBy: string
  chosenAt: string
}

/** La última recomendación de la sala (el resultado completo se pide aparte cuando cambia `id`). */
export interface RoomLatest {
  id: number
  requestedBy: string
  createdAt: string
  chosen: ChosenGame | null
}

export interface Room {
  id: number
  code: string
  ownerId: number
  expiresAt: string
  members: RoomMember[]
  latest: RoomLatest | null
}

export interface QueJugamosApi {
  /** Al abrir la app: recupera la sesión guardada. `null` si no hay. */
  session(): Promise<Result<Me | null>>
  /** Abre Steam en el navegador y espera a que el usuario vuelva. */
  login(): Promise<Result<Me>>
  cancelLogin(): Promise<void>
  logout(): Promise<void>
  /** Si la sesión se guarda cifrada en disco. Si no, hay que entrar cada vez que se abre la app. */
  sessionPersists(): Promise<boolean>
  library(): Promise<Result<LibraryItem[]>>
  syncLibrary(): Promise<Result<SyncState>>
  /** `limit`: cuántos juegos (3 a 48). Los 3 primeros son los principales; el resto, la lista larga. */
  recommendations(filters: RecommendationFilters, limit?: number): Promise<Result<RecommendationResult>>

  // --- Modo grupo ---
  /** Salas abiertas en las que estoy (para volver a la sala al abrir la app). */
  myRooms(): Promise<Result<Room[]>>
  createRoom(): Promise<Result<Room>>
  /** `code`: 6 caracteres; mayúsculas o minúsculas, con o sin espacios. */
  joinRoom(code: string): Promise<Result<Room>>
  room(roomId: number): Promise<Result<Room>>
  leaveRoom(roomId: number): Promise<Result<void>>
  /** Pide recomendaciones para todos los de la sala; pasan a ser "la última" que ven todos. */
  roomRecommendations(roomId: number, filters: RecommendationFilters, limit?: number): Promise<Result<RecommendationResult>>
  /** La última recomendación de la sala, igual a la que vio quien la pidió. */
  latestRoomRecommendation(roomId: number): Promise<Result<RecommendationResult>>
  /** "¡Jugamos este!" */
  chooseGame(roomId: number, recommendationId: number, gameId: number): Promise<Result<Room>>
  /** Copia el código de la sala (lo hace el proceso principal: la ventana no tiene permiso de portapapeles). */
  copyRoomCode(code: string): Promise<boolean>
}

/** Nombres de los canales IPC. Un canal por función, nada genérico. */
export const Channels = {
  session: 'qj:session',
  login: 'qj:login',
  cancelLogin: 'qj:cancel-login',
  logout: 'qj:logout',
  sessionPersists: 'qj:session-persists',
  library: 'qj:library',
  syncLibrary: 'qj:sync-library',
  recommendations: 'qj:recommendations',
  myRooms: 'qj:my-rooms',
  createRoom: 'qj:create-room',
  joinRoom: 'qj:join-room',
  room: 'qj:room',
  leaveRoom: 'qj:leave-room',
  roomRecommendations: 'qj:room-recommendations',
  latestRoomRecommendation: 'qj:latest-room-recommendation',
  chooseGame: 'qj:choose-game',
  copyRoomCode: 'qj:copy-room-code'
} as const satisfies Record<keyof QueJugamosApi, string>
