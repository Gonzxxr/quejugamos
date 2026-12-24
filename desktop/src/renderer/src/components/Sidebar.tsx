import { motion } from 'motion/react'
import type { Me } from '@shared/api'
import { spring } from '../lib/motion'
import { Avatar } from './Avatar'

export type Route = 'for-you' | 'group' | 'library' | 'pc' | 'metrics'

/** El riel de la izquierda: palabras cortas, sin íconos (dirección Club, D-24). */
const ITEMS: { route: Route; label: string }[] = [
  { route: 'for-you', label: 'Vos' },
  { route: 'group', label: 'Grupo' },
  { route: 'library', label: 'Juegos' },
  { route: 'pc', label: 'PC' }
]

interface Props {
  me: Me
  route: Route
  onNavigate: (r: Route) => void
  /** Abre "Tu cuenta" (cerrar sesión, borrar la cuenta). */
  onAccount: () => void
  /** Versión de la app, para cuando alguien reporte un problema. */
  version?: string
}

export function Sidebar({ me, route, onNavigate, onAccount, version }: Props) {
  const items = me.admin ? [...ITEMS, { route: 'metrics' as Route, label: 'Métricas' }] : ITEMS
  return (
    <nav className="sidebar" aria-label="Secciones">
      <div className="sidebar-top drag">
        <span className="mark" role="img" aria-label="QuéJugamos">¿?</span>
      </div>
      <ul className="sidebar-list">
        {items.map(({ route: r, label }) => {
          const active = r === route
          return (
            <li key={r}>
              <button
                type="button"
                className={`sidebar-item ${active ? 'is-active' : ''}`}
                aria-current={active ? 'page' : undefined}
                onClick={() => onNavigate(r)}
              >
                {active && <motion.span layoutId="sidebar-active" className="sidebar-active" transition={spring.snappy} />}
                <span>{label}</span>
              </button>
            </li>
          )
        })}
      </ul>
      <div className="sidebar-user">
        <button type="button" className="sidebar-account" onClick={onAccount} aria-label="Tu cuenta" title={`Tu cuenta · ${me.displayName}`}>
          <Avatar name={me.displayName} url={me.avatarUrl} size={38} />
        </button>
        <div className="sidebar-user-text">
          <span className="visually-hidden">{me.displayName}</span>
          {version && <span className="t-footnote secondary">v{version}</span>}
        </div>
      </div>
    </nav>
  )
}
