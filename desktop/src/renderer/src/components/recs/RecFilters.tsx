import { motion } from 'motion/react'
import { useEffect, useState } from 'react'
import type { StyleOption } from '@shared/api'
import { api } from '../../lib/api'
import { spring } from '../../lib/motion'
import { SegmentedControl } from '../SegmentedControl'
import { Switch } from '../Switch'
import { BUDGETS, MODES, OWNERSHIPS_GROUP, OWNERSHIPS_SOLO, type FilterState } from './filters'

/** Los estilos se piden una vez por sesión (el backend es la fuente: nombres y lista). */
let stylesOnce: Promise<StyleOption[]> | null = null
export function loadStyles(): Promise<StyleOption[]> {
  stylesOnce ??= api()
    .styles()
    .then((r) => (r.ok ? r.data : []))
    .catch(() => [])
  return stylesOnce
}

/** Para los tests: olvidar la lista cacheada. */
export function resetStylesCache() {
  stylesOnce = null
}

/**
 * Filtros de "Vos" y de la sala, en pastillas: modo, de dónde salen los juegos (nuevos o de la biblioteca),
 * presupuesto, solo gratis y estilos (los estilos se prenden y apagan; varios = cualquiera de ellos).
 */
export function RecFilters({
  value,
  onChange,
  group = false,
  runsOnlyLabel
}: {
  value: FilterState
  onChange: (f: FilterState) => void
  /** En una sala hay una opción más: "Alguno lo tiene". */
  group?: boolean
  /** Si hay PCs cargadas, el interruptor para sacar lo que no corre ("Solo lo que corre"). */
  runsOnlyLabel?: string
}) {
  const [styles, setStyles] = useState<StyleOption[]>([])
  useEffect(() => {
    let alive = true
    void loadStyles().then((s) => alive && setStyles(s))
    return () => {
      alive = false
    }
  }, [])

  function toggleStyle(id: string) {
    const on = value.styles.includes(id)
    onChange({ ...value, styles: on ? value.styles.filter((s) => s !== id) : [...value.styles, id] })
  }

  return (
    <div className="filters" role="group" aria-label="Filtros">
      <div className="filters-row">
        <div className="filter-group">
          <span className="filters-label t-footnote">Modo</span>
          <SegmentedControl label="Modo de juego" options={MODES} value={value.mode} onChange={(mode) => onChange({ ...value, mode })} />
        </div>
        <div className="filter-group">
          <span className="filters-label t-footnote">Juegos</span>
          <SegmentedControl
            label="De dónde salen los juegos"
            options={group ? OWNERSHIPS_GROUP : OWNERSHIPS_SOLO}
            value={value.ownership}
            onChange={(ownership) => onChange({ ...value, ownership })}
          />
        </div>
        {/* Si ya lo tienen todos, nadie compra nada: ni el presupuesto ni "solo gratis" cuentan. */}
        <div
          className={`filter-group filter-budget ${value.freeOnly || value.ownership === 'ALL_OWN' ? 'is-muted' : ''}`}
          aria-disabled={value.freeOnly || value.ownership === 'ALL_OWN'}
        >
          <span className="filters-label t-footnote">Hasta</span>
          <SegmentedControl
            label="Presupuesto máximo"
            options={BUDGETS.map(({ value: v, label }) => ({ value: v, label }))}
            value={value.budget}
            onChange={(budget) => onChange({ ...value, budget })}
          />
        </div>
        <div className="filter-group">
          <Switch label="Solo gratis" checked={value.freeOnly} onChange={(freeOnly) => onChange({ ...value, freeOnly })} />
          {runsOnlyLabel && (
            <Switch label={runsOnlyLabel} checked={value.runsOnly} onChange={(runsOnly) => onChange({ ...value, runsOnly })} />
          )}
        </div>
      </div>
      {styles.length > 0 && (
        <div className="filters-row styles-row">
          <span className="filters-label t-footnote">Estilo</span>
          <ul className="style-chips" aria-label="Estilos">
            {styles.map((s) => {
              const on = value.styles.includes(s.id)
              return (
                <li key={s.id}>
                  <motion.button
                    type="button"
                    className={`style-chip ${on ? 'is-on' : ''}`}
                    aria-pressed={on}
                    onClick={() => toggleStyle(s.id)}
                    whileTap={{ scale: 0.94 }}
                    transition={spring.snappy}
                  >
                    {s.label}
                  </motion.button>
                </li>
              )
            })}
          </ul>
          {value.styles.length > 0 && (
            <button type="button" className="btn btn-plain btn-md" onClick={() => onChange({ ...value, styles: [] })}>
              Limpiar
            </button>
          )}
        </div>
      )}
    </div>
  )
}
