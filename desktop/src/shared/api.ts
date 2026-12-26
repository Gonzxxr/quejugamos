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

/** Una invitación a una sala que llegó por un link (D-27). `invitedBy`: quien compartió el link, si lo dice. */
export interface Invite {
  code: string
  invitedBy: number | null
}

/** Alguien a quien puedo invitar a la sala (D-27): conocido por una sala o recomendación compartida, o amigo de Steam. */
export interface InvitablePerson {
  userId: number
  displayName: string
  avatarUrl: string | null
  playedTogether: boolean
  steamFriend: boolean
  /** Ya tiene una invitación pendiente a esta sala. */
  invited: boolean
}

export interface Invitables {
  people: InvitablePerson[]
  /** Mi lista de amigos de Steam es privada: solo aparecen los amigos que tienen la suya pública. */
  steamFriendsPrivate: boolean
}

/** Una invitación que me mandó alguien desde la app (D-27). `members`: cuántos hay en la sala ahora. */
export interface IncomingInvite {
  id: number
  roomId: number
  code: string
  from: { userId: number; displayName: string; avatarUrl: string | null }
  members: number
  createdAt: string
}

export interface Me {
  id: number
  displayName: string
  avatarUrl: string | null
  accounts: LinkedAccount[]
  /** Ve la pantalla de métricas (ADMIN_STEAM_IDS en el backend). */
  admin?: boolean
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

/** Cómo viene la biblioteca que se está esperando (D-48). `ahead`: cuántas salen antes. */
export interface SyncProgress {
  state: 'IDLE' | 'QUEUED' | 'RUNNING' | 'FAILED'
  ahead: number
}

export type Mode = 'ANY' | 'COOP' | 'PVP'

export interface RecommendationFilters {
  mode: Mode
  freeOnly: boolean
  /** Presupuesto por persona en pesos con impuestos; null = sin límite. */
  maxPriceArs: number | null
  /** Sacar lo que no corre en la PC de alguno (por defecto se muestra con aviso). */
  runsOnly?: boolean
  /** Estilos (ids de `styles()`); varios = cualquiera de ellos. */
  styles?: string[]
  /** De qué bibliotecas salen los juegos (D-23); sin decir = nuevos. */
  ownership?: Ownership
}

/** NEW: juegos nuevos · ALL_OWN: los tienen todos (se juega ya) · SOME_OWN: los tiene al menos uno. */
export type Ownership = 'NEW' | 'ALL_OWN' | 'SOME_OWN'

/** Un estilo para filtrar (roguelike, granja...), con su nombre para mostrar. */
export interface StyleOption {
  id: string
  label: string
}

/** Si un juego corre en la PC de un integrante (solo los que cargaron su PC y si se conocen los requisitos). */
export type Fit = 'RUNS' | 'TIGHT' | 'NO'

export interface PlayerFit {
  userId: number
  fit: Fit
}

/** Lo que la app lee de la PC, antes de mandar nada (se muestra en la hoja de permiso). */
export interface LocalSystem {
  cpu: string | null
  ramMb: number | null
  /** Fabricantes de las placas que ve el sistema (para avisar si hay una segunda placa). */
  gpuVendors: string[]
}

export interface HardwareInput {
  gpus: string[]
  cpu: string | null
  ramMb: number | null
  /** Una placa de la lista, si la detección se equivocó. */
  chosenGpu?: string | null
}

/** "Mi PC", como la entiende el backend. */
export interface PcHardware {
  detectedGpus: string[]
  gpuName: string | null
  gpuTier: number | null
  gpuManual: boolean
  cpu: string | null
  cpuTier: number | null
  ramMb: number | null
  updatedAt: string
}

export interface GpuOption {
  tier: number
  vendor: string
  name: string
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
  /** El número del juego en Steam, para "Ver en Steam"; null si no se conoce. */
  steamAppId?: string | null
  name: string
  coverUrl: string | null
  genres: string[]
  tags: string[]
  price: Price
  ownedBy: string[]
  score: number
  reasons: string[]
  players: PlayerScore[]
  hardware: PlayerFit[]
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

/** `version` sube con cada cambio; `changedBy` es null si esa persona borró su cuenta. */
export interface SharedFilters {
  version: number
  changedById: number | null
  changedBy: string | null
  values: RecommendationFilters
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
  /** Los filtros de la sala (D-47); null si nadie los tocó. */
  filters?: SharedFilters | null
}

/** Estado de la autoactualización (D-18). `enabled` es false en desarrollo. */
export type UpdateState =
  | { kind: 'idle'; currentVersion: string; enabled: boolean }
  | { kind: 'downloading' | 'ready'; version: string; currentVersion: string; enabled: boolean }

/** La métrica principal (D-19). `rate` es null mientras no haya casos cerrados. */
export interface Tally {
  reached: number
  notReached: number
  pending: number
  rate: number | null
}

export interface MetricsReport {
  windowDays: number
  thresholdMinutes: number
  overall: Tally
  opened: Tally
  chosen: Tally
  groups: { succeeded: number; failed: number; pending: number; rate: number | null }
  weeks: { weekStart: string; reached: number; notReached: number }[]
  recent: { userName: string; gameName: string; kind: 'OPENED' | 'CHOSEN'; acceptedAt: string; minutesNow: number; status: 'REACHED' | 'NOT_REACHED' | 'PENDING' }[]
  /** Respuestas de "¿Les gustó?" (D-26). `reasons`: por qué no llegaron, de más a menos (sin "Prefiero no responder"). */
  feedback: {
    loved: number
    ok: number
    notForMe: number
    reasons: { answer: WhyNotAnswer; count: number }[]
    declined: number
  }
  /** Invitaciones (D-27). Todavía no hay ningún beneficio atado. */
  invites: {
    joinsByInvite: number
    broughtIn: number
    sent: number
    accepted: number
    declined: number
    topInviters: { displayName: string; broughtIn: number; joins: number }[]
  }
}

// --- "¿Les gustó?" (D-26) ---

/** Si llegó a las 2 horas se pregunta si le gustó; si pasaron los 14 días sin llegar, qué pasó. */
export type FeedbackQuestion = 'LIKED' | 'WHY_NOT'

export type LikedAnswer = 'LOVED' | 'OK' | 'NOT_FOR_ME'
/** `DECLINED` = "Prefiero no responder": cierra la pregunta para siempre. */
export type WhyNotAnswer = 'NOT_BOUGHT' | 'TOO_EXPENSIVE' | 'NO_ONE' | 'DOESNT_RUN' | 'CHANGED_MIND' | 'OTHER' | 'DECLINED'
export type FeedbackAnswer = LikedAnswer | WhyNotAnswer

export const FEEDBACK_ANSWERS: Record<FeedbackQuestion, readonly FeedbackAnswer[]> = {
  LIKED: ['LOVED', 'OK', 'NOT_FOR_ME'],
  WHY_NOT: ['NOT_BOUGHT', 'TOO_EXPENSIVE', 'NO_ONE', 'DOESNT_RUN', 'CHANGED_MIND', 'OTHER', 'DECLINED']
}

export interface PendingFeedback {
  gameId: number
  gameName: string
  coverUrl: string | null
  question: FeedbackQuestion
  /** Minutos jugados desde que lo eligió. */
  minutesPlayed: number
}

// --- Juegos que te gustan (D-50) ---

export const MIN_FAVORITES = 3
export const MAX_FAVORITES = 10
/** Con menos letras no se busca. */
export const MIN_SEARCH_CHARS = 2
export const MAX_SEARCH_CHARS = 60

export interface GameCard {
  id: number
  name: string
  coverUrl: string | null
}

export interface Favorites {
  /** Steam no nos dice ninguna hora jugada: conviene pedirle que elija. */
  needed: boolean
  /** Lo que elija cuenta en sus recomendaciones (deja de contar cuando ya jugó varios juegos). */
  active: boolean
  games: GameCard[]
}

export interface QueJugamosApi {
  /** Al abrir la app: recupera la sesión guardada. `null` si no hay. */
  session(): Promise<Result<Me | null>>
  /** Abre Steam en el navegador y espera a que el usuario vuelva. */
  login(): Promise<Result<Me>>
  cancelLogin(): Promise<void>
  logout(): Promise<void>
  /** Borra la cuenta y todo lo suyo en el servidor, sin vuelta atrás, y cierra la sesión (D-46). */
  deleteAccount(): Promise<Result<void>>
  /** Si la sesión se guarda cifrada en disco. Si no, hay que entrar cada vez que se abre la app. */
  sessionPersists(): Promise<boolean>
  library(): Promise<Result<LibraryItem[]>>
  syncLibrary(): Promise<Result<SyncState>>
  syncProgress(): Promise<Result<SyncProgress>>
  /** Abre en el navegador la página de privacidad de Steam (dirección fija: no recibe nada de la ventana). */
  openSteamPrivacy(): Promise<void>
  /** `limit`: cuántos juegos (3 a 48). Los 3 primeros son los principales; el resto, la lista larga. */
  recommendations(filters: RecommendationFilters, limit?: number): Promise<Result<RecommendationResult>>

