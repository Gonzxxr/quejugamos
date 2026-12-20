import { motion } from 'motion/react'
import { EyeOff, Inbox, RefreshCw, WifiOff } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import type { LibraryItem } from '@shared/api'
import { Button } from '../components/Button'
import { Cover } from '../components/Cover'
import { PageHeader } from '../components/PageHeader'
import { useToast } from '../components/Toast'
import { api, errorMessage } from '../lib/api'
import { formatCount, formatPlaytime, formatWait } from '../lib/format'
import { spring, stagger } from '../lib/motion'
import { useSession } from '../lib/session'
import { useResource } from '../lib/useResource'

type Sync = { kind: 'idle' } | { kind: 'requesting' } | { kind: 'running' } | { kind: 'cooldown'; until: number }

/** Después de encolar, el worker tarda unos segundos: se recarga la biblioteca en estos momentos. */
const REFRESH_AFTER_SYNC_MS = [4_000, 10_000, 20_000]

export function Library() {
  const { me, refreshMe } = useSession()
  const toast = useToast()
  const { state, reload } = useResource(() => api().library())
  const [sync, setSync] = useState<Sync>({ kind: 'idle' })
  const timers = useRef<ReturnType<typeof setTimeout>[]>([])

  useEffect(() => () => timers.current.forEach(clearTimeout), [])

  const games = state.status === 'ready' ? state.data : []
  const recent = useMemo(() => games.filter((g) => g.playtime2WeeksMinutes > 0).slice(0, 4), [games])
  const totalMinutes = useMemo(() => games.reduce((m, g) => m + g.playtimeMinutes, 0), [games])
  const isPrivate = me?.accounts.some((a) => a.provider === 'STEAM' && a.profileVisibility === 'PRIVATE') ?? false

  async function requestSync() {
    setSync({ kind: 'requesting' })
    const r = await api().syncLibrary()
    if (r.ok) {
      setSync({ kind: 'running' })
      timers.current.forEach(clearTimeout)
      timers.current = REFRESH_AFTER_SYNC_MS.map((ms, i) =>
        setTimeout(() => {
          void reload(true)
          void refreshMe?.()
          if (i === REFRESH_AFTER_SYNC_MS.length - 1) setSync({ kind: 'idle' })
        }, ms)
      )
    } else if (r.error.kind === 'rate_limited') {
      setSync({ kind: 'cooldown', until: Date.now() + r.error.retryAfterSeconds * 1000 })
    } else {
      setSync({ kind: 'idle' })
      toast(errorMessage(r.error))
    }
  }

  return (
    <>
      <PageHeader
        kicker="Steam"
        title="Tu biblioteca"
        heading={
          <>
            Tu <span className="t-accent">biblioteca</span>
          </>
        }
        subtitle={
          state.status === 'ready' && games.length > 0
            ? `${formatCount(games.length)} ${games.length === 1 ? 'juego' : 'juegos'} · ${formatPlaytime(totalMinutes)} jugadas`
            : 'Lo que ya tenés'
        }
        actions={<SyncButton sync={sync} onSync={() => void requestSync()} />}
      />

      <div className="page-body">
        {state.status === 'loading' && <GridSkeleton />}

        {state.status === 'error' && state.error.kind !== 'unauthenticated' && (
          <div className="notice glass">
            <span className="notice-icon"><WifiOff size={26} aria-hidden="true" /></span>
            <h2 className="t-title-3">No pudimos cargar tu biblioteca</h2>
            <p className="secondary t-callout">{errorMessage(state.error)}</p>
            <Button variant="primary" onClick={() => void reload()}>Reintentar</Button>
          </div>
        )}

        {state.status === 'ready' && games.length === 0 && (
          <div className="notice glass">
            <span className="notice-icon">{isPrivate ? <EyeOff size={26} aria-hidden="true" /> : <Inbox size={26} aria-hidden="true" />}</span>
            <h2 className="t-title-3">{isPrivate ? 'Tu perfil de Steam es privado' : 'Todavía no hay juegos'}</h2>
            <p className="secondary t-callout">
              {isPrivate
                ? 'En Steam, andá a Perfil → Editar perfil → Privacidad y poné "Detalles del juego" en Público. Después sincronizá.'
                : 'Sincronizá para traer tu biblioteca de Steam. Tarda unos segundos.'}
            </p>
          </div>
        )}

        {state.status === 'ready' && games.length > 0 && (
          <>
            {isPrivate && (
              <div className="notice glass" role="status">
                <span className="notice-icon"><EyeOff size={26} aria-hidden="true" /></span>
                <h2 className="t-title-3">Tu perfil de Steam es privado</h2>
                <p className="secondary t-callout">
                  Esto es lo último que pudimos ver. Para actualizarlo, en Steam andá a Perfil → Editar perfil → Privacidad
                  y poné "Detalles del juego" en Público. Después sincronizá.
                </p>
              </div>
            )}
            {recent.length > 0 && (
              <section className="shelf" aria-labelledby="recent-title">
                <h2 id="recent-title" className="t-title-2 shelf-title">Jugado hace poco</h2>
                <div className="recent-row">
                  {recent.map((g, i) => (
                    <motion.article
                      key={g.gameId}
                      className="recent-card"
                      initial={{ opacity: 0, y: 16 }}
                      animate={{ opacity: 1, y: 0 }}
                      transition={stagger(i, 0.06)}
                      whileHover={{ y: -4, transition: spring.snappy }}
                    >
                      <Cover url={g.coverUrl} name={g.name} className="recent-cover" />
                      <div className="recent-meta">
                        <h3 className="t-headline">{g.name}</h3>
                        <p className="t-subhead secondary tabular">{formatPlaytime(g.playtime2WeeksMinutes)} en las últimas dos semanas</p>
                      </div>
                    </motion.article>
                  ))}
                </div>
              </section>
            )}

            <section className="shelf" aria-labelledby="all-title">
              <h2 id="all-title" className="t-title-2 shelf-title">Todos tus juegos</h2>
              <ul className="game-grid">
                {games.map((g, i) => (
                  <GameTile key={g.gameId} game={g} index={i} />
                ))}
              </ul>
            </section>
          </>
        )}
      </div>
    </>
  )
}

