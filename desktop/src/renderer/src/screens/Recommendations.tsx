import { AnimatePresence, LayoutGroup, motion, useIsPresent } from 'motion/react'
import { Check, ChevronDown, ChevronRight, Compass, Tag, Users, WifiOff, X } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import type { Mode, RecommendationFilters, RecommendationItem } from '@shared/api'
import { Button } from '../components/Button'
import { Cover } from '../components/Cover'
import { PageHeader } from '../components/PageHeader'
import { SegmentedControl } from '../components/SegmentedControl'
import { Spinner } from '../components/Spinner'
import { Switch } from '../components/Switch'
import { useToast } from '../components/Toast'
import { api, errorMessage } from '../lib/api'
import { formatArs, formatUsd } from '../lib/format'
import { spring, stagger } from '../lib/motion'
import { useSession } from '../lib/session'
import { useResource } from '../lib/useResource'

const MODES: { value: Mode; label: string }[] = [
  { value: 'ANY', label: 'Cualquiera' },
  { value: 'COOP', label: 'Cooperativo' },
  { value: 'PVP', label: 'PvP' }
]

const BUDGETS = [
  { value: 'none', label: 'Sin límite', pesos: null },
  { value: '10000', label: '$ 10.000', pesos: 10_000 },
  { value: '25000', label: '$ 25.000', pesos: 25_000 },
  { value: '50000', label: '$ 50.000', pesos: 50_000 }
] as const
type Budget = (typeof BUDGETS)[number]['value']

/** Primera tanda: las 3 principales y 12 más en la lista. "Ver más" suma de a 15 hasta el tope del backend. */
const FIRST_BATCH = 15
const BATCH = 15
const MAX_LIMIT = 48
const FEATURED = 3

export function Recommendations() {
  const { setBackdrop } = useSession()
  const toast = useToast()
  const [mode, setMode] = useState<Mode>('ANY')
  const [freeOnly, setFreeOnly] = useState(false)
  const [budget, setBudget] = useState<Budget>('none')
  const [open, setOpen] = useState<RecommendationItem | null>(null)
  const [loadingMore, setLoadingMore] = useState(false)
  const limit = useRef(FIRST_BATCH)

  const filters: RecommendationFilters = {
    mode,
    freeOnly,
    maxPriceArs: BUDGETS.find((b) => b.value === budget)!.pesos
  }
  // Al cambiar un filtro se vuelve a la primera tanda (antes del render que dispara el pedido nuevo).
  const withReset =
    <T,>(set: (v: T) => void) =>
    (v: T) => {
      limit.current = FIRST_BATCH
      set(v)
    }
  const { state, reload } = useResource(() => api().recommendations(filters, limit.current), [mode, freeOnly, budget])

  const items = state.status === 'ready' ? state.data.items : []
  const featured = items.slice(0, FEATURED)
  const more = items.slice(FEATURED)
  // Si el backend devolvió menos de lo pedido, no hay más con estos filtros.
  const exhausted = items.length < limit.current || limit.current >= MAX_LIMIT

  useEffect(() => {
    if (state.status === 'ready') setBackdrop(items[0]?.coverUrl ?? null)
  }, [state, items, setBackdrop])

  useEffect(() => {
    if (!open) return
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(null)
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open])

  async function loadMore() {
    setLoadingMore(true)
    const previous = limit.current
    limit.current = Math.min(previous + BATCH, MAX_LIMIT)
    const r = await reload(true)
    setLoadingMore(false)
    if (r && !r.ok) {
      limit.current = previous
      if (r.error.kind !== 'unauthenticated') toast(errorMessage(r.error))
    }
  }

  return (
    <LayoutGroup>
      <PageHeader title="Para vos" subtitle="Tres juegos nuevos que encajan con lo que jugás, y más abajo, otros para explorar." />

      <div className="page-body">
        <div className="filter-bar glass" role="group" aria-label="Filtros">
          <SegmentedControl label="Modo de juego" options={MODES} value={mode} onChange={withReset(setMode)} />
          <span className="filter-divider" aria-hidden="true" />
          <Switch label="Solo gratis" checked={freeOnly} onChange={withReset(setFreeOnly)} />
          <div className={`filter-budget ${freeOnly ? 'is-muted' : ''}`} aria-disabled={freeOnly}>
            <span className="t-callout secondary">Hasta</span>
            <SegmentedControl
              label="Presupuesto máximo"
              options={BUDGETS.map(({ value, label }) => ({ value, label }))}
              value={budget}
              onChange={withReset(setBudget)}
            />
          </div>
        </div>

        {state.status === 'loading' && <CardsSkeleton />}

        {state.status === 'error' && state.error.kind !== 'unauthenticated' && (
          <div className="notice glass">
            <span className="notice-icon"><WifiOff size={26} aria-hidden="true" /></span>
            <h2 className="t-title-3">No pudimos traer recomendaciones</h2>
            <p className="secondary t-callout">{errorMessage(state.error)}</p>
            <Button variant="primary" onClick={() => void reload()}>Reintentar</Button>
          </div>
        )}

        {state.status === 'ready' && items.length === 0 && (
          <div className="notice glass">
            <span className="notice-icon"><Compass size={26} aria-hidden="true" /></span>
            <h2 className="t-title-3">Nada con estos filtros</h2>
            <p className="secondary t-callout">
              {state.data.message ?? 'Probá con otro modo o un presupuesto más alto.'}
            </p>
          </div>
        )}

        {state.status === 'ready' && items.length > 0 && (
          <>
            <ol className="rec-grid" aria-label="Recomendaciones">
              {featured.map((item, i) => (
                <RecommendationCard key={item.gameId} item={item} rank={i + 1} index={i} onOpen={() => setOpen(item)} />
              ))}
            </ol>
            {state.data.message && <p className="rec-message t-callout secondary">{state.data.message}</p>}

            {more.length > 0 && (
              <section className="more" aria-labelledby="more-title">
                <div className="more-header">
                  <h2 id="more-title" className="t-title-2">Más para vos</h2>
                  <span className="t-callout secondary tabular">{more.length} juegos</span>
                </div>
                <ol className="more-list glass" aria-label="Más recomendaciones">
                  {more.map((item, i) => (
                    <MoreRow
                      key={item.gameId}
                      item={item}
                      rank={FEATURED + i + 1}
                      index={i}
                      onOpen={() => setOpen(item)}
                    />
                  ))}
                </ol>
                <div className="more-footer">
                  {exhausted ? (
                    <p className="t-callout secondary">No hay más juegos nuevos con estos filtros.</p>
                  ) : (
                    <Button
                      variant="secondary"
                      size="lg"
                      onClick={() => void loadMore()}
                      disabled={loadingMore}
                      icon={loadingMore ? <Spinner size={16} /> : <ChevronDown />}
                    >
                      {loadingMore ? 'Buscando…' : 'Ver más'}
                    </Button>
                  )}
                </div>
              </section>
            )}

            <p className="rec-fineprint t-footnote secondary">
              Precios en pesos estimados: dólar oficial más IVA (21%). Steam cobra en dólares.
            </p>
          </>
        )}
      </div>

      <AnimatePresence>{open && <Detail item={open} onClose={() => setOpen(null)} />}</AnimatePresence>
    </LayoutGroup>
  )
}

