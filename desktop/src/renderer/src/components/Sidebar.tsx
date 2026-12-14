import { BarChart3, LibraryBig, LogOut, MonitorCog, Sparkles, Users } from 'lucide-react'
import { motion } from 'motion/react'
import type { Me } from '@shared/api'
import { spring } from '../lib/motion'
import { Avatar } from './Avatar'

export type Route = 'for-you' | 'group' | 'library' | 'pc' | 'metrics'

const ITEMS: { route: Route; label: string; icon: typeof Sparkles }[] = [
  { route: 'for-you', label: 'Para vos', icon: Sparkles },
  { route: 'group', label: 'Grupo', icon: Users },
  { route: 'library', label: 'Biblioteca', icon: LibraryBig },
  { route: 'pc', label: 'Mi PC', icon: MonitorCog }
]

interface Props {
  me: Me
  route: Route
  onNavigate: (r: Route) => void
  onLogout: () => void
  /** Versión de la app, para cuando alguien reporte un problema. */
  version?: string
}

/** Barra lateral translúcida, como la de Música o Finder. */
export function Sidebar({ me, route, onNavigate, onLogout, version }: Props) {
  return (
    <nav className="sidebar glass" aria-label="Secciones">
      <div className="sidebar-top drag">
        <span className="wordmark t-headline">QuéJugamos</span>
      </div>
      <ul className="sidebar-list">
        {[...ITEMS, ...(me.admin ? [{ route: 'metrics' as Route, label: 'Métricas', icon: BarChart3 }] : [])].map(({ route: r, label, icon: Icon }) => {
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
                <Icon size={18} aria-hidden="true" className="sidebar-icon" />
                <span>{label}</span>
              </button>
            </li>
          )
        })}
      </ul>
      <div className="sidebar-user">
        <Avatar name={me.displayName} url={me.avatarUrl} size={34} />
        <div className="sidebar-user-text">
          <span className="t-headline sidebar-user-name">{me.displayName}</span>
          <span className="t-footnote secondary">Steam{version ? ` · v${version}` : ''}</span>
        </div>
        <button type="button" className="icon-btn" onClick={onLogout} aria-label="Cerrar sesión" title="Cerrar sesión">
          <LogOut size={16} aria-hidden="true" />
        </button>
      </div>
    </nav>
  )
}
