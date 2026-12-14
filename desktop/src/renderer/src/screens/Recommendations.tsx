import { Compass, WifiOff } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Button } from '../components/Button'
import { PageHeader } from '../components/PageHeader'
import { RecFilters } from '../components/recs/RecFilters'
import { CardsSkeleton, RecResults } from '../components/recs/RecResults'
import { BATCH, DEFAULT_FILTERS, FIRST_BATCH, MAX_LIMIT, toRequest, type FilterState } from '../components/recs/filters'
import { useToast } from '../components/Toast'
import { api, errorMessage } from '../lib/api'
import { useSession } from '../lib/session'
import { useResource } from '../lib/useResource'

export function Recommendations() {
  const { setBackdrop } = useSession()
  const toast = useToast()
  const [filters, setFilters] = useState<FilterState>(DEFAULT_FILTERS)
  const [loadingMore, setLoadingMore] = useState(false)
  const limit = useRef(FIRST_BATCH)

  const { state, reload } = useResource(
    () => api().recommendations(toRequest(filters), limit.current),
    [filters.mode, filters.freeOnly, filters.budget]
  )
  const items = state.status === 'ready' ? state.data.items : []
  // Si el backend devolvió menos de lo pedido, no hay más con estos filtros.
  const exhausted = items.length < limit.current || limit.current >= MAX_LIMIT

  useEffect(() => {
    if (state.status === 'ready') setBackdrop(items[0]?.coverUrl ?? null)
  }, [state, items, setBackdrop])

  /** Al cambiar un filtro se vuelve a la primera tanda (antes del render que dispara el pedido nuevo). */
  function changeFilters(f: FilterState) {
    limit.current = FIRST_BATCH
    setFilters(f)
  }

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
    <>
      <PageHeader title="Para vos" subtitle="Tres juegos nuevos que encajan con lo que jugás, y más abajo, otros para explorar." />

      <div className="page-body">
        <RecFilters value={filters} onChange={changeFilters} />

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
            <p className="secondary t-callout">{state.data.message ?? 'Probá con otro modo o un presupuesto más alto.'}</p>
          </div>
        )}

        {state.status === 'ready' && items.length > 0 && (
          <RecResults
            result={state.data}
            audience="solo"
            exhausted={exhausted}
            loadingMore={loadingMore}
            onLoadMore={() => void loadMore()}
          />
        )}
      </div>
    </>
  )
}
