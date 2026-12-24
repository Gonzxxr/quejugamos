import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { App } from '../App'
import { game, installApi, ME, ok } from '../test/fakeApi'
import { queueText } from './SteamSetup'

const withProfile = (profileVisibility: string, lastSyncedAt: string | null = null) =>
  ok({ ...ME, accounts: [{ ...ME.accounts[0]!, profileVisibility, lastSyncedAt }] })
const PUBLIC = withProfile('PUBLIC', '2026-12-24T03:00:00Z')

afterEach(() => vi.useRealTimers())

describe('Primera biblioteca', () => {
  it('espera a que llegue sin mostrar juegos genéricos, y avisa cuántos encontró', async () => {
    let done = false
    const api = installApi({
      session: vi.fn(async () => (done ? PUBLIC : withProfile('UNKNOWN'))),
      syncProgress: vi.fn(async () => ok({ state: done ? 'IDLE' : 'RUNNING', ahead: 0 })),
      library: vi.fn().mockResolvedValue(ok([game(1, 'CS2', 600), game(2, 'Hades', 60)]))
    })
    render(<App />)

    expect(await screen.findByText('Trayendo tus juegos de Steam')).toBeInTheDocument()
    expect(api.recommendations).not.toHaveBeenCalled()
    done = true

    expect(await screen.findByText('¡Listo! Encontramos 2 juegos.', {}, { timeout: 4000 })).toBeInTheDocument()
    await waitFor(() => expect(api.recommendations).toHaveBeenCalled())
    await waitFor(() => expect(screen.queryByText('Trayendo tus juegos de Steam')).not.toBeInTheDocument())
  })

  it('con mucha gente adelante dice el lugar en la fila y mientras tanto recomienda igual', async () => {
    const api = installApi({
      session: vi.fn().mockResolvedValue(withProfile('UNKNOWN')),
      syncProgress: vi.fn().mockResolvedValue(ok({ state: 'QUEUED', ahead: 240 }))
    })
    render(<App />)

    expect(await screen.findByText('Estás en la fila: 240 personas antes que vos. Faltan unos 4 minutos.')).toBeInTheDocument()
    await waitFor(() => expect(api.recommendations).toHaveBeenCalled())
  })

  it('si Steam falla ofrece reintentar', async () => {
    const api = installApi({
      session: vi.fn().mockResolvedValue(withProfile('UNKNOWN')),
      syncProgress: vi.fn().mockResolvedValue(ok({ state: 'FAILED', ahead: 0 }))
    })
    render(<App />)

    await screen.findByText('Steam no nos respondió.')
    await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(api.syncLibrary).toHaveBeenCalledTimes(1)
  })

  it('con poca gente no habla de filas', () => {
    expect(queueText(0)).toBe('Tarda unos segundos.')
    expect(queueText(30)).toContain('alrededor de un minuto')
  })
})

describe('Perfil privado', () => {
  it('explica qué cambiar y abre Steam', async () => {
    const api = installApi({ session: vi.fn().mockResolvedValue(withProfile('PRIVATE')) })
    render(<App />)

    await screen.findByText('Tu perfil de Steam es privado')
    await userEvent.click(screen.getByRole('button', { name: 'Abrir Steam' }))

    expect(api.openSteamPrivacy).toHaveBeenCalledTimes(1)
    expect(await screen.findByText('Cuando lo cambies, tus juegos aparecen solos.')).toBeInTheDocument()
  })

  it('al volver a la ventana lo detecta solo', async () => {
    let fixed = false
    const api = installApi({
      session: vi.fn(async () => (fixed ? PUBLIC : withProfile('PRIVATE'))),
      library: vi.fn().mockResolvedValue(ok([game(1, 'CS2', 600)]))
    })
    render(<App />)
    await screen.findByText('Tu perfil de Steam es privado')
    await waitFor(() => expect(api.syncProgress).toHaveBeenCalled())
    await act(async () => {})
    fixed = true

    act(() => void window.dispatchEvent(new Event('focus')))

    expect(await screen.findByText('¡Listo! Encontramos 1 juego.')).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByText('Tu perfil de Steam es privado')).not.toBeInTheDocument())
  })

  it('si sigue privado lo dice', async () => {
    installApi({ session: vi.fn().mockResolvedValue(withProfile('PRIVATE')) })
    render(<App />)
    await screen.findByText('Tu perfil de Steam es privado')
    await act(async () => {})

    await userEvent.click(screen.getByRole('button', { name: 'Ya lo cambié' }))

    expect(await screen.findByText(/Todavía lo vemos privado/)).toBeInTheDocument()
  })
})