/** Fila de la lista larga: portada chica, nombre, el mejor motivo y el precio. Se abre igual que una tarjeta. */
function MoreRow({ item, rank, index, onOpen }: { item: RecommendationItem; rank: number; index: number; onOpen: () => void }) {
  const reason = visibleReasons(item)[0]
  return (
    <motion.li
      className="more-item"
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      transition={stagger(index % BATCH, 0.03, 0.35)}
    >
      <motion.button
        type="button"
        layoutId={`rec-${item.gameId}`}
        className="more-row"
        onClick={onOpen}
        whileTap={{ scale: 0.99 }}
        transition={spring.smooth}
        aria-label={`${item.name}: ver por qué`}
      >
        <span className="more-rank t-callout secondary tabular" aria-hidden="true">{rank}</span>
        <motion.div layoutId={`rec-cover-${item.gameId}`} className="more-cover-wrap" transition={spring.smooth}>
          <Cover url={item.coverUrl} name={item.name} className="more-cover" />
        </motion.div>
        <span className="more-text">
          <motion.span layoutId={`rec-title-${item.gameId}`} className="t-headline more-name" transition={spring.smooth}>
            {item.name}
          </motion.span>
          <span className="t-subhead secondary more-reason">{reason ?? item.genres.slice(0, 3).join(' · ')}</span>
        </span>
        <PricePill item={item} />
        <ChevronRight size={18} className="more-chevron" aria-hidden="true" />
      </motion.button>
    </motion.li>
  )
}

/** El precio va en su propia pastilla: se sacan de los motivos los que lo repiten. */
function visibleReasons(item: RecommendationItem): string[] {
  return item.reasons.filter((r) => r !== 'Gratis' && !r.startsWith('US$'))
}

function PricePill({ item }: { item: RecommendationItem }) {
  const p = item.price
  if (p.free) return <span className="price-pill is-free">Gratis</span>
  return (
    <span className="price-pill tabular">
      {p.ars !== null && <strong>{formatArs(p.ars)}</strong>}
      {p.usdCents !== null && <span className="price-usd">{formatUsd(p.usdCents)}</span>}
      {p.discountPercent ? <span className="price-off">-{p.discountPercent}%</span> : null}
    </span>
  )
}

