import { createContext, useContext } from 'react'
import type { ApiError, Me } from '@shared/api'

interface SessionContextValue {
  me: Me | null
  /** Avisarle a la app de un error de la API (la sesión vencida lleva al login). */
  onApiError: (error: ApiError) => void
  /** Portada para el fondo ambiental de la ventana. */
  setBackdrop: (url: string | null) => void
}

export const SessionContext = createContext<SessionContextValue>({ me: null, onApiError: () => {}, setBackdrop: () => {} })

export const useSession = () => useContext(SessionContext)
