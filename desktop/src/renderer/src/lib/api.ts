import type { ApiError, QueJugamosApi } from '@shared/api'

declare global {
  interface Window {
    api: QueJugamosApi
    platform: string
  }
}

export const api = (): QueJugamosApi => window.api

/** Mensaje para el usuario según el tipo de error. */
export function errorMessage(error: ApiError): string {
  switch (error.kind) {
    case 'offline':
      return 'No pudimos conectar con QuéJugamos. Revisá tu internet; si anda bien, puede que el servidor esté apagado: probá de nuevo en un rato.'
    case 'unauthenticated':
      return 'Tu sesión venció. Volvé a entrar.'
    case 'rate_limited':
      return 'Esperá un momento antes de volver a intentarlo.'
    case 'login_failed':
      return error.reason === 'timeout'
        ? 'Pasó demasiado tiempo. Intentá entrar de nuevo.'
        : error.reason === 'cancelled'
          ? 'Cancelaste el inicio de sesión.'
          : 'Steam no confirmó el inicio de sesión. Intentá de nuevo.'
    case 'http':
      return error.status >= 500 ? 'Algo falló de nuestro lado. Intentá de nuevo en un rato.' : error.message
  }
}
