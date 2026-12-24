import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { App } from './App'
import { installApi, ME, ok } from './test/fakeApi'

describe('App', () => {
  it('sin sesión guardada muestra el login', async () => {
    installApi({ session: vi.fn().mockResolvedValue(ok(null)) })
    render(<App />)

    expect(await screen.findByRole('button', { name: 'Entrar con Steam' })).toBeInTheDocument()
  })

  it('con sesión abre directo en Para vos, con el nombre de Steam', async () => {
    installApi()
    render(<App />)

    expect(await screen.findByRole('heading', { name: /Qué jugamos hoy/ })).toBeInTheDocument()
    expect(screen.getByText('Jugador de Prueba')).toBeInTheDocument()
  })

  it('sin conexión al abrir ofrece reintentar', async () => {
    const api = installApi({ session: vi.fn().mockResolvedValueOnce({ ok: false, error: { kind: 'offline' } }).mockResolvedValue(ok(ME)) })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByRole('heading', { name: /Qué jugamos hoy/ })).toBeInTheDocument()
    expect(api.session).toHaveBeenCalledTimes(2)
  })

  it('si la sesión vence en una pantalla, vuelve al login con un aviso', async () => {
    installApi({ recommendations: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'unauthenticated' } }) })
    render(<App />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Tu sesión venció')
    expect(screen.getByRole('button', { name: 'Entrar con Steam' })).toBeInTheDocument()
  })

  it('cerrar sesión vuelve al login', async () => {
    const api = installApi()
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Tu cuenta' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))

    expect(await screen.findByRole('button', { name: 'Entrar con Steam' })).toBeInTheDocument()
    expect(api.logout).toHaveBeenCalled()
  })

  it('navega a la biblioteca', async () => {
    installApi()
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Juegos' }))

    expect(await screen.findByRole('heading', { name: 'Tu biblioteca' })).toBeInTheDocument()
  })
})