  // --- Juegos que te gustan (D-50) ---
  favorites(): Promise<Result<Favorites>>
  /** Reemplaza la lista: de 3 a 10 juegos, o ninguno para borrarla. */
  saveFavorites(gameIds: number[]): Promise<Result<Favorites>>
  /** Juegos conocidos y de tipos distintos, para elegir sin escribir. */
  gameSuggestions(): Promise<Result<GameCard[]>>
  searchGames(query: string): Promise<Result<GameCard[]>>

  // --- Modo grupo ---
  /** Salas abiertas en las que estoy (para volver a la sala al abrir la app). */
  myRooms(): Promise<Result<Room[]>>
  createRoom(): Promise<Result<Room>>
  /**
   * `code`: 6 caracteres; mayúsculas o minúsculas, con o sin espacios. `invitedBy`: quien compartió el link, cuando
   * se entra desde una invitación (D-27).
   */
  joinRoom(code: string, invitedBy?: number | null): Promise<Result<Room>>
  room(roomId: number): Promise<Result<Room>>
  leaveRoom(roomId: number): Promise<Result<void>>
  /** Cambia los filtros para toda la sala (D-47). */
  setRoomFilters(roomId: number, filters: RecommendationFilters): Promise<Result<Room>>
  /** Pide recomendaciones para todos los de la sala; pasan a ser "la última" que ven todos. */
  roomRecommendations(roomId: number, filters: RecommendationFilters, limit?: number): Promise<Result<RecommendationResult>>
  /** La última recomendación de la sala, igual a la que vio quien la pidió. */
  latestRoomRecommendation(roomId: number): Promise<Result<RecommendationResult>>
  /** "¡Jugamos este!" */
  chooseGame(roomId: number, recommendationId: number, gameId: number): Promise<Result<Room>>
  /** Copia el código de la sala (lo hace el proceso principal: la ventana no tiene permiso de portapapeles). */
  copyRoomCode(code: string): Promise<boolean>
  /** Copia el link de invitación de la sala, con mi id para que se sepa quién invitó (D-27). */
  copyInviteLink(code: string): Promise<boolean>
  /** La invitación que llegó por un link y todavía no se aceptó ni se descartó. */
  pendingInvite(): Promise<Invite | null>
  dismissInvite(): Promise<void>
  /** Gente que puedo invitar a la sala. */
  invitables(roomId: number): Promise<Result<Invitables>>
  inviteToRoom(roomId: number, userId: number): Promise<Result<void>>
  /** Invitaciones que me mandaron desde la app y siguen pendientes. */
  myInvites(): Promise<Result<IncomingInvite[]>>
  /** Acepta: entra a la sala y la devuelve. */
  acceptInvite(inviteId: number): Promise<Result<Room>>
  declineInvite(inviteId: number): Promise<Result<void>>

