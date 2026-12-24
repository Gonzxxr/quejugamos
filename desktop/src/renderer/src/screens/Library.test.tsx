import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../components/Toast'
import { SessionContext } from '../lib/session'
import { game, installApi, ME, ok } from '../test/fakeApi'
import { Library } from './Library'

function renderLibrary(me = ME, refreshMe = vi.fn().mockResolvedValue(undefined)) {
  return render(
    <ToastProvider>
      <SessionContext.Provider value={{ me, onApiError: vi.fn(), refreshMe }}>
        <Library />
      </SessionContext.Provider>
    </ToastProvider>
  )
}

describe('Biblioteca', () => {
  it('muestra los juegos, el total y lo jugado hace poco', async () => {
    installApi({ library: vi.fn().mockResolvedValue(ok([game(1, 'Counter-Strike 2', 39300), game(2, 'ROB RUN', 11820, 6300)])) })
    renderLibrary()

    const all = await screen.findByRole('region', { name: 'Todos tus juegos' })
    expect(within(all).getAllByRole('listitem')).toHaveLength(2)
    expect(within(all).getByText('655 h')).toBeInTheDocument()
    expect(screen.getByText('2 juegos · 852 h jugadas')).toBeInTheDocument()
    const recent = screen.getByRole('region', { name: 'Jugado hace poco' })
    expect(within(recent).getByText('ROB RUN')).toBeInTheDocument()
    expect(within(recent).getByText('105 h en las últimas dos semanas')).toBeInTheDocument()
  })

  it('con el perfil privado explica cómo hacerlo público', async () => {
    installApi()
    renderLibrary({ ...ME, accounts: [{ ...ME.accounts[0]!, profileVisibility: 'PRIVATE' }] })

    expect(await screen.findByText('Tu perfil de Steam es privado')).toBeInTheDocument()
    expect(screen.getByText('detalles de los juegos', { selector: 'strong' })).toBeInTheDocument()
  })

  it('con el perfil privado y juegos de antes, avisa que no se puede actualizar', async () => {
    installApi({ library: vi.fn().mockResolvedValue(ok([game(1, 'CS2', 600)])) })
    renderLibrary({ ...ME, accounts: [{ ...ME.accounts[0]!, profileVisibility: 'PRIVATE' }] })

    expect(await screen.findByText('CS2')).toBeInTheDocument()
    expect(screen.getByText('Tu perfil de Steam es privado')).toBeInTheDocument()
  })

  it('después de sincronizar vuelve a preguntar si el perfil sigue privado', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    try {
      installApi({ library: vi.fn().mockResolvedValue(ok([game(1, 'CS2', 600)])) })
      const refreshMe = vi.fn().mockResolvedValue(undefined)
      renderLibrary(ME, refreshMe)
      await screen.findByText('CS2')

      await userEvent.click(screen.getByRole('button', { name: 'Sincronizar' }))
      await vi.advanceTimersByTimeAsync(4_000)

      expect(refreshMe).toHaveBeenCalled()
    } finally {
      vi.useRealTimers()
    }
  })

  it('sincronizar muestra que está trabajando', async () => {
    const api = installApi({ library: vi.fn().mockResolvedValue(ok([game(1, 'CS2', 600)])) })
    renderLibrary()
    await screen.findByText('CS2')

    await userEvent.click(screen.getByRole('button', { name: 'Sincronizar' }))

    expect(api.syncLibrary).toHaveBeenCalled()
    expect(await screen.findByRole('button', { name: 'Sincronizando…' })).toBeDisabled()
  })

  it('si hay que esperar, dice cuánto y no deja volver a pedir', async () => {
    installApi({
      library: vi.fn().mockResolvedValue(ok([game(1, 'CS2', 600)])),
      syncLibrary: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'rate_limited', retryAfterSeconds: 14400 } })
    })
    renderLibrary()
    await screen.findByText('CS2')

    await userEvent.click(screen.getByRole('button', { name: 'Sincronizar' }))

    expect(await screen.findByRole('button', { name: 'Disponible en 4 h' })).toBeDisabled()
  })

  it('sin conexión ofrece reintentar', async () => {
    const api = installApi({ library: vi.fn().mockResolvedValueOnce({ ok: false, error: { kind: 'offline' } }).mockResolvedValue(ok([game(1, 'CS2', 600)])) })
    renderLibrary()

    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByText('CS2')).toBeInTheDocument()
    expect(api.library).toHaveBeenCalledTimes(2)
  })
})
