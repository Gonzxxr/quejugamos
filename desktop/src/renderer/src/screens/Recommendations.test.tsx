import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { SessionContext } from '../lib/session'
import { installApi, ME, ok, rec, result } from '../test/fakeApi'
import { Recommendations } from './Recommendations'

function renderRecs(onApiError = vi.fn()) {
  return render(
    <SessionContext.Provider value={{ me: ME, onApiError, setBackdrop: vi.fn() }}>
      <Recommendations />
    </SessionContext.Provider>
  )
}

describe('Para vos', () => {
  it('muestra tres juegos con precio en pesos y dólares y los motivos sin repetir el precio', async () => {
    installApi()
    renderRecs()

    const list = await screen.findByRole('list', { name: 'Recomendaciones' })
    const cards = within(list).getAllByRole('button')
    expect(cards).toHaveLength(3)
    const first = cards[0]!
    expect(within(first).getByText('Brotato')).toBeInTheDocument()
    expect(within(first).getByText('$ 16.000')).toBeInTheDocument()
    expect(within(first).getByText('US$ 7,99')).toBeInTheDocument()
    expect(within(first).getByText('Parecido a Vampire Survivors (47 horas)')).toBeInTheDocument()
    expect(within(first).queryByText(/con impuestos/)).not.toBeInTheDocument()
  })

  it('un juego gratis dice Gratis', async () => {
    installApi({
      recommendations: vi.fn().mockResolvedValue(ok(result([rec(1, 'Gratis PvP', { price: { free: true, usdCents: null, discountPercent: null, ars: null }, reasons: ['Gratis', 'PvP online'] })])))
    })
    renderRecs()

    const card = await screen.findByRole('button', { name: /Gratis PvP/ })
    expect(within(card).getAllByText('Gratis')).toHaveLength(1)
  })

  it('los filtros piden de nuevo con modo, solo gratis y presupuesto', async () => {
    const api = installApi()
    renderRecs()
    await screen.findByText('Brotato')

    await userEvent.click(screen.getByRole('radio', { name: 'Cooperativo' }))
    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'COOP', freeOnly: false, maxPriceArs: null }))

    await userEvent.click(screen.getByRole('radio', { name: '$ 25.000' }))
    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'COOP', freeOnly: false, maxPriceArs: 25000 }))

    await userEvent.click(screen.getByRole('switch', { name: 'Solo gratis' }))
    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'COOP', freeOnly: true, maxPriceArs: 25000 }))
  })

  it('sin resultados muestra la explicación del backend', async () => {
    installApi({ recommendations: vi.fn().mockResolvedValue(ok(result([], 'No hay juegos nuevos que entren en ese presupuesto.'))) })
    renderRecs()

    expect(await screen.findByText('Nada con estos filtros')).toBeInTheDocument()
    expect(screen.getByText('No hay juegos nuevos que entren en ese presupuesto.')).toBeInTheDocument()
  })

  it('abrir una tarjeta muestra todos los motivos y los tags; Escape la cierra', async () => {
    installApi()
    renderRecs()

    await userEvent.click(await screen.findByRole('button', { name: /Brotato/ }))

    const dialog = await screen.findByRole('dialog', { name: 'Brotato' })
    expect(within(dialog).getByText('Cooperativo online')).toBeInTheDocument()
    expect(within(dialog).getByText('Roguelike')).toBeInTheDocument()
    await userEvent.keyboard('{Escape}')
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('una sesión vencida se le avisa a la app', async () => {
    installApi({ recommendations: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'unauthenticated' } }) })
    const onApiError = vi.fn()
    renderRecs(onApiError)

    await waitFor(() => expect(onApiError).toHaveBeenCalledWith({ kind: 'unauthenticated' }))
  })
})
