import { useCallback, useEffect, useRef, useState } from 'react'
import type { ApiError, Result } from '@shared/api'
import { useSession } from './session'

type State<T> = { status: 'loading' } | { status: 'ready'; data: T } | { status: 'error'; error: ApiError }

/**
 * Carga algo de la API. `reload(silent)` lo vuelve a pedir; en silencio deja los datos actuales a la vista
 * mientras llega lo nuevo (sin parpadeo de "cargando").
 */
export function useResource<T>(load: () => Promise<Result<T>>, deps: unknown[] = []) {
  const { onApiError } = useSession()
  const [state, setState] = useState<State<T>>({ status: 'loading' })
  const seq = useRef(0)

  const reload = useCallback(
    async (silent = false) => {
      const mine = ++seq.current
      if (!silent) setState({ status: 'loading' })
      const r = await load()
      if (mine !== seq.current) return
      if (r.ok) setState({ status: 'ready', data: r.data })
      else {
        onApiError(r.error)
        setState((prev) => (silent && prev.status === 'ready' ? prev : { status: 'error', error: r.error }))
      }
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    deps
  )

  useEffect(() => {
    void reload()
  }, [reload])

  return { state, reload }
}
