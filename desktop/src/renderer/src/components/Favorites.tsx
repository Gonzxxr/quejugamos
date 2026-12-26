import { AnimatePresence, motion } from 'motion/react'
import { Check, Heart, Search, X } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { MAX_FAVORITES, MAX_SEARCH_CHARS, MIN_FAVORITES, MIN_SEARCH_CHARS, type Favorites, type GameCard } from '@shared/api'
import { api, errorMessage } from '../lib/api'
import { spring, stagger } from '../lib/motion'
import { useSession } from '../lib/session'
import { useResource } from '../lib/useResource'
import { Button } from './Button'
import { Cover } from './Cover'
import { Spinner } from './Spinner'
import { useToast } from './Toast'

/** Se espera a que deje de escribir para buscar. */
const SEARCH_DELAY_MS = 250

const hiddenKey = (userId: number | undefined) => `qj.favoritesHidden.${userId}`

interface Props {
  favorites: Favorites
  /** Con el perfil privado, la guía para abrirlo va antes: esto es "mientras tanto". */
  meanwhile: boolean
  onSaved: (saved: Favorites) => void
}

/**
 * "Elegí tres juegos que te gustan" (D-50), para quien no tiene horas en Steam. Después de elegir (o de "Ahora no")
 * queda una línea para cambiarlos. Con una biblioteca de verdad no muestra nada.
 */
export function FavoriteGames({ favorites, meanwhile, onSaved }: Props) {
  const { me } = useSession()
  const [hidden, setHidden] = useState(() => localStorage.getItem(hiddenKey(me?.id)) === '1')
  const [editing, setEditing] = useState(false)
  /** Al cerrarse el selector, el foco pasa al botón que lo vuelve a abrir. */
  const [focusRow, setFocusRow] = useState(false)
  const chosen = favorites.games.length > 0

  if (!favorites.needed && !(favorites.active && chosen)) return null
  const open = editing || (!chosen && !hidden)

  function close() {
    if (!chosen) {
      localStorage.setItem(hiddenKey(me?.id), '1')
      setHidden(true)
    }
    setEditing(false)
    setFocusRow(true)
  }

  return (
    <AnimatePresence mode="wait" initial={false}>
      {open ? (
        <motion.section
          key="picker"
          className="setup favorites"
          aria-labelledby="favorites-title"
          initial={{ opacity: 0, y: 16 }}
          animate={{ opacity: 1, y: 0 }}
          exit={{ opacity: 0, scale: 0.98, transition: { duration: 0.18 } }}
          transition={spring.smooth}
        >
          <Picker
            initial={favorites.games}
            meanwhile={meanwhile}
            onClose={close}
            onSaved={(saved) => {
              setEditing(false)
              setFocusRow(true)
              onSaved(saved)
            }}
          />
        </motion.section>
      ) : (
        <motion.section
          key="row"
          className="favorites-row"
          aria-label="Juegos que te gustan"
          initial={{ opacity: 0, y: 8 }}
          animate={{ opacity: 1, y: 0 }}
          exit={{ opacity: 0, transition: { duration: 0.12 } }}
          transition={spring.smooth}
        >
          {chosen ? (
            <span className="favorites-stack" aria-hidden="true">
              {favorites.games.slice(0, 3).map((g) => <Cover key={g.id} url={g.coverUrl} name={g.name} />)}
            </span>
          ) : (
            <span className="pc-prompt-icon" aria-hidden="true"><Heart size={20} /></span>
          )}
          <span className="favorites-row-text">
            <strong className="t-headline">{chosen ? 'Te gustan' : '¿Qué juegos te gustan?'}</strong>
            <span className="t-callout secondary">
              {chosen ? favorites.games.map((g) => g.name).join(', ') : 'Con tres alcanza para recomendarte mejor.'}
            </span>
          </span>
          <Button autoFocus={focusRow} onClick={() => setEditing(true)}>{chosen ? 'Cambiar' : 'Elegir'}</Button>
        </motion.section>
      )}
    </AnimatePresence>
  )
}

interface PickerProps {
  initial: GameCard[]
  meanwhile: boolean
  onClose: () => void
  onSaved: (saved: Favorites) => void
}

