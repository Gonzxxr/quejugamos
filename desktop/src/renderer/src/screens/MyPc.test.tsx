import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { PcHardware } from '@shared/api'
import { FitBadge } from '../components/FitBadge'
import { PcSheet } from '../components/PcSheet'
import { ToastProvider } from '../components/Toast'
import { SessionContext } from '../lib/session'
import { installApi, ME, ok, PC, rec, result } from '../test/fakeApi'
import { MyPc } from './MyPc'
import { Recommendations } from './Recommendations'

function renderMyPc(pc: PcHardware | null, setPc = vi.fn(), askForPc = vi.fn()) {
  return render(
    <ToastProvider>
      <SessionContext.Provider value={{ me: ME, onApiError: vi.fn(), setBackdrop: vi.fn(), pc, setPc, askForPc }}>
        <MyPc />
      </SessionContext.Provider>
    </ToastProvider>
  )
}

describe('Hoja de permiso', () => {
  it('muestra exactamente lo que se manda y no manda nada hasta aceptar', async () => {
    const api = installApi()
    const onSaved = vi.fn()
    render(<PcSheet open onClose={vi.fn()} onSaved={onSaved} />)

    const what = await screen.findByRole('list', { name: 'Lo que se manda' })
    expect(within(what).getByText('AMD Ryzen 5 5500')).toBeInTheDocument()
    expect(within(what).getByText('16 GB')).toBeInTheDocument()
    expect(api.saveHardware).not.toHaveBeenCalled()

    await userEvent.click(screen.getByRole('button', { name: 'Usar mi PC' }))

    expect(api.saveHardware).toHaveBeenCalledWith(expect.objectContaining({ cpu: 'AMD Ryzen 5 5500', ramMb: 16384 }))
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith(PC))
  })

  it('"Ahora no" cierra sin mandar nada', async () => {
    const api = installApi()
    const onClose = vi.fn()
    render(<PcSheet open onClose={onClose} onSaved={vi.fn()} />)

    await userEvent.click(await screen.findByRole('button', { name: 'Ahora no' }))

    expect(onClose).toHaveBeenCalled()
    expect(api.saveHardware).not.toHaveBeenCalled()
  })

  it('avisa si el sistema ve otra placa además de la activa (notebook con dos placas)', async () => {
    installApi({ localSystem: vi.fn().mockResolvedValue({ cpu: 'Intel Core i7-9750H', ramMb: 16384, gpuVendors: ['Intel', 'NVIDIA'] }) })
    render(<PcSheet open onClose={vi.fn()} onSaved={vi.fn()} />)

    expect(await screen.findByText(/también tiene una placa NVIDIA/)).toBeInTheDocument()
  })
})

describe('Mi PC', () => {
  it('sin permiso invita a usarla', async () => {
    installApi()
    const ask = vi.fn()
    renderMyPc(null, vi.fn(), ask)

    await userEvent.click(screen.getByRole('button', { name: 'Usar mi PC' }))

    expect(ask).toHaveBeenCalled()
  })

  it('muestra la placa, el procesador y la memoria con su nivel en palabras', () => {
    installApi()
    renderMyPc(PC)

    expect(screen.getByText('RX 6600')).toBeInTheDocument()
    expect(screen.getByText('AMD Ryzen 5 5500')).toBeInTheDocument()
    expect(screen.getByText('16 GB')).toBeInTheDocument()
    expect(screen.getAllByText('Alta').length).toBeGreaterThan(0)
  })

  it('se puede elegir la placa a mano', async () => {
    const setPc = vi.fn()
    const api = installApi({ saveHardware: vi.fn().mockResolvedValue(ok({ ...PC, gpuName: 'GeForce GTX 980/1060/1650 Super/1660', gpuTier: 8, gpuManual: true })) })
    renderMyPc(PC, setPc)

    await userEvent.click(screen.getByRole('button', { name: 'Elegir placa a mano' }))
    await userEvent.type(await screen.findByRole('textbox', { name: 'Buscar placa' }), '1060')
    await userEvent.click(await screen.findByRole('button', { name: /GTX 980\/1060/ }))

    expect(api.saveHardware).toHaveBeenCalledWith(expect.objectContaining({ chosenGpu: 'GeForce GTX 980/1060/1650 Super/1660' }))
    await waitFor(() => expect(setPc).toHaveBeenCalledWith(expect.objectContaining({ gpuManual: true })))
  })

  it('borrar pide confirmación y deja de usar la PC', async () => {
    const setPc = vi.fn()
    const api = installApi()
    renderMyPc(PC, setPc)

    await userEvent.click(screen.getByRole('button', { name: 'Dejar de usar mi PC' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Borrar' }))

    expect(api.forgetHardware).toHaveBeenCalled()
    await waitFor(() => expect(setPc).toHaveBeenCalledWith(null))
  })
})

describe('Insignias', () => {
  it('el peor veredicto manda y lo que no llega se muestra en rojo', () => {
    const { container } = render(<FitBadge fits={[{ userId: 1, fit: 'RUNS' }, { userId: 2, fit: 'NO' }]} audience="group" />)
    expect(screen.getByText('No corre en alguna PC')).toBeInTheDocument()
    expect(container.querySelector('.is-no')).not.toBeNull()
  })

  it('sin veredicto no muestra nada', () => {
    const { container } = render(<FitBadge fits={[]} audience="solo" />)
    expect(container).toBeEmptyDOMElement()
  })

  it('"Para vos" muestra el juego que no corre, con su aviso', async () => {
    installApi({
      recommendations: vi.fn().mockResolvedValue(ok(result([
        rec(1, 'Liviano', { hardware: [{ userId: 1, fit: 'RUNS' }] }),
        rec(2, 'Pesado', { hardware: [{ userId: 1, fit: 'NO' }], reasons: ['Tu PC no llega: pide RTX 3070 y tenés RX 6600'] }),
        rec(3, 'Otro')
      ])))
    })
    render(
      <ToastProvider>
        <SessionContext.Provider value={{ me: ME, onApiError: vi.fn(), setBackdrop: vi.fn(), pc: PC }}>
          <Recommendations />
        </SessionContext.Provider>
      </ToastProvider>
    )

    const heavy = await screen.findByRole('button', { name: /Pesado/ })
    expect(within(heavy).getByText('Tu PC no llega')).toBeInTheDocument()
    expect(within(heavy).getByText(/pide RTX 3070/)).toBeInTheDocument()
    expect(screen.getByRole('switch', { name: 'Solo lo que corre' })).toBeInTheDocument()
  })

  it('sin PC cargada, "Para vos" invita a usarla y se puede cerrar para siempre', async () => {
    localStorage.clear()
    installApi()
    const ask = vi.fn()
    render(
      <ToastProvider>
        <SessionContext.Provider value={{ me: ME, onApiError: vi.fn(), setBackdrop: vi.fn(), pc: null, askForPc: ask }}>
          <Recommendations />
        </SessionContext.Provider>
      </ToastProvider>
    )

    await userEvent.click(await screen.findByRole('button', { name: 'Usar mi PC' }))
    expect(ask).toHaveBeenCalled()
    await userEvent.click(screen.getByRole('button', { name: 'No mostrar más' }))
    expect(screen.queryByText('¿Corre en tu PC?')).not.toBeInTheDocument()
    expect(localStorage.getItem('qj.pcPromptHidden')).toBe('1')
  })
})
