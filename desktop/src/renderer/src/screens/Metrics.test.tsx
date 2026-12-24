import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { OpenInSteam } from '../components/recs/OpenInSteam'
import { Sidebar } from '../components/Sidebar'
import { ToastProvider } from '../components/Toast'
import { SessionContext } from '../lib/session'
import { installApi, ME, METRICS, ok, rec } from '../test/fakeApi'
import { Metrics } from './Metrics'
import { Recommendations } from './Recommendations'

function renderMetrics() {
  return render(
    <ToastProvider>
      <SessionContext.Provider value={{ me: { ...ME, admin: true }, onApiError: vi.fn() }}>
        <Metrics />
      </SessionContext.Provider>
    </ToastProvider>
  )
}

describe('Métricas', () => {
  it('muestra el porcentaje de casos cerrados y separa abiertos, elegidos y grupos', async () => {
    installApi()
    renderMetrics()

    expect(await screen.findByText('60%')).toBeInTheDocument()
    expect(screen.getByText(/Sobre 10 casos cerrados/)).toBeInTheDocument()
    const types = screen.getByRole('list', { name: 'Por tipo' })
    expect(within(types).getByText('50%')).toBeInTheDocument()
    expect(within(types).getAllByText('100%')).toHaveLength(2)
  })

  it('sin casos cerrados no muestra un porcentaje engañoso', async () => {
    installApi({ adminMetrics: vi.fn().mockResolvedValue(ok({ ...METRICS, overall: { reached: 0, notReached: 0, pending: 2, rate: null } })) })
    renderMetrics()

    expect(await screen.findByText(/Todavía no hay casos cerrados/)).toBeInTheDocument()
    expect(screen.getAllByText('—').length).toBeGreaterThan(0)
  })

  it('¿Les gustó?: cuántos y qué parte de los que respondieron, y por qué no llegaron', async () => {
    installApi()
    renderMetrics()

    const section = await screen.findByRole('region', { name: '¿Les gustó?' })
    const liked = within(section).getByRole('list', { name: 'Los que llegaron a las 2 horas' })
    const tiles = within(liked).getAllByRole('listitem').map((t) => t.textContent)
    expect(tiles).toEqual(['Me encantó350% de 6', 'Estuvo bien233% de 6', 'No era para mí117% de 6'])

    const reasons = within(section).getByRole('table', { name: 'Por qué no llegaron' })
    const rows = within(reasons).getAllByRole('row').slice(1).map((r) => r.textContent)
    expect(rows).toEqual(['No tenía con quién2', 'Me salió caro1'])
    expect(within(section).getByText('1 persona prefirió no decir por qué no llegó.')).toBeInTheDocument()
  })

  it('¿Les gustó? sin respuestas lo dice en vez de mostrar ceros', async () => {
    installApi({ adminMetrics: vi.fn().mockResolvedValue(ok({ ...METRICS, feedback: { loved: 0, ok: 0, notForMe: 0, reasons: [], declined: 0 } })) })
    renderMetrics()

    const section = await screen.findByRole('region', { name: '¿Les gustó?' })
    expect(within(section).getByText(/Todavía nadie respondió/)).toBeInTheDocument()
    expect(within(section).queryByRole('table')).not.toBeInTheDocument()
  })

  it('Invitaciones: cuentas nuevas, entradas, las de la app y quién trajo más', async () => {
    installApi()
    renderMetrics()

    const section = await screen.findByRole('region', { name: 'Invitaciones' })
    expect(within(section).getByText('Cuentas nuevas que trajeron').parentElement).toHaveTextContent('2')
    expect(within(section).getByText('3 aceptadas · 1 rechazadas')).toBeInTheDocument()
    expect(within(section).getByRole('table')).toHaveTextContent('Gonza')
  })

  it('Invitaciones sin datos lo dice en vez de mostrar ceros', async () => {
    installApi({ adminMetrics: vi.fn().mockResolvedValue(ok({ ...METRICS, invites: { joinsByInvite: 0, broughtIn: 0, sent: 0, accepted: 0, declined: 0, topInviters: [] } })) })
    renderMetrics()

    expect(await screen.findByText('Todavía nadie entró por un link ni por una invitación.')).toBeInTheDocument()
  })

  it('con un backend que todavía no cuenta invitaciones, la pantalla anda igual sin esa sección', async () => {
    const { invites: _omit, ...old } = METRICS
    installApi({ adminMetrics: vi.fn().mockResolvedValue(ok(old)) })
    renderMetrics()

    expect(await screen.findByRole('region', { name: '¿Les gustó?' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Invitaciones' })).not.toBeInTheDocument()
  })

  it('el gráfico por semana tiene leyenda y la misma información como tabla', async () => {
    installApi()
    renderMetrics()

    expect(await screen.findByRole('list', { name: 'Referencias' })).toHaveTextContent('Llegaron')
    await userEvent.click(screen.getByRole('button', { name: 'Ver como tabla' }))
    const weekly = screen.getByRole('region', { name: 'Casos cerrados por semana' })
    const table = within(weekly).getByRole('table')
    expect(within(table).getByText('Semana del')).toBeInTheDocument()
    expect(within(table).getAllByRole('row')).toHaveLength(3)
  })

  it('lista los últimos casos con su estado', async () => {
    installApi()
    renderMetrics()

    expect(await screen.findByText('Brotato')).toBeInTheDocument()
    expect(screen.getByText('Elegido en grupo')).toBeInTheDocument()
    expect(screen.getByText('Pendiente')).toBeInTheDocument()
  })
})

describe('Ver en Steam', () => {
  it('abre el juego y lo anota para la métrica', async () => {
    const api = installApi()
    render(<ToastProvider><OpenInSteam recommendationId={9} item={rec(1, 'Brotato')} /></ToastProvider>)

    await userEvent.click(screen.getByRole('button', { name: 'Ver en Steam' }))

    expect(api.openGame).toHaveBeenCalledWith(9, 1, '1001')
    expect(await screen.findByRole('button', { name: 'Abierto en Steam' })).toBeInTheDocument()
  })

  it('sin número de Steam no se muestra', () => {
    installApi()
    render(<ToastProvider><OpenInSteam recommendationId={9} item={rec(1, 'X', { steamAppId: null })} /></ToastProvider>)
    expect(screen.queryByRole('button', { name: 'Ver en Steam' })).not.toBeInTheDocument()
  })
})

describe('Barra lateral', () => {
  it('"Métricas" aparece solo para administradores', () => {
    const { rerender } = render(<Sidebar me={ME} route="for-you" onNavigate={vi.fn()} onAccount={vi.fn()} />)
    expect(screen.queryByRole('button', { name: 'Métricas' })).not.toBeInTheDocument()

    rerender(<Sidebar me={{ ...ME, admin: true }} route="for-you" onNavigate={vi.fn()} onAccount={vi.fn()} />)
    expect(screen.getByRole('button', { name: 'Métricas' })).toBeInTheDocument()
  })
})

describe('"Para vos"', () => {
  it('el detalle tiene "Ver en Steam" con la recomendación correcta', async () => {
    const api = installApi()
    render(
      <ToastProvider>
        <SessionContext.Provider value={{ me: ME, onApiError: vi.fn(), pc: null }}>
          <Recommendations />
        </SessionContext.Provider>
      </ToastProvider>
    )
    await userEvent.click(await screen.findByRole('button', { name: /Brotato/ }))
    await userEvent.click(await screen.findByRole('button', { name: 'Ver en Steam' }))

    await waitFor(() => expect(api.openGame).toHaveBeenCalledWith(1, 1, '1001'))
  })
})
