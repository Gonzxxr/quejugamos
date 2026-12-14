import { describe, expect, it } from 'vitest'
import { recommendationQuery } from './app'

describe('recommendationQuery', () => {
  it('sin filtros no manda nada', () => {
    expect(recommendationQuery({ mode: 'ANY', freeOnly: false, maxPriceArs: null })).toBe('')
  })

  it('manda modo, solo gratis y presupuesto', () => {
    expect(recommendationQuery({ mode: 'COOP', freeOnly: true, maxPriceArs: 20000 })).toBe('?mode=COOP&freeOnly=true&maxPriceArs=20000')
  })

  it('ignora lo que no tiene sentido en vez de mandarlo', () => {
    const weird = { mode: 'DROP TABLE' as never, freeOnly: 'si' as never, maxPriceArs: -5 }
    expect(recommendationQuery(weird)).toBe('')
    expect(recommendationQuery({ mode: 'PVP', freeOnly: false, maxPriceArs: 1.5 })).toBe('?mode=PVP')
    expect(recommendationQuery(null)).toBe('')
  })
})
