import { Compass, MonitorCog, WifiOff, X } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import type { Favorites } from '@shared/api'
import { Button } from '../components/Button'
import { FavoriteGames } from '../components/Favorites'
import { FeedbackCard } from '../components/FeedbackCard'
import { PageHeader } from '../components/PageHeader'
import { RecFilters } from '../components/recs/RecFilters'
import { OpenInSteam } from '../components/recs/OpenInSteam'
import { CardsSkeleton, RecResults } from '../components/recs/RecResults'
import { BATCH, DEFAULT_FILTERS, FIRST_BATCH, MAX_LIMIT, toRequest, type FilterState } from '../components/recs/filters'
import { SteamSetup, steamAccount } from '../components/SteamSetup'
import { useToast } from '../components/Toast'
import { api, errorMessage } from '../lib/api'
import { useSession } from '../lib/session'
import { useResource } from '../lib/useResource'

/** El primer nombre para saludar, si es corto y legible (los nombres de Steam pueden ser cualquier cosa). */
export function firstName(displayName: string | undefined): string | null {
  const word = displayName?.trim().split(/\s+/)[0] ?? ''
  return /^[\p{L}\p{N}_.-]{2,14}$/u.test(word) ? word : null
}

/** Si el usuario cerró la invitación a usar su PC, no se vuelve a mostrar (sigue en "Mi PC"). */
const PC_PROMPT_KEY = 'qj.pcPromptHidden'

export function Recommendations() {
  const { me, pc, askForPc } = useSession()
  const [pcPromptHidden, setPcPromptHidden] = useState(() => localStorage.getItem(PC_PROMPT_KEY) === '1')
  const toast = useToast()
  const [filters, setFilters] = useState<FilterState>(DEFAULT_FILTERS)
  const [loadingMore, setLoadingMore] = useState(false)
  const limit = useRef(FIRST_BATCH)
  /** Cuántos se pidieron para lo que se ve ahora (mientras llega la tanda siguiente, limit ya es más grande). */
  const shownLimit = useRef(FIRST_BATCH)

  // La primera biblioteca tarda segundos: se espera para no mostrar juegos genéricos y cambiarlos enseguida.
  const steam = steamAccount(me)
  const [longQueue, setLongQueue] = useState(false)
  const hold = steam?.profileVisibility === 'UNKNOWN' && !longQueue

  const fav = useResource(() => api().favorites(), [steam?.lastSyncedAt, steam?.profileVisibility], !hold)
  const [savedFavorites, setSavedFavorites] = useState<Favorites | null>(null)
  const favorites = savedFavorites ?? (fav.state.status === 'ready' ? fav.state.data : null)

  const { state, reload } = useResource(
    () => api().recommendations(toRequest(filters), limit.current),
    // Al cargar o cambiar la PC se vuelve a pedir: así aparecen las insignias de "corre en tu PC".
    [filters.mode, filters.freeOnly, filters.budget, filters.runsOnly, filters.styles.join(','), filters.ownership, pc?.updatedAt, steam?.lastSyncedAt, savedFavorites],
    // Se espera a saber si hay PC cargada, para no pedir dos veces al abrir la app.
    pc !== undefined && !hold
  )
  // Si llega la biblioteca de Steam, vale lo que diga el servidor.
  useEffect(() => setSavedFavorites(null), [steam?.lastSyncedAt, steam?.profileVisibility])
  const items = state.status === 'ready' ? state.data.items : []
  // Si el backend devolvió menos de lo pedido, no hay más con estos filtros.
  const exhausted = items.length < shownLimit.current || shownLimit.current >= MAX_LIMIT


  /** Al cambiar un filtro se vuelve a la primera tanda (antes del render que dispara el pedido nuevo). */
  function changeFilters(f: FilterState) {
    limit.current = FIRST_BATCH
    shownLimit.current = FIRST_BATCH
    setFilters(f)
  }

  async function loadMore() {
    setLoadingMore(true)
    const previous = limit.current
    limit.current = Math.min(previous + BATCH, MAX_LIMIT)
    const r = await reload(true)
    if (r?.ok) shownLimit.current = limit.current
    setLoadingMore(false)
    if (r && !r.ok) {
      limit.current = previous
      if (r.error.kind !== 'unauthenticated') toast(errorMessage(r.error))
    }
  }

  return (
    <>
      <PageHeader
        title="¿Qué jugamos hoy?"
        heading={
          <>
            ¿Qué <span className="t-accent">jugamos</span> hoy{firstName(me?.displayName) ? `, ${firstName(me?.displayName)}` : ''}?
          </>
        }
        subtitle={`Juegos que no probaste y van con lo que ${favorites?.needed ? 'te gusta' : 'más jugás'}.`}
      />

      <div className="page-body">
        <SteamSetup onLongQueue={setLongQueue} />
        {favorites && (
          <FavoriteGames
            favorites={favorites}
            meanwhile={steam?.profileVisibility === 'PRIVATE'}
            onSaved={(saved) => {
              limit.current = FIRST_BATCH
              shownLimit.current = FIRST_BATCH
              setSavedFavorites(saved)
            }}
          />
        )}
        <FeedbackCard />

        <RecFilters value={filters} onChange={changeFilters} runsOnlyLabel={pc ? 'Solo lo que corre' : undefined} />

        {pc === null && !pcPromptHidden && (
          <div className="pc-prompt glass" role="note">
            <span className="pc-prompt-icon" aria-hidden="true"><MonitorCog size={22} /></span>
            <span className="pc-prompt-text">
              <strong className="t-headline">¿Corre en tu PC?</strong>
              <span className="t-callout secondary"> Si nos dejás ver tu placa, procesador y memoria, te lo avisamos en cada juego.</span>
            </span>
            <button type="button" className="btn btn-secondary btn-md" onClick={() => askForPc?.()}>Usar mi PC</button>
            <button
              type="button"
              className="icon-btn"
              aria-label="No mostrar más"
              onClick={() => {
                localStorage.setItem(PC_PROMPT_KEY, '1')
                setPcPromptHidden(true)
              }}
            >
              <X size={16} aria-hidden="true" />
            </button>
          </div>
        )}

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
            <h2 className="t-title-3">Hoy no hay nada así</h2>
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
            detailAction={(item) => <OpenInSteam recommendationId={state.data.id} item={item} />}
          />
        )}
      </div>
    </>
  )
}
