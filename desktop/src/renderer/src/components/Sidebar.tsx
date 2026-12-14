import { LogOut } from 'lucide-react'
import { motion } from 'motion/react'
import type { Me } from '@shared/api'
import { spring } from '../lib/motion'
import { Avatar } from './Avatar'

export type Route = 'for-you' | 'group' | 'library' | 'pc' | 'metrics'

/** Navegación en palabras, sin íconos: como el índice de una revista (dirección Cartelera, D-21). */
const ITEMS: { route: Route; label: string }[] = [
  { route: 'for-you', label: 'Para esta noche' },
  { route: 'group', label: 'Con amigos' },
  { route: 'library', label: 'Tu biblioteca' },
  { route: 'pc', label: 'Tu PC' }
]

interface Props {
  me: Me
  route: Route
  onNavigate: (r: Route) => void
  onLogout: () => void
  /** Versión de la app, para cuando alguien reporte un problema. */
  version?: string
}

export function Sidebar({ me, route, onNavigate, onLogout, version }: Props) {
  const items = me.admin ? [...ITEMS, { route: 'metrics' as Route, label: 'Métricas' }] : ITEMS
  return (
    <nav className="sidebar" aria-label="Secciones">
      <div className="sidebar-top drag">
        <span className="wordmark">
          qué jugamos<span className="wordmark-q">?</span>
        </span>
        <span className="wordmark-tag t-footnote">elegido entre amigos</span>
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
        <Avatar name={me.displayName} url={me.avatarUrl} size={32} />
        <div className="sidebar-user-text">
          <span className="t-headline sidebar-user-name">{me.displayName}</span>
          <span className="t-footnote secondary">Steam{version ? ` · v${version}` : ''}</span>
        </div>
        <button type="button" className="icon-btn" onClick={onLogout} aria-label="Cerrar sesión" title="Cerrar sesión">
          <LogOut size={15} aria-hidden="true" />
        </button>
      </div>
    </nav>
  )
}
