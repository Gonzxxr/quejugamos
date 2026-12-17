import { describe, expect, it } from 'vitest'
import { recommendationBody, recommendationQuery } from './app'

describe('recommendationQuery', () => {
  it('sin filtros no manda nada', () => {
    expect(recommendationQuery({ mode: 'ANY', freeOnly: false, maxPriceArs: null })).toBe('')
  })

  it('manda modo, solo gratis y presupuesto', () => {
    expect(recommendationQuery({ mode: 'COOP', freeOnly: true, maxPriceArs: 20000 })).toBe('?mode=COOP&freeOnly=true&maxPriceArs=20000')
  })

  it('pide más juegos solo dentro del rango que acepta el backend', () => {
    const none = { mode: 'ANY' as const, freeOnly: false, maxPriceArs: null }
    expect(recommendationQuery(none, 15)).toBe('?limit=15')
    expect(recommendationQuery(none, 3)).toBe('')
    expect(recommendationQuery(none, 49)).toBe('')
    expect(recommendationQuery(none, 7.5)).toBe('')
    expect(recommendationQuery(none, '15')).toBe('')
  })

  it('manda de qué bibliotecas salen los juegos solo si es un valor conocido', () => {
    const f = { mode: 'ANY' as const, freeOnly: false, maxPriceArs: null }
    expect(recommendationQuery({ ...f, ownership: 'ALL_OWN' })).toBe('?ownership=ALL_OWN')
    expect(recommendationQuery({ ...f, ownership: 'SOME_OWN' })).toBe('?ownership=SOME_OWN')
    expect(recommendationQuery({ ...f, ownership: 'NEW' })).toBe('')
    expect(recommendationQuery({ ...f, ownership: 'TODO' as never })).toBe('')
    expect(recommendationBody({ ...f, ownership: 'ALL_OWN' })).toEqual({ ownership: 'ALL_OWN' })
  })

  it('manda los estilos validados', () => {
    const f = { mode: 'ANY' as const, freeOnly: false, maxPriceArs: null }
    expect(recommendationQuery({ ...f, styles: ['ROGUELIKE', 'FARMING'] })).toBe('?styles=ROGUELIKE%2CFARMING')
    expect(recommendationQuery({ ...f, styles: ['x;DROP', 'ROGUELIKE', 'ROGUELIKE'] })).toBe('?styles=ROGUELIKE')
  })

  it('manda los 20 estilos si se eligen todos (con Incrementales son 20)', () => {
    const f = { mode: 'ANY' as const, freeOnly: false, maxPriceArs: null }
    const all = Array.from({ length: 20 }, (_, i) => `STYLE_${String.fromCharCode(65 + i)}`)
    const sent = new URLSearchParams(recommendationQuery({ ...f, styles: all })).get('styles')!.split(',')
    expect(sent).toHaveLength(20)
  })

  it('ignora lo que no tiene sentido en vez de mandarlo', () => {
    const weird = { mode: 'DROP TABLE' as never, freeOnly: 'si' as never, maxPriceArs: -5 }
    expect(recommendationQuery(weird)).toBe('')
    expect(recommendationQuery({ mode: 'PVP', freeOnly: false, maxPriceArs: 1.5 })).toBe('?mode=PVP')
    expect(recommendationQuery(null)).toBe('')
  })
})

describe('RAM instalada', () => {
  it('redondea hacia arriba lo que informa el sistema: 15,5 GB visibles son 16 GB instalados', async () => {
    const { installedRamMb } = await import('./ramRound')
    expect(installedRamMb(15849 * 1048576)).toBe(16384)
    expect(installedRamMb(8 * 1024 ** 3)).toBe(8192)
    expect(installedRamMb(0)).toBeNull()
  })
})
