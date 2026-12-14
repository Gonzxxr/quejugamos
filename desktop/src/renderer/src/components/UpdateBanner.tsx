import { AnimatePresence, motion } from 'motion/react'
import { ArrowDownToLine, RotateCw } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { UpdateState } from '@shared/api'
import { api } from '../lib/api'
import { spring } from '../lib/motion'
import { Button } from './Button'

/** Estado de la autoactualización: lo pide al abrir y después escucha los avisos del proceso principal. */
export function useUpdates(): UpdateState | null {
  const [state, setState] = useState<UpdateState | null>(null)
  useEffect(() => {
    let alive = true
    void api().updateStatus().then((s) => alive && setState(s))
    const stop = api().onUpdateStatus((s) => setState(s))
    return () => {
      alive = false
      stop()
    }
  }, [])
  return state
}

/**
 * Aviso de versión nueva (D-18), solo cuando ya está bajada: no interrumpe. "Reiniciar" la instala al momento;
 * si no, se instala sola al cerrar la app.
 */
export function UpdateBanner({ state }: { state: UpdateState | null }) {
  const [hidden, setHidden] = useState(false)
  const [restarting, setRestarting] = useState(false)
  const ready = state?.kind === 'ready' && !hidden
  return (
    <AnimatePresence>
      {ready && (
        <motion.div
          className="update-banner glass"
          role="status"
          initial={{ opacity: 0, y: 30, scale: 0.95 }}
          animate={{ opacity: 1, y: 0, scale: 1 }}
          exit={{ opacity: 0, y: 16, transition: { duration: 0.18 } }}
          transition={spring.bouncy}
        >
          <span className="update-icon" aria-hidden="true"><ArrowDownToLine size={18} /></span>
          <span className="update-text">
            <strong className="t-headline">Hay una versión nueva</strong>
            <span className="t-footnote secondary">
              {state.kind === 'ready' ? `QuéJugamos ${state.version} · se instala al reiniciar` : ''}
            </span>
          </span>
          <Button variant="plain" onClick={() => setHidden(true)}>Después</Button>
          <Button
            variant="primary"
            icon={<RotateCw />}
            disabled={restarting}
            onClick={() => {
              setRestarting(true)
              void api().installUpdate()
            }}
          >
            Reiniciar
          </Button>
        </motion.div>
      )}
    </AnimatePresence>
  )
}
