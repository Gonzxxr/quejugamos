import { randomBytes } from 'node:crypto'
import type { ApiError, Result } from '../../shared/api'
import { toResult, type Tokens } from '../api/session'
import { startLoopback, type Loopback } from './loopback'

export interface LoginDeps {
  apiUrl: string
  /** Abre la URL en el navegador del sistema (no en una ventana de la app: el usuario tiene que ver que es Steam). */
  openExternal(url: string): Promise<void>
  fetchFn?: typeof fetch
  loopback?: () => Promise<Loopback>
  timeoutMs?: number
  newState?: () => string
}

export const LOGIN_TIMEOUT_MS = 5 * 60_000

/** 32 bytes al azar en base64url: 43 caracteres, dentro de lo que acepta el backend ([A-Za-z0-9_-]{16,128}). */
export function newState(): string {
  return randomBytes(32).toString('base64url')
}

/**
 * Login con Steam desde la app de escritorio:
 * 0. comprueba que el servidor responde: si está apagado, se avisa en la app en vez de abrir el navegador en una
 *    dirección muerta ("no se puede acceder a este sitio");
 * 1. levanta el servidor de vuelta en 127.0.0.1 con un `state` al azar;
 * 2. abre `/auth/steam/login` en el navegador; el backend redirige a Steam y, al volver, al loopback con un código;
 * 3. canjea el código (con el mismo `state`, que prueba que es esta app la que empezó) por los tokens.
 */
export async function loginWithSteam(deps: LoginDeps, signal?: AbortSignal): Promise<Result<Tokens>> {
  const fetchFn = deps.fetchFn ?? fetch
  try {
    // Cualquier respuesta (incluso un error) alcanza: lo que se busca es que haya alguien del otro lado.
    await fetchFn(new URL('/actuator/health', deps.apiUrl), { signal: AbortSignal.timeout(6_000) })
  } catch {
    return fail({ kind: 'offline' })
  }
  const state = (deps.newState ?? newState)()
  let loopback: Loopback
  try {
    loopback = await (deps.loopback ?? startLoopback)()
  } catch {
    return fail({ kind: 'http', status: 0, message: 'No se pudo preparar el inicio de sesión' })
  }
  try {
    const url = new URL('/api/v1/auth/steam/login', deps.apiUrl)
    url.searchParams.set('state', state)
    url.searchParams.set('redirect_uri', loopback.redirectUri)
    const waiting = loopback.waitForCallback(state, deps.timeoutMs ?? LOGIN_TIMEOUT_MS, signal)
    await deps.openExternal(url.toString())
    const back = await waiting

    switch (back.kind) {
      case 'cancelled':
        return fail({ kind: 'login_failed', reason: 'cancelled' })
      case 'timeout':
        return fail({ kind: 'login_failed', reason: 'timeout' })
      case 'error':
        return fail({ kind: 'login_failed', reason: 'rejected' })
    }

    let res: Response
    try {
      res = await fetchFn(new URL('/api/v1/auth/token', deps.apiUrl), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify({ code: back.code, state }),
        signal: AbortSignal.timeout(15_000)
      })
    } catch {
      return fail({ kind: 'offline' })
    }
    if (res.status === 400 || res.status === 401) return fail({ kind: 'login_failed', reason: 'rejected' })
    return toResult<Tokens>(res)
  } finally {
    await loopback.close()
  }
}

function fail<T>(error: ApiError): Result<T> {
  return { ok: false, error }
}
