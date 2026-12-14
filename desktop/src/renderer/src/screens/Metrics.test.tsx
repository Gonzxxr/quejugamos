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
      <SessionContext.Provider value={{ me: { ...ME, admin: true }, onApiError: vi.fn(), setBackdrop: vi.fn() }}>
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

  it('el gráfico por semana tiene leyenda y la misma información como tabla', async () => {
    installApi()
    renderMetrics()

    expect(await screen.findByRole('list', { name: 'Referencias' })).toHaveTextContent('Llegaron')
    await userEvent.click(screen.getByRole('button', { name: 'Ver como tabla' }))
    const table = screen.getAllByRole('table')[0]!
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
    const { rerender } = render(<Sidebar me={ME} route="for-you" onNavigate={vi.fn()} onLogout={vi.fn()} />)
    expect(screen.queryByRole('button', { name: 'Métricas' })).not.toBeInTheDocument()

    rerender(<Sidebar me={{ ...ME, admin: true }} route="for-you" onNavigate={vi.fn()} onLogout={vi.fn()} />)
    expect(screen.getByRole('button', { name: 'Métricas' })).toBeInTheDocument()
  })
})

describe('"Para vos"', () => {
  it('el detalle tiene "Ver en Steam" con la recomendación correcta', async () => {
    const api = installApi()
    render(
      <ToastProvider>
        <SessionContext.Provider value={{ me: ME, onApiError: vi.fn(), setBackdrop: vi.fn(), pc: null }}>
          <Recommendations />
        </SessionContext.Provider>
      </ToastProvider>
    )
    await userEvent.click(await screen.findByRole('button', { name: /Brotato/ }))
    await userEvent.click(await screen.findByRole('button', { name: 'Ver en Steam' }))

    await waitFor(() => expect(api.openGame).toHaveBeenCalledWith(1, 1, '1001'))
  })
})
