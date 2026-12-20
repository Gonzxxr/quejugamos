import { createContext, useContext } from 'react'
import type { ApiError, Me, PcHardware } from '@shared/api'

interface SessionContextValue {
  me: Me | null
  /** Avisarle a la app de un error de la API (la sesión vencida lleva al login). */
  onApiError: (error: ApiError) => void
  /** "Mi PC": undefined mientras carga, null si no dio permiso. */
  pc?: PcHardware | null
  setPc?: (pc: PcHardware | null) => void
  /** Vuelve a pedir mis datos (por ejemplo, si el perfil de Steam sigue privado después de sincronizar). */
  refreshMe?: () => Promise<void>
  /** Abre la hoja de permiso para usar la PC. */
  askForPc?: () => void
}

export const SessionContext = createContext<SessionContextValue>({ me: null, onApiError: () => {} })

export const useSession = () => useContext(SessionContext)