function Picker({ initial, meanwhile, onClose, onSaved }: PickerProps) {
  const { onApiError } = useSession()
  const toast = useToast()
  const [picked, setPicked] = useState<GameCard[]>(initial)
  const [query, setQuery] = useState('')
  const [saving, setSaving] = useState(false)
  const suggestions = useResource(() => api().gameSuggestions())
  const search = useSearch(query)

  const full = picked.length >= MAX_FAVORITES
  const missing = MIN_FAVORITES - picked.length
  const editing = initial.length > 0

  function toggle(game: GameCard) {
    setPicked((now) =>
      now.some((g) => g.id === game.id) ? now.filter((g) => g.id !== game.id) : now.length < MAX_FAVORITES ? [...now, game] : now
    )
  }

  async function save() {
    setSaving(true)
    const r = await api().saveFavorites(picked.map((g) => g.id))
    setSaving(false)
    if (r.ok) {
      toast('¡Listo! Ya buscamos con lo que te gusta.', 'success')
      return onSaved(r.data)
    }
    onApiError(r.error)
    if (r.error.kind !== 'unauthenticated') toast(errorMessage(r.error))
  }

  const retry = () => void suggestions.reload()
  return (
    <>
      <div className="favorites-head">
        <div>
          <h2 id="favorites-title" className="t-title-2">
            {editing ? 'Los juegos que te gustan' : meanwhile ? 'Mientras tanto, elegí tres juegos que te gustan' : 'Elegí tres juegos que te gustan'}
          </h2>
          <p className="t-body secondary">
            Buscamos otros parecidos. No hace falta que los tengas en Steam.
          </p>
        </div>
        <label className="favorites-search">
          {search.status === 'searching' ? <Spinner size={16} /> : <Search size={17} aria-hidden="true" />}
          <input
            className="t-callout"
            type="text"
            placeholder="Buscar otro juego"
            aria-label="Buscar un juego"
            value={query}
            maxLength={MAX_SEARCH_CHARS}
            autoComplete="off"
            spellCheck={false}
            onChange={(e) => setQuery(e.target.value)}
            onKeyDown={(e) => e.key === 'Escape' && setQuery('')}
          />
          {query && (
            <button type="button" className="icon-btn" aria-label="Borrar la búsqueda" onClick={() => setQuery('')}>
              <X size={15} aria-hidden="true" />
            </button>
          )}
        </label>
      </div>

      <div className="favorites-body">
        {search.status === 'idle' ? (
          suggestions.state.status === 'ready' ? (
            <Grid label="Juegos conocidos" games={suggestions.state.data} picked={picked} full={full} disabled={saving} onToggle={toggle} />
          ) : suggestions.state.status === 'loading' ? (
            <ul className="favorites-grid" aria-label="Cargando juegos" aria-busy="true">
              {Array.from({ length: 24 }, (_, i) => (
                <li key={i}><div className="cover skeleton" /></li>
              ))}
            </ul>
          ) : (
            <div className="favorites-empty">
              <p className="t-callout secondary" role="alert">{errorMessage(suggestions.state.error)}</p>
              <Button onClick={retry}>Reintentar</Button>
            </div>
          )
        ) : search.status === 'error' ? (
          <div className="favorites-empty"><p className="t-callout secondary" role="alert">{search.message}</p></div>
        ) : search.games.length > 0 ? (
          <Grid label="Resultados" games={search.games} picked={picked} full={full} disabled={saving} onToggle={toggle} />
        ) : search.status === 'done' ? (
          <div className="favorites-empty">
            <p className="t-callout secondary" role="status">No encontramos «{query.trim()}». Probá con el nombre en inglés o con otro juego.</p>
          </div>
        ) : (
          <div className="favorites-empty" />
        )}
      </div>

      {/* Debajo de la guía de perfil privado taparía las tapas antes de que se vean: queda fija recién al elegir. */}
      <div className={`favorites-bar ${meanwhile && picked.length === 0 ? '' : 'is-sticky'}`}>
        <ul className="favorites-picked" aria-label="Elegidos">
          <AnimatePresence initial={false} mode="popLayout">
            {picked.map((g) => (
              <motion.li
                key={g.id}
                layout
                initial={{ opacity: 0, scale: 0.6 }}
                animate={{ opacity: 1, scale: 1 }}
                exit={{ opacity: 0, scale: 0.6, transition: { duration: 0.12 } }}
                transition={spring.bouncy}
              >
                <button type="button" aria-label={`Sacar ${g.name}`} title={`Sacar ${g.name}`} disabled={saving} onClick={() => toggle(g)}>
                  <Cover url={g.coverUrl} name={g.name} />
                  <span className="favorites-remove" aria-hidden="true"><X size={14} strokeWidth={3} /></span>
                </button>
              </motion.li>
            ))}
            {Array.from({ length: Math.max(0, missing) }, (_, i) => (
              <motion.li key={`hueco-${i}`} layout className="favorites-slot" aria-hidden="true" exit={{ opacity: 0, transition: { duration: 0 } }} transition={spring.smooth} />
            ))}
          </AnimatePresence>
        </ul>
        <p className="t-callout secondary favorites-count" role="status">
          {missing > 0
            ? `${missing === 1 ? 'Falta' : 'Faltan'} ${missing}`
            : full
              ? `${MAX_FAVORITES} es el máximo`
              : 'Podés sumar más'}
        </p>
        <div className="favorites-actions">
          <Button variant="plain" size="lg" disabled={saving} onClick={onClose}>{editing ? 'Cancelar' : 'Ahora no'}</Button>
          <Button variant="primary" size="lg" disabled={missing > 0 || saving} icon={saving ? <Spinner size={16} /> : undefined} onClick={() => void save()}>
            Listo
          </Button>
        </div>
      </div>
    </>
  )
}

