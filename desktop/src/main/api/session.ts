import type { ApiError, Result } from '../../shared/api'
import type { TokenStore } from '../auth/tokenStore'

export interface Tokens {
  accessToken: string
  refreshToken: string
  expiresInSeconds: number
}

type FetchFn = typeof fetch

/** Renovar un poco antes de que venza, para no gastar un pedido en un 401 seguro. */
const EARLY_REFRESH_MS = 30_000

/**
 * Pedidos al backend con el token de acceso, desde el proceso principal.
 *
 * El token de refresco rota en cada uso y el backend toma uno ya usado como robo (revoca todas las sesiones).
 * Por eso la renovación es única aunque haya varios pedidos esperando ({@link refreshOnce}), y un pedido que
 * recibe 401 con un token que ya fue reemplazado reintenta con el nuevo en vez de renovar otra vez.
 */
export class Session {
  private access: string | null = null
  private accessExpiresAt = 0
  private refresh: string | null = null
  private refreshing: Promise<'ok' | 'dead' | 'offline'> | null = null

  constructor(
    private readonly baseUrl: string,
    private readonly store: TokenStore,
    private readonly fetchFn: FetchFn = fetch,
    private readonly now: () => number = Date.now
  ) {}

  get loggedIn(): boolean {
    return this.refresh !== null
  }

  /** Al abrir la app: si hay un token guardado, intenta renovarlo. */
  async restore(): Promise<'ok' | 'none' | 'offline'> {
    this.refresh = await this.store.load()
    if (!this.refresh) return 'none'
    const r = await this.refreshOnce()
    return r === 'ok' ? 'ok' : r === 'offline' ? 'offline' : 'none'
  }

  async adopt(tokens: Tokens): Promise<void> {
    this.setTokens(tokens)
    await this.store.save(tokens.refreshToken)
  }

  /** Cierra la sesión en el backend (si se puede) y borra todo lo local. */
  async logout(): Promise<void> {
    const refresh = this.refresh
    await this.forget()
    if (refresh) {
      try {
        await this.raw('POST', '/api/v1/auth/logout', { refreshToken: refresh })
      } catch {
        // Sin red no se puede revocar; el token igual vence solo.
      }
    }
  }

  async get<T>(path: string): Promise<Result<T>> {
    return this.request<T>('GET', path)
  }

  async post<T>(path: string, body?: unknown): Promise<Result<T>> {
    return this.request<T>('POST', path, body)
  }

  async request<T>(method: string, path: string, body?: unknown): Promise<Result<T>> {
    if (!this.refresh) return fail({ kind: 'unauthenticated' })
    if (!this.access || this.now() >= this.accessExpiresAt - EARLY_REFRESH_MS) {
      const r = await this.refreshOnce()
      if (r !== 'ok') return fail(r === 'offline' ? { kind: 'offline' } : { kind: 'unauthenticated' })
    }
    let used = this.access!
    let res: Response
    try {
      res = await this.raw(method, path, body, used)
      if (res.status === 401) {
        // Si otro pedido ya renovó mientras tanto, alcanza con reintentar con el token nuevo.
        if (this.access === used) {
          const r = await this.refreshOnce()
          if (r !== 'ok') return fail(r === 'offline' ? { kind: 'offline' } : { kind: 'unauthenticated' })
        }
        if (!this.access) return fail({ kind: 'unauthenticated' })
        used = this.access
        res = await this.raw(method, path, body, used)
        if (res.status === 401) {
          await this.forget()
          return fail({ kind: 'unauthenticated' })
        }
      }
    } catch {
      return fail({ kind: 'offline' })
    }
    return toResult<T>(res)
  }

  private refreshOnce(): Promise<'ok' | 'dead' | 'offline'> {
    this.refreshing ??= this.doRefresh().finally(() => {
      this.refreshing = null
    })
    return this.refreshing
  }

  private async doRefresh(): Promise<'ok' | 'dead' | 'offline'> {
    const token = this.refresh
    if (!token) return 'dead'
    let res: Response
    try {
      res = await this.raw('POST', '/api/v1/auth/refresh', { refreshToken: token })
    } catch {
      return 'offline'
    }
    if (res.status === 401 || res.status === 400) {
      await this.forget()
      return 'dead'
    }
    if (!res.ok) return 'offline'
    await this.adopt((await res.json()) as Tokens)
    return 'ok'
  }

  private setTokens(t: Tokens) {
    this.access = t.accessToken
    this.accessExpiresAt = this.now() + t.expiresInSeconds * 1000
    this.refresh = t.refreshToken
  }

  /** Borra la sesión de esta PC, sin avisarle al backend. */
  async forget(): Promise<void> {
    this.access = null
    this.refresh = null
    await this.store.clear()
  }

  private raw(method: string, path: string, body?: unknown, bearer?: string): Promise<Response> {
    const headers: Record<string, string> = { Accept: 'application/json' }
    if (body !== undefined) headers['Content-Type'] = 'application/json'
    if (bearer) headers.Authorization = `Bearer ${bearer}`
    return this.fetchFn(this.baseUrl + path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(15_000)
    })
  }
}

function fail<T>(error: ApiError): Result<T> {
  return { ok: false, error }
}

/** Respuesta del backend a `Result`. Los errores del backend son ProblemDetail (`detail`). */
export async function toResult<T>(res: Response): Promise<Result<T>> {
  if (res.ok) {
    const text = await res.text()
    return { ok: true, data: (text ? JSON.parse(text) : undefined) as T }
  }
  if (res.status === 429) {
    const seconds = Number(res.headers.get('Retry-After'))
    return fail({ kind: 'rate_limited', retryAfterSeconds: Number.isFinite(seconds) && seconds > 0 ? seconds : 60 })
  }
  let message = res.statusText || `Error ${res.status}`
  try {
    const body = (await res.json()) as { detail?: string }
    if (body?.detail) message = body.detail
  } catch {
    // cuerpo vacío o no JSON
  }
  return fail({ kind: 'http', status: res.status, message })
}
