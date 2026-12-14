import { AnimatePresence, motion } from 'motion/react'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { spring } from '../lib/motion'

interface Props {
  title: string
  /** Segunda línea del título, en itálica dorada ("tres que van con vos."). */
  accent?: string
  /** Volanta: la línea chica arriba del título ("Domingo 14 · Cartelera"). */
  kicker?: ReactNode
  subtitle?: ReactNode
  actions?: ReactNode
}

/**
 * Encabezado como en las apps de Apple: un título grande que se va con el scroll y, cuando desaparece,
 * una barra translúcida arriba con el título chico (y las acciones). Así el contenido nunca pasa por debajo
 * de un título "flotando" sin fondo.
 */
export function PageHeader({ title, accent, kicker, subtitle, actions }: Props) {
  const titleRef = useRef<HTMLHeadingElement>(null)
  const [compact, setCompact] = useState(false)

  useEffect(() => {
    const el = titleRef.current
    if (!el || typeof IntersectionObserver === 'undefined') return
    const root = el.closest('.content')
    // El título cuenta como oculto cuando queda debajo de la barra (52 px).
    const io = new IntersectionObserver(([entry]) => setCompact(!entry!.isIntersecting), {
      root,
      rootMargin: '-52px 0px 0px 0px',
      threshold: 0
    })
    io.observe(el)
    return () => io.disconnect()
  }, [])

  return (
    <>
      <div className={`nav-bar drag ${compact ? 'is-compact' : ''}`}>
        <div className="nav-bar-inner">
          <AnimatePresence>
            {compact && (
              <motion.span
                key="title"
                className="nav-title t-headline"
                initial={{ opacity: 0, y: 8 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: 4, transition: { duration: 0.12 } }}
                transition={spring.snappy}
                aria-hidden="true"
              >
                {title.replace(/[,:]$/, '')}
              </motion.span>
            )}
          </AnimatePresence>
          <AnimatePresence>
            {compact && actions && (
              <motion.div
                key="actions"
                className="nav-actions"
                initial={{ opacity: 0, scale: 0.94 }}
                animate={{ opacity: 1, scale: 1 }}
                exit={{ opacity: 0, transition: { duration: 0.12 } }}
                transition={spring.snappy}
              >
                {actions}
              </motion.div>
            )}
          </AnimatePresence>
        </div>
      </div>
      <header className="page-header">
        <div className="page-header-text">
          {kicker && <span className="t-kicker">{kicker}</span>}
          <h1 ref={titleRef} className="t-large-title">
            {title}
            {accent && (
              <>
                <br />
                <span className="t-accent">{accent}</span>
              </>
            )}
          </h1>
          {subtitle && <p className="t-body secondary tabular">{subtitle}</p>}
        </div>
        {/* Con la barra compacta visible, las acciones viven arriba: esta copia queda inerte (ni foco ni lector de pantalla). */}
        {actions && (
          <div className={`page-header-actions ${compact ? 'is-hidden' : ''}`} inert={compact} aria-hidden={compact || undefined}>
            {actions}
          </div>
        )}
      </header>
    </>
  )
}
