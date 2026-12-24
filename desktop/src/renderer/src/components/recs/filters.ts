import type { Mode, Ownership, RecommendationFilters, StyleOption } from '@shared/api'

export const MODES: { value: Mode; label: string }[] = [
  { value: 'ANY', label: 'Cualquiera' },
  { value: 'COOP', label: 'Cooperativo' },
  { value: 'PVP', label: 'Competitivo' }
]

/** En una sala, tres opciones; solo, "Ya los tengo" (que es lo mismo que "los tenemos todos"). */
export const OWNERSHIPS_GROUP: { value: Ownership; label: string }[] = [
  { value: 'NEW', label: 'Nuevos' },
  { value: 'ALL_OWN', label: 'Lo tenemos todos' },
  { value: 'SOME_OWN', label: 'Alguno lo tiene' }
]
export const OWNERSHIPS_SOLO: { value: Ownership; label: string }[] = [
  { value: 'NEW', label: 'Nuevos' },
  { value: 'ALL_OWN', label: 'Ya los tengo' }
]

export const BUDGETS = [
  { value: 'none', label: 'Sin límite', pesos: null },
  { value: '10000', label: '$ 10.000', pesos: 10_000 },
  { value: '25000', label: '$ 25.000', pesos: 25_000 },
  { value: '50000', label: '$ 50.000', pesos: 50_000 }
] as const
export type Budget = (typeof BUDGETS)[number]['value']

/** Primera tanda: las 3 principales y 12 más en la lista. "Ver más" suma de a 15 hasta el tope del backend. */
export const FIRST_BATCH = 15
export const BATCH = 15
export const MAX_LIMIT = 48
export const FEATURED = 3

export interface FilterState {
  mode: Mode
  freeOnly: boolean
  budget: Budget
  /** Sacar lo que no corre (por defecto se muestra con aviso, D-17). */
  runsOnly: boolean
  /** Estilos elegidos (roguelike, granja...); vacío = cualquiera. */
  styles: string[]
  /** Juegos nuevos o de las bibliotecas (D-23). */
  ownership: Ownership
}

export const DEFAULT_FILTERS: FilterState = { mode: 'ANY', freeOnly: false, budget: 'none', runsOnly: false, styles: [], ownership: 'NEW' }

export function toRequest(f: FilterState): RecommendationFilters {
  const req: RecommendationFilters = { mode: f.mode, freeOnly: f.freeOnly, maxPriceArs: BUDGETS.find((b) => b.value === f.budget)!.pesos }
  if (f.runsOnly) req.runsOnly = true
  if (f.styles.length > 0) req.styles = f.styles
  if (f.ownership !== 'NEW') req.ownership = f.ownership
  return req
}

/** Al revés de `toRequest`: los filtros que llegan de la sala (D-47). */
export function fromRequest(r: RecommendationFilters): FilterState {
  return {
    mode: r.mode,
    freeOnly: r.freeOnly,
    budget: BUDGETS.find((b) => b.pesos === (r.maxPriceArs ?? null))?.value ?? 'none',
    runsOnly: r.runsOnly ?? false,
    styles: r.styles ?? [],
    ownership: r.ownership ?? 'NEW'
  }
}

/** Qué cambió, para contárselo a la sala: "eligió Roguelike". Si cambió más de una cosa, lo resume. */
export function describeChange(before: FilterState, after: FilterState, styles: StyleOption[]): string {
  const label = <T extends string>(options: readonly { value: T; label: string }[], v: T) => options.find((o) => o.value === v)!.label
  const style = (id: string) => styles.find((s) => s.id === id)?.label ?? 'un estilo'
  const changes: string[] = []
  if (before.mode !== after.mode) changes.push(after.mode === 'ANY' ? 'eligió cualquier modo' : `eligió ${label(MODES, after.mode)}`)
  if (before.ownership !== after.ownership) changes.push(`eligió ${label(OWNERSHIPS_GROUP, after.ownership)}`)
  if (before.budget !== after.budget) changes.push(after.budget === 'none' ? 'sacó el límite de precio' : `puso hasta ${label(BUDGETS, after.budget)}`)
  if (before.freeOnly !== after.freeOnly) changes.push(after.freeOnly ? 'eligió solo gratis' : 'sacó solo gratis')
  if (before.runsOnly !== after.runsOnly) changes.push(after.runsOnly ? 'eligió solo lo que corre' : 'sacó solo lo que corre')
  for (const id of after.styles) if (!before.styles.includes(id)) changes.push(`eligió ${style(id)}`)
  for (const id of before.styles) if (!after.styles.includes(id)) changes.push(`sacó ${style(id)}`)
  return changes.length === 1 ? changes[0]! : 'cambió los filtros'
}
