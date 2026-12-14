import { describe, expect, it } from 'vitest'
import { formatArs, formatPlaytime, formatUsd, formatWait } from './format'

describe('formato', () => {
  it('pesos sin decimales y con punto de miles', () => {
    expect(formatArs(11395)).toBe('$ 11.395')
    expect(formatArs(1_250_000)).toBe('$ 1.250.000')
  })

  it('dólares con coma decimal', () => {
    expect(formatUsd(569)).toBe('US$ 5,69')
    expect(formatUsd(5999)).toBe('US$ 59,99')
  })

  it('horas jugadas legibles', () => {
    expect(formatPlaytime(0)).toBe('Sin jugar')
    expect(formatPlaytime(45)).toBe('45 min')
    expect(formatPlaytime(90)).toBe('1,5 h')
    expect(formatPlaytime(120)).toBe('2 h')
    expect(formatPlaytime(39300)).toBe('655 h')
    expect(formatPlaytime(90_000)).toBe('1.500 h')
  })

  it('cuánto falta para volver a sincronizar', () => {
    expect(formatWait(14400)).toBe('4 h')
    expect(formatWait(600)).toBe('10 min')
    expect(formatWait(30)).toBe('menos de un minuto')
  })
})
