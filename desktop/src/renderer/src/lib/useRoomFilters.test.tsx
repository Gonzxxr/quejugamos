import { act, renderHook, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { RecommendationFilters, SharedFilters } from '@shared/api'
import { DEFAULT_FILTERS, describeChange, fromRequest, toRequest } from '../components/recs/filters'
import { resetStylesCache } from '../components/recs/RecFilters'
import { installApi, ok, room } from '../test/fakeApi'
import { useRoomFilters } from './useRoomFilters'

const shared = (version: number, over: Partial<RecommendationFilters> = {}, changedById = 2, changedBy = 'Juan'): SharedFilters => ({
  version, changedById, changedBy, values: { mode: 'ANY', freeOnly: false, maxPriceArs: null, ...over }
})
const start = (onError = vi.fn()) => renderHook(() => useRoomFilters(room(), 1, onError)).result

beforeEach(() => resetStylesCache())

describe('Filtros de la sala', () => {
  it('lo que cambia otro se aplica y se cuenta quién fue', async () => {
    installApi()
    const r = start()

    act(() => r.current.receive(shared(1, { styles: ['ROGUELIKE'] })))

    expect(r.current.filters.styles).toEqual(['ROGUELIKE'])
    await waitFor(() => expect(r.current.note).toMatchObject({ who: 'Juan', what: 'eligió Roguelike' }))
  })

  it('varios toques míos se ven al instante y se mandan juntos', async () => {
    const api = installApi({ setRoomFilters: vi.fn().mockResolvedValue(ok(room({ filters: shared(1, { mode: 'COOP', freeOnly: true }, 1) }))) })
    const r = start()

    act(() => r.current.change({ ...DEFAULT_FILTERS, mode: 'COOP' }))
    act(() => r.current.change({ ...DEFAULT_FILTERS, mode: 'COOP', freeOnly: true }))
    expect(r.current.filters.freeOnly).toBe(true)

    await waitFor(() => expect(api.setRoomFilters).toHaveBeenCalledTimes(1))
    expect(api.setRoomFilters).toHaveBeenCalledWith(7, { mode: 'COOP', freeOnly: true, maxPriceArs: null })
    expect(r.current.note).toBeNull()
  })

  it('no pisa lo que estoy tocando ni vuelve atrás con una respuesta vieja', async () => {
    installApi({ setRoomFilters: vi.fn().mockResolvedValue(ok(room({ filters: shared(5, { mode: 'COOP' }, 1) }))) })
    const r = start()

    act(() => r.current.change({ ...DEFAULT_FILTERS, mode: 'COOP' }))
    act(() => r.current.receive(shared(4, { mode: 'PVP' })))
    expect(r.current.filters.mode).toBe('COOP')

    await act(() => r.current.flush())
    act(() => r.current.receive(shared(4, { mode: 'PVP' })))
    expect(r.current.filters.mode).toBe('COOP')
    act(() => r.current.receive(shared(6, { mode: 'PVP' })))
    expect(r.current.filters.mode).toBe('PVP')
  })

  it('si no se pudo mandar, vuelve a lo que tiene la sala', async () => {
    const onError = vi.fn()
    installApi({ setRoomFilters: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'offline' } }) })
    const r = start(onError)
    act(() => r.current.receive(shared(3, { mode: 'PVP' })))

    act(() => r.current.change({ ...DEFAULT_FILTERS, mode: 'COOP' }))
    await act(() => r.current.flush())
    act(() => r.current.receive(shared(3, { mode: 'PVP' })))

    expect(onError).toHaveBeenCalledWith({ kind: 'offline' })
    expect(r.current.filters.mode).toBe('PVP')
  })

  it('los filtros van y vuelven iguales, y el cambio se cuenta con palabras', () => {
    const f = { ...DEFAULT_FILTERS, mode: 'PVP' as const, budget: '25000' as const, styles: ['HORROR'], ownership: 'SOME_OWN' as const, runsOnly: true }
    expect(fromRequest(toRequest(f))).toEqual(f)
    expect(describeChange(DEFAULT_FILTERS, { ...DEFAULT_FILTERS, budget: '10000' }, [])).toBe('puso hasta $ 10.000')
    expect(describeChange(DEFAULT_FILTERS, { ...DEFAULT_FILTERS, freeOnly: true }, [])).toBe('eligió solo gratis')
    expect(describeChange(DEFAULT_FILTERS, f, [])).toBe('cambió los filtros')
  })
})