function RecommendationCard({
  item,
  rank,
  index,
  onOpen
}: {
  item: RecommendationItem
  rank: number
  index: number
  onOpen: () => void
}) {
  const reasons = visibleReasons(item)
  return (
    <motion.li
      className="rec-item"
      initial={{ opacity: 0, y: 28, scale: 0.97 }}
      animate={{ opacity: 1, y: 0, scale: 1 }}
      transition={stagger(index, 0.08)}
    >
      <motion.button
        type="button"
        layoutId={`rec-${item.gameId}`}
        className="rec-card"
        onClick={onOpen}
        whileHover={{ y: -6, transition: spring.snappy }}
        whileTap={{ scale: 0.985 }}
        transition={spring.smooth}
        aria-label={`${item.name}: ver por qué`}
      >
        <motion.div layoutId={`rec-cover-${item.gameId}`} className="rec-cover-wrap" transition={spring.smooth}>
          <Cover url={item.coverUrl} name={item.name} className="rec-cover" backdrop />
          <span className="rec-rank tabular" aria-hidden="true">{rank}</span>
        </motion.div>
        <div className="rec-body">
          <motion.h2 layoutId={`rec-title-${item.gameId}`} className="t-title-3 rec-title" transition={spring.smooth}>
            {item.name}
          </motion.h2>
          <div className="rec-meta">
            <PricePill item={item} />
            {item.genres.length > 0 && <span className="t-subhead secondary">{item.genres.slice(0, 3).join(' · ')}</span>}
          </div>
          <ul className="rec-reasons">
            {reasons.slice(0, 3).map((r) => (
              <li key={r} className="t-callout">
                <Check size={15} aria-hidden="true" />
                <span>{r}</span>
              </li>
            ))}
          </ul>
          {item.ownedBy.length > 0 && (
            <p className="rec-owned t-footnote">
              <Users size={13} aria-hidden="true" />
              Ya lo tiene{item.ownedBy.length > 1 ? 'n' : ''}: {item.ownedBy.join(', ')}
            </p>
          )}
        </div>
      </motion.button>
    </motion.li>
  )
}

/** La tarjeta se expande a una hoja con todo el detalle (transición compartida, como en App Store). */
function Detail({ item, onClose }: { item: RecommendationItem; onClose: () => void }) {
  const reasons = visibleReasons(item)
  // Mientras se cierra (la tarjeta vuelve a su lugar con un resorte), la capa ya no bloquea clics ni es un diálogo.
  const present = useIsPresent()
  return (
    <div className="detail-layer" style={present ? undefined : { pointerEvents: 'none' }}>
      <motion.div
        className="detail-scrim"
        initial={{ opacity: 0 }}
        animate={{ opacity: 1 }}
        exit={{ opacity: 0 }}
        transition={{ duration: 0.25 }}
        onClick={onClose}
      />
      <motion.section
        layoutId={`rec-${item.gameId}`}
        className="detail-sheet"
        role={present ? 'dialog' : undefined}
        aria-modal={present ? 'true' : undefined}
        aria-labelledby="detail-title"
        transition={spring.smooth}
      >
        <motion.div layoutId={`rec-cover-${item.gameId}`} className="detail-cover-wrap" transition={spring.smooth}>
          <Cover url={item.coverUrl} name={item.name} className="detail-cover" />
        </motion.div>
        <button type="button" className="detail-close" onClick={onClose} aria-label="Cerrar" autoFocus>
          <X size={16} aria-hidden="true" />
        </button>
        <motion.div
          className="detail-body"
          initial={{ opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0, transition: { ...spring.smooth, delay: 0.08 } }}
          exit={{ opacity: 0, transition: { duration: 0.1 } }}
        >
          <motion.h2 layoutId={`rec-title-${item.gameId}`} id="detail-title" className="t-title-1 rec-title" transition={spring.smooth}>
            {item.name}
          </motion.h2>
          <div className="rec-meta">
            <PricePill item={item} />
            {item.genres.length > 0 && <span className="t-body secondary">{item.genres.join(' · ')}</span>}
          </div>

          <h3 className="detail-section t-headline">Por qué te lo recomendamos</h3>
          <ul className="rec-reasons is-large">
            {reasons.map((r) => (
              <li key={r} className="t-body">
                <Check size={17} aria-hidden="true" />
                <span>{r}</span>
              </li>
            ))}
          </ul>

          {item.tags.length > 0 && (
            <>
              <h3 className="detail-section t-headline">
                <Tag size={14} aria-hidden="true" /> Tags de la comunidad
              </h3>
              <ul className="chips">
                {item.tags.slice(0, 12).map((t) => (
                  <li key={t} className="chip t-subhead">{t}</li>
                ))}
              </ul>
            </>
          )}
        </motion.div>
      </motion.section>
    </div>
  )
}

function CardsSkeleton() {
  return (
    <ol className="rec-grid" aria-label="Buscando recomendaciones" aria-busy="true">
      {[0, 1, 2].map((i) => (
        <li key={i} className="rec-item">
          <div className="rec-card is-skeleton">
            <div className="rec-cover-wrap"><div className="cover rec-cover skeleton" /></div>
            <div className="rec-body">
              <span className="skeleton skeleton-line" style={{ width: '60%', height: 18 }} />
              <span className="skeleton skeleton-line" style={{ width: '40%' }} />
              <span className="skeleton skeleton-line" style={{ width: '85%', marginTop: 18 }} />
              <span className="skeleton skeleton-line" style={{ width: '75%' }} />
            </div>
          </div>
        </li>
      ))}
    </ol>
  )
}