  // --- Mi PC (solo con permiso) ---
  /** Procesador, RAM y fabricantes de placas, leídos localmente. No manda nada. */
  localSystem(): Promise<LocalSystem>
  /** La PC guardada; null si no dio permiso todavía. */
  myHardware(): Promise<Result<PcHardware | null>>
  saveHardware(input: HardwareInput): Promise<Result<PcHardware>>
  forgetHardware(): Promise<Result<void>>
  gpuCatalog(): Promise<Result<GpuOption[]>>

  /** Los estilos para filtrar, con su nombre en castellano. */
  styles(): Promise<Result<StyleOption[]>>

  // --- Métrica (D-19) ---
  /** "Ver en Steam": abre el juego en Steam y lo anota como elegido para la métrica. */
  openGame(recommendationId: number, gameId: number, steamAppId: string): Promise<Result<void>>
  /** Solo administradores (para el resto, 404). */
  adminMetrics(): Promise<Result<MetricsReport>>

  // --- "¿Les gustó?" (D-26) ---
  /** La pregunta para mostrar ahora; null si no hay ninguna. */
  pendingFeedback(): Promise<Result<PendingFeedback | null>>
  answerFeedback(gameId: number, answer: FeedbackAnswer): Promise<Result<void>>
  /** "Ahora no": la esconde unos días; a la segunda vez no se pregunta más. */
  snoozeFeedback(gameId: number): Promise<Result<void>>

