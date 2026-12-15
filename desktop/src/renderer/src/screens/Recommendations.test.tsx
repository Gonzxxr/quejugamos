import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { SessionContext } from '../lib/session'
import { installApi, ME, ok, rec, result } from '../test/fakeApi'
import { Recommendations } from './Recommendations'

function many(n: number) {
  return Array.from({ length: n }, (_, i) => rec(100 + i, `Juego ${i + 1}`))
}

function renderRecs(onApiError = vi.fn()) {
  return render(
    <SessionContext.Provider value={{ me: ME, onApiError, pc: null }}>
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
    expect(within(first).getByText('Parecido a Vampire Survivors (47 horas).')).toBeInTheDocument()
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
    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'COOP', freeOnly: false, maxPriceArs: null }, 15))

    await userEvent.click(screen.getByRole('radio', { name: '$ 25.000' }))
    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'COOP', freeOnly: false, maxPriceArs: 25000 }, 15))

    await userEvent.click(screen.getByRole('switch', { name: 'Solo gratis' }))
    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'COOP', freeOnly: true, maxPriceArs: 25000 }, 15))
  })

  it('las 3 primeras van destacadas y el resto en la lista "Más para vos"', async () => {
    installApi({ recommendations: vi.fn().mockResolvedValue(ok(result(many(15)))) })
    renderRecs()

    const featured = await screen.findByRole('list', { name: 'Recomendaciones' })
    expect(within(featured).getAllByRole('button')).toHaveLength(3)
    const more = screen.getByRole('list', { name: 'Más recomendaciones' })
    expect(within(more).getAllByRole('button')).toHaveLength(12)
    expect(within(more).getAllByRole('button')[0]).toHaveTextContent('Juego 4')
    expect(screen.getByText('12 juegos')).toBeInTheDocument()
  })

  it('"Ver más" pide la tanda siguiente sin perder lo que ya se ve', async () => {
    const api = installApi({
      recommendations: vi.fn().mockResolvedValueOnce(ok(result(many(15)))).mockResolvedValue(ok(result(many(30))))
    })
    renderRecs()
    await screen.findByText('Juego 15')

    await userEvent.click(screen.getByRole('button', { name: 'Ver más' }))

    expect(await screen.findByText('Juego 30')).toBeInTheDocument()
    expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'ANY', freeOnly: false, maxPriceArs: null }, 30)
    expect(api.recommendations).toHaveBeenCalledTimes(2)
  })

  it('mientras busca la tanda siguiente no dice que no hay más (antes parpadeaba)', async () => {
    let answer!: (v: unknown) => void
    installApi({
      recommendations: vi.fn()
        .mockResolvedValueOnce(ok(result(many(15))))
        .mockImplementationOnce(() => new Promise((r) => (answer = r)))
    })
    renderRecs()
    await screen.findByText('Juego 15')

    await userEvent.click(screen.getByRole('button', { name: 'Ver más' }))

    expect(await screen.findByRole('button', { name: 'Buscando…' })).toBeInTheDocument()
    expect(screen.queryByText('No hay más juegos nuevos con estos filtros.')).not.toBeInTheDocument()
    answer(ok(result(many(30))))
    expect(await screen.findByText('Juego 30')).toBeInTheDocument()
  })

  it('si el backend devuelve menos de lo pedido, no ofrece más', async () => {
    installApi({ recommendations: vi.fn().mockResolvedValue(ok(result(many(9)))) })
    renderRecs()

    expect(await screen.findByText('No hay más juegos nuevos con estos filtros.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Ver más' })).not.toBeInTheDocument()
  })

  it('al cambiar un filtro vuelve a la primera tanda', async () => {
    const api = installApi({ recommendations: vi.fn().mockResolvedValue(ok(result(many(15)))) })
    renderRecs()
    await screen.findByText('Juego 15')
    await userEvent.click(screen.getByRole('button', { name: 'Ver más' }))
    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith(expect.anything(), 30))

    await userEvent.click(screen.getByRole('radio', { name: 'Competitivo' }))

    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'PVP', freeOnly: false, maxPriceArs: null }, 15))
  })

  it('los estilos se prenden y apagan y viajan en el pedido', async () => {
    const api = installApi()
    renderRecs()
    await screen.findByRole('list', { name: 'Recomendaciones' })

    await userEvent.click(await screen.findByRole('button', { name: 'Roguelike' }))
    await userEvent.click(screen.getByRole('button', { name: 'Terror' }))
    expect(screen.getByRole('button', { name: 'Roguelike' })).toHaveAttribute('aria-pressed', 'true')
    await waitFor(() =>
      expect(api.recommendations).toHaveBeenLastCalledWith(
        { mode: 'ANY', freeOnly: false, maxPriceArs: null, styles: ['ROGUELIKE', 'HORROR'] },
        15
      )
    )

    await userEvent.click(screen.getByRole('button', { name: 'Limpiar' }))
    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'ANY', freeOnly: false, maxPriceArs: null }, 15))
  })

  it('la ficha de un juego de la lista se abre con todo y se cierra aunque no corra ninguna animación', async () => {
    installApi({ recommendations: vi.fn().mockResolvedValue(ok(result(many(15)))) })
    renderRecs()

    await userEvent.click(await screen.findByRole('button', { name: 'Juego 9: ver por qué' }))
    const sheet = screen.getByRole('dialog')
    expect(within(sheet).getByRole('heading', { name: 'Juego 9' })).toBeVisible()
    expect(within(sheet).getByText(/Por qué te lo recomendamos/)).toBeVisible()

    await userEvent.click(within(sheet).getByRole('button', { name: 'Cerrar' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    // Sin animationend (como con la ventana tapada) la capa se va igual por el plazo de respaldo.
    await waitFor(() => expect(document.querySelector('.detail-layer')).toBeNull())

    // Y se puede abrir otro enseguida.
    await userEvent.click(screen.getByRole('button', { name: 'Juego 12: ver por qué' }))
    expect(within(screen.getByRole('dialog')).getByRole('heading', { name: 'Juego 12' })).toBeVisible()
  })

  it('"Ya los tengo" pide juegos de tu biblioteca y vuelve a "Nuevos"', async () => {
    const api = installApi()
    renderRecs()
    await screen.findByRole('list', { name: 'Recomendaciones' })
    // Solo hay dos opciones: sin "Alguno lo tiene", que es de las salas.
    expect(screen.queryByRole('radio', { name: 'Alguno lo tiene' })).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('radio', { name: 'Ya los tengo' }))
    await waitFor(() =>
      expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'ANY', freeOnly: false, maxPriceArs: null, ownership: 'ALL_OWN' }, 15)
    )

    await userEvent.click(screen.getByRole('radio', { name: 'Nuevos' }))
    await waitFor(() => expect(api.recommendations).toHaveBeenLastCalledWith({ mode: 'ANY', freeOnly: false, maxPriceArs: null }, 15))
  })

  it('sin resultados muestra la explicación del backend', async () => {
    installApi({ recommendations: vi.fn().mockResolvedValue(ok(result([], 'No hay juegos nuevos que entren en ese presupuesto.'))) })
    renderRecs()

    expect(await screen.findByText('Esta noche no hay nada así')).toBeInTheDocument()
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