interface GridProps {
  label: string
  games: GameCard[]
  picked: GameCard[]
  full: boolean
  disabled: boolean
  onToggle: (game: GameCard) => void
}

function Grid({ label, games, picked, full, disabled, onToggle }: GridProps) {
  return (
    <ul className="favorites-grid" aria-label={label}>
      {games.map((g, i) => {
        const on = picked.some((p) => p.id === g.id)
        return (
          <motion.li key={g.id} initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} transition={stagger(i, 0.015, 0.3)}>
            <motion.button
              type="button"
              className="favorites-tile"
              aria-pressed={on}
              aria-label={g.name}
              title={g.name}
              disabled={disabled || (full && !on)}
              whileTap={{ scale: 0.95 }}
              transition={spring.snappy}
              onClick={() => onToggle(g)}
            >
              <Cover url={g.coverUrl} name={g.name} />
              <AnimatePresence>
                {on && (
                  <motion.span
                    className="favorites-check"
                    aria-hidden="true"
                    initial={{ scale: 0 }}
                    animate={{ scale: 1 }}
                    exit={{ scale: 0, transition: { duration: 0.12 } }}
                    transition={spring.bouncy}
                  >
                    <Check size={16} strokeWidth={3.5} />
                  </motion.span>
                )}
              </AnimatePresence>
              <span className="favorites-name t-footnote">{g.name}</span>
            </motion.button>
          </motion.li>
        )
      })}
    </ul>
  )
}

type SearchState =
  | { status: 'idle' }
  /** `games`: lo de la búsqueda anterior queda a la vista mientras llega la nueva. */
  | { status: 'searching' | 'done'; games: GameCard[] }
  | { status: 'error'; message: string }

function useSearch(query: string): SearchState {
  const { onApiError } = useSession()
  const [state, setState] = useState<SearchState>({ status: 'idle' })
  const seq = useRef(0)
  const q = query.trim()

  useEffect(() => {
    // Lo que llegue de una búsqueda anterior ya no vale.
    const mine = ++seq.current
    if (q.length < MIN_SEARCH_CHARS) return setState({ status: 'idle' })
    setState((s) => ({ status: 'searching', games: 'games' in s ? s.games : [] }))
    const t = setTimeout(async () => {
      const r = await api().searchGames(q)
      if (mine !== seq.current) return
      if (r.ok) return setState({ status: 'done', games: r.data })
      onApiError(r.error)
      setState({ status: 'error', message: errorMessage(r.error) })
    }, SEARCH_DELAY_MS)
    return () => clearTimeout(t)
  }, [q, onApiError])

  return state
}
