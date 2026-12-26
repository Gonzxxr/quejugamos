import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { GameCard } from '@shared/api'
import { SessionContext } from '../lib/session'
import { Recommendations } from '../screens/Recommendations'
import { installApi, ME, ok, type FakeApi } from '../test/fakeApi'
import { ToastProvider } from './Toast'

const card = (id: number, name = `Juego ${id}`): GameCard => ({ id, name, coverUrl: null })
const KNOWN = Array.from({ length: 12 }, (_, i) => card(i + 1))
const EMPTY = { needed: true, active: true, games: [] as GameCard[] }

function open(over: Partial<FakeApi> = {}, me = ME) {
  const api = installApi({
    favorites: vi.fn().mockResolvedValue(ok(EMPTY)),
    gameSuggestions: vi.fn().mockResolvedValue(ok(KNOWN)),
    ...over
  })
  const view = render(
    <SessionContext.Provider value={{ me, onApiError, pc: null }}>
      <ToastProvider>
        <Recommendations />
      </ToastProvider>
    </SessionContext.Provider>
  )
  return { api, ...view }
}
const onApiError = vi.fn()

const tile = (id: number) => screen.findByRole('button', { name: `Juego ${id}`, pressed: false })
const done = () => screen.getByRole('button', { name: 'Listo' })

