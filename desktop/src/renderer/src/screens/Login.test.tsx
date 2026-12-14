import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { installApi, ME, ok } from '../test/fakeApi'
import { Login } from './Login'

describe('Login', () => {
  it('entra con Steam y avisa a la app', async () => {
    installApi()
    const onLoggedIn = vi.fn()
    render(<Login onLoggedIn={onLoggedIn} />)

    await userEvent.click(screen.getByRole('button', { name: 'Entrar con Steam' }))

    await waitFor(() => expect(onLoggedIn).toHaveBeenCalledWith(ME))
  })

  it('mientras espera muestra que se abrió el navegador y se puede cancelar', async () => {
    let finish!: (v: unknown) => void
    const api = installApi({ login: vi.fn(() => new Promise((r) => (finish = r))) })
    render(<Login onLoggedIn={vi.fn()} />)

    await userEvent.click(screen.getByRole('button', { name: 'Entrar con Steam' }))

    expect(await screen.findByText('Esperando a Steam…')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Cancelar' }))
    expect(api.cancelLogin).toHaveBeenCalled()
    finish({ ok: false, error: { kind: 'login_failed', reason: 'cancelled' } })
    expect(await screen.findByRole('button', { name: 'Entrar con Steam' })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('si Steam rechaza, lo dice', async () => {
    installApi({ login: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'login_failed', reason: 'rejected' } }) })
    render(<Login onLoggedIn={vi.fn()} />)

    await userEvent.click(screen.getByRole('button', { name: 'Entrar con Steam' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Steam no confirmó el inicio de sesión')
  })

  it('muestra el aviso de sesión vencida que le pasa la app', () => {
    installApi()
    render(<Login notice="Tu sesión venció. Volvé a entrar." onLoggedIn={vi.fn()} />)

    expect(screen.getByRole('alert')).toHaveTextContent('Tu sesión venció')
  })

  it('avisa si no hay llavero para guardar la sesión', async () => {
    installApi({ sessionPersists: vi.fn().mockResolvedValue(false) })
    render(<Login onLoggedIn={vi.fn()} />)

    expect(await screen.findByText(/no tiene un llavero/)).toBeInTheDocument()
  })

  it('con llavero no muestra ese aviso', async () => {
    const api = installApi({ sessionPersists: vi.fn().mockResolvedValue(true) })
    render(<Login onLoggedIn={vi.fn()} />)

    await waitFor(() => expect(api.sessionPersists).toHaveBeenCalled())
    expect(screen.queryByText(/no tiene un llavero/)).not.toBeInTheDocument()
    void ok
  })
})
