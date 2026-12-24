import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { App } from '../App'
import { installApi } from '../test/fakeApi'

async function openDelete() {
  await userEvent.click(await screen.findByRole('button', { name: 'Tu cuenta' }))
  await userEvent.click(await screen.findByRole('button', { name: 'Borrar mi cuenta' }))
  return screen.findByRole('button', { name: 'Borrar para siempre' })
}

describe('Tu cuenta', () => {
  it('no borra hasta escribir la palabra, ni siquiera con Enter', async () => {
    const api = installApi()
    render(<App />)
    const remove = await openDelete()

    expect(remove).toBeDisabled()
    await userEvent.type(screen.getByRole('textbox'), 'borra{Enter}')
    expect(remove).toBeDisabled()
    expect(api.deleteAccount).not.toHaveBeenCalled()
  })

  it('borra, avisa y vuelve al inicio', async () => {
    const api = installApi()
    render(<App />)
    const remove = await openDelete()

    await userEvent.type(screen.getByRole('textbox'), 'borrar')
    await userEvent.click(remove)

    expect(await screen.findByRole('button', { name: 'Entrar con Steam' })).toBeInTheDocument()
    expect(screen.getByText('Borramos tu cuenta y tus datos.')).toBeInTheDocument()
    expect(api.deleteAccount).toHaveBeenCalledTimes(1)
  })

  it('si falla, lo dice y deja reintentar sin cerrar la sesión', async () => {
    installApi({ deleteAccount: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'offline' } }) })
    render(<App />)
    const remove = await openDelete()

    await userEvent.type(screen.getByRole('textbox'), 'BORRAR')
    await userEvent.click(remove)

    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos conectar')
    expect(screen.queryByText('Borramos tu cuenta y tus datos.')).not.toBeInTheDocument()
    expect(remove).toBeEnabled()
  })

  it('Escape cierra sin borrar', async () => {
    const api = installApi()
    render(<App />)
    await openDelete()

    await userEvent.keyboard('{Escape}')

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(api.deleteAccount).not.toHaveBeenCalled()
  })
})