describe('Elegir juegos que te gustan (D-50)', () => {
  beforeEach(() => localStorage.clear())

  it('con tres se puede guardar, vuelve a pedir recomendaciones y queda para cambiarlo', async () => {
    const { api } = open()
    await userEvent.click(await tile(1))
    await userEvent.click(await tile(2))
    expect(screen.getByText('Falta 1')).toBeInTheDocument()
    expect(done()).toBeDisabled()
    await userEvent.click(await tile(5))
    const before = api.recommendations.mock.calls.length

    await userEvent.click(done())

    expect(api.saveFavorites).toHaveBeenCalledWith([1, 2, 5])
    expect(await screen.findByText('Juego 1, Juego 2, Juego 5')).toBeInTheDocument()
    await waitFor(() => expect(api.recommendations.mock.calls.length).toBe(before + 1))
    expect(screen.getByRole('button', { name: 'Cambiar' })).toHaveFocus()
  })

  it('tocar de nuevo lo saca, en la grilla o en la bandeja', async () => {
    open()
    await userEvent.click(await tile(1))
    await userEvent.click(await tile(2))
    await userEvent.click(screen.getByRole('button', { name: 'Juego 1', pressed: true }))
    await userEvent.click(screen.getByRole('button', { name: 'Sacar Juego 2' }))

    expect(screen.getByText('Faltan 3')).toBeInTheDocument()
  })

  it('hasta diez: los demás quedan apagados', async () => {
    open()
    for (let i = 1; i <= 10; i++) await userEvent.click(await tile(i))

    expect(screen.getByText('10 es el máximo')).toBeInTheDocument()
    expect(await tile(11)).toBeDisabled()
    expect(done()).toBeEnabled()
  })

  it('busca al dejar de escribir y lo elegido no se pierde al borrar la búsqueda', async () => {
    const { api } = open({ searchGames: vi.fn().mockResolvedValue(ok([card(99, 'Celeste')])) })
    const box = await screen.findByRole('textbox', { name: 'Buscar un juego' })
    await userEvent.type(box, 'celeste')
    await userEvent.click(await screen.findByRole('button', { name: 'Celeste' }))
    expect(api.searchGames).toHaveBeenCalledTimes(1)
    expect(api.searchGames).toHaveBeenCalledWith('celeste')

    await userEvent.click(screen.getByRole('button', { name: 'Borrar la búsqueda' }))

    expect(await tile(1)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Sacar Celeste' })).toBeInTheDocument()
  })

  it('una búsqueda vieja que llega tarde no pisa a la nueva', async () => {
    let late!: (v: unknown) => void
    const searchGames = vi.fn((q: string) => (q === 'ha' ? new Promise((r) => (late = r)) : Promise.resolve(ok([card(2, 'Hades')]))))
    open({ searchGames })
    const box = await screen.findByRole('textbox', { name: 'Buscar un juego' })
    await userEvent.type(box, 'ha')
    await waitFor(() => expect(searchGames).toHaveBeenCalledWith('ha'))
    await userEvent.type(box, 'des')
    await screen.findByRole('button', { name: 'Hades' })

    late(ok([card(3, 'Halo')]))
    await new Promise((r) => setTimeout(r, 30))

    expect(screen.getByRole('button', { name: 'Hades' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Halo' })).not.toBeInTheDocument()
  })

  it('si no hay resultados o falla la búsqueda, lo dice', async () => {
    const searchGames = vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValue({ ok: false, error: { kind: 'offline' } })
    open({ searchGames })
    const box = await screen.findByRole('textbox', { name: 'Buscar un juego' })
    await userEvent.type(box, 'zzz')
    expect(await screen.findByText(/No encontramos «zzz»/)).toBeInTheDocument()
    await userEvent.type(box, 'z')
    expect(await screen.findByRole('alert')).toHaveTextContent(/No pudimos conectar/)
  })

  it('si falla al guardar avisa y no se pierde lo elegido', async () => {
    open({ saveFavorites: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'offline' } }) })
    for (const i of [1, 2, 3]) await userEvent.click(await tile(i))

    await userEvent.click(done())

    expect(await screen.findByText(/No pudimos conectar/)).toBeInTheDocument()
    expect(within(screen.getByRole('list', { name: 'Elegidos' })).getAllByRole('button')).toHaveLength(3)
    expect(done()).toBeEnabled()
  })

  it('"Ahora no" lo guarda en una línea, también la próxima vez, y se puede volver a abrir', async () => {
    const first = open()
    await userEvent.click(await screen.findByRole('button', { name: 'Ahora no' }))
    expect(await screen.findByText('¿Qué juegos te gustan?')).toBeInTheDocument()
    expect(first.api.saveFavorites).not.toHaveBeenCalled()
    first.unmount()

    open()
    await userEvent.click(await screen.findByRole('button', { name: 'Elegir' }))
    expect(await screen.findByRole('heading', { name: 'Elegí tres juegos que te gustan' })).toBeInTheDocument()
  })

  it('"Ahora no" de una cuenta no vale para otra en la misma PC', async () => {
    const first = open()
    await userEvent.click(await screen.findByRole('button', { name: 'Ahora no' }))
    first.unmount()

    open({}, { ...ME, id: 2 })
    expect(await screen.findByRole('heading', { name: 'Elegí tres juegos que te gustan' })).toBeInTheDocument()
  })

  it('cancelar un cambio deja la lista como estaba', async () => {
    const { api } = open({ favorites: vi.fn().mockResolvedValue(ok({ ...EMPTY, games: [card(1), card(2), card(3)] })) })
    await userEvent.click(await screen.findByRole('button', { name: 'Cambiar' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Sacar Juego 1' }))
    await userEvent.click(screen.getByRole('button', { name: 'Cancelar' }))

    expect(await screen.findByText('Juego 1, Juego 2, Juego 3')).toBeInTheDocument()
    expect(api.saveFavorites).not.toHaveBeenCalled()
  })

  it.each([
    ['con horas en Steam', { needed: false, active: true, games: [] }],
    ['cuando ya no cuentan', { needed: false, active: false, games: [card(1), card(2), card(3)] }]
  ])('no aparece %s', async (_when, favorites) => {
    open({ favorites: vi.fn().mockResolvedValue(ok(favorites)) })
    await screen.findByText('Brotato')
    expect(screen.queryByText(/que te gustan|Te gustan/)).not.toBeInTheDocument()
  })

  it('con un servidor que todavía no lo tiene, la pantalla sigue como siempre', async () => {
    open({ favorites: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'http', status: 404, message: '' } }) })
    expect(await screen.findByText('Brotato')).toBeInTheDocument()
    expect(screen.queryByText(/que te gustan/)).not.toBeInTheDocument()
  })
})