function GameTile({ game, index }: { game: LibraryItem; index: number }) {
  return (
    <motion.li
      className="game-tile"
      initial={{ opacity: 0, y: 14, scale: 0.98 }}
      animate={{ opacity: 1, y: 0, scale: 1 }}
      transition={stagger(index, 0.03, 0.4)}
      whileHover={{ y: -3, scale: 1.015, transition: spring.snappy }}
    >
      <Cover url={game.coverUrl} name={game.name} className="tile-cover" />
      <div className="tile-meta">
        <span className="t-callout tile-name" title={game.name}>{game.name}</span>
        <span className="t-footnote secondary tabular">{formatPlaytime(game.playtimeMinutes)}</span>
      </div>
    </motion.li>
  )
}

function SyncButton({ sync, onSync }: { sync: Sync; onSync: () => void }) {
  const [, tick] = useState(0)
  useEffect(() => {
    if (sync.kind !== 'cooldown') return
    const t = setInterval(() => tick((n) => n + 1), 30_000)
    return () => clearInterval(t)
  }, [sync.kind])

  const busy = sync.kind === 'requesting' || sync.kind === 'running'
  const waiting = sync.kind === 'cooldown' && sync.until > Date.now()
  const label = busy
    ? 'Sincronizando…'
    : waiting
      ? `Disponible en ${formatWait((sync.until - Date.now()) / 1000)}`
      : 'Sincronizar'

  return (
    <Button
      variant="secondary"
      onClick={onSync}
      disabled={busy || waiting}
      icon={
        <motion.span
          style={{ display: 'inline-flex' }}
          animate={busy ? { rotate: 360 } : { rotate: 0 }}
          transition={busy ? { repeat: Infinity, duration: 1, ease: 'linear' } : spring.snappy}
        >
          <RefreshCw />
        </motion.span>
      }
      title={waiting ? 'Se puede sincronizar una vez cada 6 horas' : undefined}
    >
      {label}
    </Button>
  )
}

function GridSkeleton() {
  return (
    <ul className="game-grid" aria-label="Cargando biblioteca" aria-busy="true">
      {Array.from({ length: 12 }, (_, i) => (
        <li key={i} className="game-tile">
          <div className="cover tile-cover skeleton" />
          <div className="tile-meta">
            <span className="skeleton skeleton-line" style={{ width: '70%' }} />
            <span className="skeleton skeleton-line" style={{ width: '30%' }} />
          </div>
        </li>
      ))}
    </ul>
  )
}
