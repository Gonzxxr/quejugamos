import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { App } from '../App'
import type { IncomingInvite } from '@shared/api'
import { GONZA, inviteListeners, installApi, JUAN, ok, room } from '../test/fakeApi'

const INVITE = { code: 'K7M2QX', invitedBy: 2 }

describe('invitación por link', () => {
  it('si la app se abrió con un link, pregunta antes de entrar y muestra el aviso de las horas', async () => {
    const api = installApi({ pendingInvite: vi.fn().mockResolvedValue(INVITE) })
    render(<App />)

    const dialog = await screen.findByRole('dialog', { name: 'Te invitaron a una sala' })

    expect(dialog).toHaveTextContent('K7M2QX')
    expect(dialog).toHaveTextContent('el grupo ve las horas que jugaste')
    expect(api.joinRoom).not.toHaveBeenCalled()
  })

  it('"Entrar a la sala" entra con quien compartió el link y abre la sala directo', async () => {
    const joined = room({ id: 9, code: 'K7M2QX', ownerId: 2, members: [JUAN, GONZA] })
    const api = installApi({
      pendingInvite: vi.fn().mockResolvedValue(INVITE),
      joinRoom: vi.fn().mockResolvedValue(ok(joined)),
      room: vi.fn().mockResolvedValue(ok(joined))
    })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Entrar a la sala' }))

    expect(api.joinRoom).toHaveBeenCalledWith('K7M2QX', 2)
    expect(await screen.findByLabelText('Código K 7 M 2 Q X')).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(api.dismissInvite).toHaveBeenCalled()
    // La sala se muestra directo: no hace falta buscar "mis salas".
    expect(api.myRooms).not.toHaveBeenCalled()
  })

  it('"Ahora no" la descarta y no entra', async () => {
    const api = installApi({ pendingInvite: vi.fn().mockResolvedValue(INVITE) })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Ahora no' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(api.dismissInvite).toHaveBeenCalled()
    expect(api.joinRoom).not.toHaveBeenCalled()
  })

  it('Escape también la descarta', async () => {
    const api = installApi({ pendingInvite: vi.fn().mockResolvedValue(INVITE) })
    render(<App />)
    await screen.findByRole('dialog')

    await userEvent.keyboard('{Escape}')

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(api.dismissInvite).toHaveBeenCalled()
  })

  it('si la sala ya no existe lo dice y deja cerrar, sin ofrecer reintentar', async () => {
    installApi({
      pendingInvite: vi.fn().mockResolvedValue(INVITE),
      joinRoom: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'http', status: 404, message: 'no' } })
    })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Entrar a la sala' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Esa sala ya no existe')
    expect(screen.queryByRole('button', { name: 'Entrar a la sala' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Cerrar' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('sin conexión avisa y deja reintentar', async () => {
    const joined = room({ id: 9, code: 'K7M2QX', members: [JUAN, GONZA] })
    const join = vi.fn().mockResolvedValueOnce({ ok: false, error: { kind: 'offline' } }).mockResolvedValue(ok(joined))
    installApi({ pendingInvite: vi.fn().mockResolvedValue(INVITE), joinRoom: join, room: vi.fn().mockResolvedValue(ok(joined)) })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Entrar a la sala' }))
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Entrar a la sala' }))

    expect(await screen.findByLabelText('Código K 7 M 2 Q X')).toBeInTheDocument()
    expect(join).toHaveBeenCalledTimes(2)
  })

  it('una invitación que llega con la app abierta aparece sola', async () => {
    installApi()
    render(<App />)
    await screen.findByRole('heading', { name: /Qué jugamos hoy/ })
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()

    act(() => inviteListeners.forEach((l) => l({ code: 'ABC234', invitedBy: null })))

    expect(await screen.findByRole('dialog', { name: 'Te invitaron a una sala' })).toHaveTextContent('ABC234')
  })

  it('sin iniciar sesión no se muestra: espera a que la persona entre', async () => {
    const api = installApi({
      session: vi.fn().mockResolvedValue(ok(null)),
      pendingInvite: vi.fn().mockResolvedValue(INVITE),
      login: vi.fn().mockResolvedValue(ok({ id: 1, displayName: 'Jugador de Prueba', avatarUrl: null, accounts: [] }))
    })
    render(<App />)
    await screen.findByRole('button', { name: 'Entrar con Steam' })

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(api.joinRoom).not.toHaveBeenCalled()
  })

  it('el link de la sala se copia con su botón', async () => {
    const joined = room({ id: 9, code: 'K7M2QX', members: [GONZA] })
    const api = installApi({ myRooms: vi.fn().mockResolvedValue(ok([joined])), room: vi.fn().mockResolvedValue(ok(joined)) })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Grupo' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Copiar link' }))

    expect(api.copyInviteLink).toHaveBeenCalledWith('K7M2QX')
    expect(await screen.findByRole('button', { name: 'Link copiado' })).toBeInTheDocument()
  })
})

