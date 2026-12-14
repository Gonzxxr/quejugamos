import { useEffect, useRef } from 'react'

/**
 * Llama a `tick` cada `ms` mientras la ventana está a la vista; si se oculta, frena y al volver consulta enseguida.
 * Un tick no se superpone con el anterior (si la red está lenta, espera).
 */
export function usePolling(tick: () => Promise<unknown>, ms: number, enabled = true) {
  const latest = useRef(tick)
  latest.current = tick

  useEffect(() => {
    if (!enabled) return
    let timer: ReturnType<typeof setTimeout> | undefined
    let stopped = false
    let running = false

    const schedule = () => {
      clearTimeout(timer)
      if (!stopped && document.visibilityState === 'visible') timer = setTimeout(run, ms)
    }
    const run = async () => {
      if (running || stopped) return
      running = true
      try {
        await latest.current()
      } finally {
        running = false
        schedule()
      }
    }
    const onVisibility = () => {
      if (document.visibilityState === 'visible') void run()
      else clearTimeout(timer)
    }

    schedule()
    document.addEventListener('visibilitychange', onVisibility)
    return () => {
      stopped = true
      clearTimeout(timer)
      document.removeEventListener('visibilitychange', onVisibility)
    }
  }, [ms, enabled])
}
