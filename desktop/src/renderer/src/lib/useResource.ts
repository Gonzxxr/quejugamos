import { useCallback, useEffect, useRef, useState } from 'react'
import type { ApiError, Result } from '@shared/api'
import { useSession } from './session'

type State<T> = { status: 'loading' } | { status: 'ready'; data: T } | { status: 'error'; error: ApiError }

/**
 * Carga algo de la API. `reload(silent)` lo vuelve a pedir; en silencio deja los datos actuales a la vista
 * mientras llega lo nuevo (sin parpadeo de "cargando").
 */
export function useResource<T>(load: () => Promise<Result<T>>, deps: unknown[] = [], enabled = true) {
  const { onApiError } = useSession()
  const [state, setState] = useState<State<T>>({ status: 'loading' })
  const seq = useRef(0)

  /** @returns el resultado, o null si mientras tanto se pidió otra cosa (y este quedó viejo) */
  const reload = useCallback(
    async (silent = false): Promise<Result<T> | null> => {
      const mine = ++seq.current
      if (!silent) setState({ status: 'loading' })
      const r = await load()
      if (mine !== seq.current) return null
      if (r.ok) setState({ status: 'ready', data: r.data })
      else {
        onApiError(r.error)
        setState((prev) => (silent && prev.status === 'ready' ? prev : { status: 'error', error: r.error }))
      }
      return r
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    deps
  )

  // Mientras no está habilitado (por ejemplo, esperando saber si hay PC cargada) no pide nada y queda "cargando".
  useEffect(() => {
    if (enabled) void reload()
  }, [reload, enabled])

  return { state, reload }
}