  // --- Actualizaciones ---
  updateStatus(): Promise<UpdateState>
  /** Cierra, instala la versión bajada y vuelve a abrir. */
  installUpdate(): Promise<void>
  /** Avisos del proceso principal cuando cambia el estado. Devuelve cómo dejar de escuchar. */
  onUpdateStatus(listener: (state: UpdateState) => void): () => void
  /** Avisa cuando llega una invitación con la app ya abierta. Devuelve cómo dejar de escuchar. */
  onInvite(listener: (invite: Invite) => void): () => void
}

/** Lo que implementa el proceso principal: todo menos las suscripciones a eventos, que arma el preload. */
export type MainApi = Omit<QueJugamosApi, 'onUpdateStatus' | 'onInvite'>

/** Nombres de los canales IPC. Un canal por función, nada genérico. */
export const Channels = {
  session: 'qj:session',
  login: 'qj:login',
  cancelLogin: 'qj:cancel-login',
  logout: 'qj:logout',
  deleteAccount: 'qj:delete-account',
  sessionPersists: 'qj:session-persists',
  library: 'qj:library',
  syncLibrary: 'qj:sync-library',
  syncProgress: 'qj:sync-progress',
  openSteamPrivacy: 'qj:open-steam-privacy',
  setRoomFilters: 'qj:set-room-filters',
  recommendations: 'qj:recommendations',
  favorites: 'qj:favorites',
  saveFavorites: 'qj:save-favorites',
  gameSuggestions: 'qj:game-suggestions',
  searchGames: 'qj:search-games',
  myRooms: 'qj:my-rooms',
  createRoom: 'qj:create-room',
  joinRoom: 'qj:join-room',
  room: 'qj:room',
  leaveRoom: 'qj:leave-room',
  roomRecommendations: 'qj:room-recommendations',
  latestRoomRecommendation: 'qj:latest-room-recommendation',
  chooseGame: 'qj:choose-game',
  copyRoomCode: 'qj:copy-room-code',
  copyInviteLink: 'qj:copy-invite-link',
  pendingInvite: 'qj:pending-invite',
  dismissInvite: 'qj:dismiss-invite',
  invitables: 'qj:invitables',
  inviteToRoom: 'qj:invite-to-room',
  myInvites: 'qj:my-invites',
  acceptInvite: 'qj:accept-invite',
  declineInvite: 'qj:decline-invite',
  localSystem: 'qj:local-system',
  myHardware: 'qj:my-hardware',
  saveHardware: 'qj:save-hardware',
  forgetHardware: 'qj:forget-hardware',
  gpuCatalog: 'qj:gpu-catalog',
  updateStatus: 'qj:update-status',
  openGame: 'qj:open-game',
  styles: 'qj:styles',
  adminMetrics: 'qj:admin-metrics',
  pendingFeedback: 'qj:pending-feedback',
  answerFeedback: 'qj:answer-feedback',
  snoozeFeedback: 'qj:snooze-feedback',
  installUpdate: 'qj:install-update'
} as const satisfies Record<keyof MainApi, string>

/** Avisos del proceso principal a la ventana (no son pedidos). */
export const Events = {
  updateStatus: 'qj:event-update-status',
  invite: 'qj:event-invite'
} as const
