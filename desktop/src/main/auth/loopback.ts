import { createServer, type Server } from 'node:http'
import type { AddressInfo } from 'node:net'
import { CALLBACK_PAGE_CSP, callbackPage } from './callbackPage'

export type CallbackResult =
  | { kind: 'code'; code: string }
  | { kind: 'error'; error: string }
  | { kind: 'cancelled' }
  | { kind: 'timeout' }

export interface Loopback {
  /** `http://127.0.0.1:<puerto>/callback`, lo que se le manda al backend como redirect_uri. */
  readonly redirectUri: string
  /** Espera la vuelta del navegador con este `state`. Se resuelve una sola vez y cierra el servidor. */
  waitForCallback(state: string, timeoutMs: number, signal?: AbortSignal): Promise<CallbackResult>
  close(): Promise<void>
}

/**
 * Servidor HTTP de un solo uso para recibir la vuelta del login de Steam (RFC 8252, loopback).
 *
 * - Escucha solo en 127.0.0.1, en un puerto que elige el sistema: nadie de la red puede llegar.
 * - Solo atiende `GET /callback`. Un pedido con otro `state` se rechaza y se sigue esperando: así otra página
 *   que adivine el puerto no puede cortar ni completar el login.
 */
export async function startLoopback(): Promise<Loopback> {
  let settle: ((r: CallbackResult) => void) | null = null
  let expectedState: string | null = null

  const server: Server = createServer((req, res) => {
    const url = new URL(req.url ?? '/', 'http://127.0.0.1')
    if (req.method !== 'GET' || url.pathname !== '/callback') {
      res.writeHead(404).end()
      return
    }
    const state = url.searchParams.get('state')
    if (!expectedState || state !== expectedState) {
      res.writeHead(400, { 'Content-Type': 'text/html; charset=utf-8', 'Content-Security-Policy': CALLBACK_PAGE_CSP }).end(callbackPage('invalid'))
      return
    }
    const code = url.searchParams.get('code')
    const error = url.searchParams.get('error')
    const ok = Boolean(code) && !error
    res
      .writeHead(ok ? 200 : 400, {
        'Content-Type': 'text/html; charset=utf-8',
        'Cache-Control': 'no-store',
        'Content-Security-Policy': CALLBACK_PAGE_CSP
      })
      .end(callbackPage(ok ? 'success' : 'failed'))
    settle?.(ok ? { kind: 'code', code: code! } : { kind: 'error', error: error ?? 'missing_code' })
  })

  await new Promise<void>((resolve, reject) => {
    server.once('error', reject)
    server.listen(0, '127.0.0.1', () => resolve())
  })
  const { port } = server.address() as AddressInfo

  const close = () =>
    new Promise<void>((resolve) => {
      server.closeAllConnections()
      server.close(() => resolve())
    })

  return {
    redirectUri: `http://127.0.0.1:${port}/callback`,
    close,
    waitForCallback(state, timeoutMs, signal) {
      expectedState = state
      return new Promise<CallbackResult>((resolve) => {
        let done = false
        const finish = (r: CallbackResult) => {
          if (done) return
          done = true
          clearTimeout(timer)
          signal?.removeEventListener('abort', onAbort)
          settle = null
          // La respuesta HTML ya salió; se cierra después de entregarla.
          setImmediate(() => void close())
          resolve(r)
        }
        const onAbort = () => finish({ kind: 'cancelled' })
        const timer = setTimeout(() => finish({ kind: 'timeout' }), timeoutMs)
        if (signal?.aborted) return onAbort()
        signal?.addEventListener('abort', onAbort)
        settle = finish
      })
    }
  }
}
