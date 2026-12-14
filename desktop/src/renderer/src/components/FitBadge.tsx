import { CircleAlert, CircleCheck, CircleX } from 'lucide-react'
import type { Fit, PlayerFit } from '@shared/api'

const ORDER: Record<Fit, number> = { RUNS: 0, TIGHT: 1, NO: 2 }

/** El peor veredicto entre los integrantes con la PC cargada; null si nadie la cargó o no se saben los requisitos. */
export function worstFit(fits: PlayerFit[]): Fit | null {
  if (fits.length === 0) return null
  return fits.reduce((w, f) => (ORDER[f.fit] > ORDER[w] ? f.fit : w), 'RUNS' as Fit)
}

const LABELS: Record<'solo' | 'group', Record<Fit, string>> = {
  solo: { RUNS: 'Corre en tu PC', TIGHT: 'Puede andar justo', NO: 'Tu PC no llega' },
  group: { RUNS: 'Corre en sus PCs', TIGHT: 'Justo en alguna PC', NO: 'No corre en alguna PC' }
}

/** Insignia de hardware (D-17): verde corre, naranja justo, rojo no llega. Lo que no llega se muestra igual. */
export function FitBadge({ fits, audience, compact = false }: { fits: PlayerFit[]; audience: 'solo' | 'group'; compact?: boolean }) {
  const fit = worstFit(fits)
  if (!fit) return null
  const Icon = fit === 'RUNS' ? CircleCheck : fit === 'TIGHT' ? CircleAlert : CircleX
  const label = LABELS[audience][fit]
  return (
    <span className={`fit-badge is-${fit.toLowerCase()} ${compact ? 'is-compact' : ''} t-footnote`} title={label}>
      <Icon size={13} aria-hidden="true" />
      {compact ? <span className="visually-hidden">{label}</span> : label}
    </span>
  )
}