const LIVE: IncomingInvite = {
  id: 41, roomId: 9, code: 'ABC234', from: { userId: 2, displayName: 'Juan', avatarUrl: null }, members: 3, createdAt: '2026-12-16T12:00:00Z'
}

describe('invitación de un amigo desde su app', () => {
  it('al abrir, muestra quién invita y cuántos hay', async () => {
    installApi({ myInvites: vi.fn().mockResolvedValue(ok([LIVE])) })
    render(<App />)

    const dialog = await screen.findByRole('dialog', { name: 'Juan te invitó a su sala' })
    expect(dialog).toHaveTextContent('Ya son 3')
    expect(dialog).toHaveTextContent('ABC234')
  })

  it('"Entrar a la sala" la acepta y abre la sala', async () => {
    const joined = room({ id: 9, code: 'ABC234', ownerId: 2, members: [JUAN, GONZA] })
    const api = installApi({
      myInvites: vi.fn().mockResolvedValueOnce(ok([LIVE])).mockResolvedValue(ok([])),
      acceptInvite: vi.fn().mockResolvedValue(ok(joined)),
      room: vi.fn().mockResolvedValue(ok(joined))
    })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Entrar a la sala' }))

    expect(api.acceptInvite).toHaveBeenCalledWith(41)
    expect(api.joinRoom).not.toHaveBeenCalled()
    expect(await screen.findByLabelText('Código A B C 2 3 4')).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('"Ahora no" la rechaza y no vuelve a aparecer aunque la próxima consulta todavía la traiga', async () => {
    const api = installApi({ myInvites: vi.fn().mockResolvedValue(ok([LIVE])) })
    render(<App invitePollMs={30} />)

    await userEvent.click(await screen.findByRole('button', { name: 'Ahora no' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    const calls = api.myInvites.mock.calls.length
    // Pasan dos consultas más que todavía la traen: no vuelve.
    await waitFor(() => expect(api.myInvites.mock.calls.length).toBeGreaterThanOrEqual(calls + 2))

    expect(api.declineInvite).toHaveBeenCalledWith(41)
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('una invitación que llega con la app abierta aparece sola', async () => {
    installApi({ myInvites: vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValue(ok([LIVE])) })
    render(<App invitePollMs={30} />)
    await screen.findByRole('heading', { name: /Qué jugamos hoy/ })

    expect(await screen.findByRole('dialog', { name: 'Juan te invitó a su sala' })).toBeInTheDocument()
  })

  it('si hay un link y una invitación, primero el link; después la del amigo', async () => {
    installApi({ pendingInvite: vi.fn().mockResolvedValue(INVITE), myInvites: vi.fn().mockResolvedValue(ok([LIVE])) })
    render(<App />)

    expect(await screen.findByRole('dialog', { name: 'Te invitaron a una sala' })).toHaveTextContent('K7M2QX')
    await userEvent.click(screen.getByRole('button', { name: 'Ahora no' }))

    expect(await screen.findByRole('dialog', { name: 'Juan te invitó a su sala' })).toBeInTheDocument()
  })

  it('si la sala venció mientras tanto, lo dice y deja cerrar', async () => {
    installApi({
      myInvites: vi.fn().mockResolvedValue(ok([LIVE])),
      acceptInvite: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'http', status: 409, message: 'venció' } })
    })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Entrar a la sala' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('La sala venció o se llenó.')
    expect(screen.getByRole('button', { name: 'Cerrar' })).toBeInTheDocument()
  })
})
