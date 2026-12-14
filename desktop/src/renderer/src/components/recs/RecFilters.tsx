import { SegmentedControl } from '../SegmentedControl'
import { Switch } from '../Switch'
import { BUDGETS, MODES, type FilterState } from './filters'

/** Barra de filtros de "Para vos" y de la sala: modo, solo gratis y presupuesto por persona. */
export function RecFilters({
  value,
  onChange,
  runsOnlyLabel
}: {
  value: FilterState
  onChange: (f: FilterState) => void
  /** Si hay PCs cargadas, el interruptor para sacar lo que no corre ("Solo lo que corre"). */
  runsOnlyLabel?: string
}) {
  return (
    <div className="filter-bar glass" role="group" aria-label="Filtros">
      <SegmentedControl label="Modo de juego" options={MODES} value={value.mode} onChange={(mode) => onChange({ ...value, mode })} />
      <span className="filter-divider" aria-hidden="true" />
      <Switch label="Solo gratis" checked={value.freeOnly} onChange={(freeOnly) => onChange({ ...value, freeOnly })} />
      <div className={`filter-budget ${value.freeOnly ? 'is-muted' : ''}`} aria-disabled={value.freeOnly}>
        <span className="t-callout secondary">Hasta</span>
        <SegmentedControl
          label="Presupuesto máximo"
          options={BUDGETS.map(({ value: v, label }) => ({ value: v, label }))}
          value={value.budget}
          onChange={(budget) => onChange({ ...value, budget })}
        />
      </div>
      {runsOnlyLabel && (
        <div className="filter-runs">
          <Switch label={runsOnlyLabel} checked={value.runsOnly} onChange={(runsOnly) => onChange({ ...value, runsOnly })} />
        </div>
      )}
    </div>
  )
}
