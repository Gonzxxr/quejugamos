import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { InvitablePerson } from '@shared/api'
import { ToastProvider } from '../components/Toast'
import { SessionContext } from '../lib/session'
import { GONZA, installApi, JUAN, ME, ok, room } from '../test/fakeApi'
import { Group } from './Group'

function renderGroup() {
  return render(
    <ToastProvider>
      <SessionContext.Provider value={{ me: ME, onApiError: vi.fn() }}>
        <Group pollMs={40} />
      </SessionContext.Provider>
    </ToastProvider>
  )
}

const person = (userId: number, displayName: string, over: Partial<InvitablePerson> = {}): InvitablePerson => ({
  userId, displayName, avatarUrl: null, playedTogether: false, steamFriend: false, invited: false, ...over
})

const inRoom = () => {
  const r = room({ members: [GONZA] })
  return { myRooms: vi.fn().mockResolvedValue(ok([r])), room: vi.fn().mockResolvedValue(ok(r)) }
}

describe('Gente para invitar', () => {
  it('lista a quién invitar y por qué se lo conoce', async () => {
    installApi({
      ...inRoom(),
      invitables: vi.fn().mockResolvedValue(ok({
        people: [person(2, 'Juan', { playedTogether: true, steamFriend: true }), person(3, 'Pedro', { steamFriend: true })],
        steamFriendsPrivate: false
      }))
    })
    renderGroup()

    const list = await screen.findByRole('list', { name: 'Gente para invitar' })
    const rows = within(list).getAllByRole('listitem')
    expect(rows[0]).toHaveTextContent('Juan')
    expect(rows[0]).toHaveTextContent('Jugaron juntos · Amigo en Steam')
    expect(rows[1]).toHaveTextContent('Amigo en Steam')
    expect(screen.queryByText(/lista de amigos de Steam es privada/)).not.toBeInTheDocument()
  })

  it('"Invitar" le manda la invitación y queda marcado', async () => {
    const api = installApi({
      ...inRoom(),
      invitables: vi.fn().mockResolvedValue(ok({ people: [person(2, 'Juan', { playedTogether: true })], steamFriendsPrivate: false }))
    })
    renderGroup()

    await userEvent.click(await screen.findByRole('button', { name: 'Invitar a Juan' }))

    expect(api.inviteToRoom).toHaveBeenCalledWith(7, 2)
    expect(await screen.findByLabelText('Juan: invitado')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Invitar a Juan' })).not.toBeInTheDocument()
  })

  it('quien ya tiene una invitación pendiente aparece como invitado', async () => {
    installApi({
      ...inRoom(),
      invitables: vi.fn().mockResolvedValue(ok({ people: [person(2, 'Juan', { invited: true })], steamFriendsPrivate: false }))
    })
    renderGroup()

    expect(await screen.findByLabelText('Juan: invitado')).toBeInTheDocument()
  })

  it('si mandó demasiadas, lo avisa', async () => {
    installApi({
      ...inRoom(),
      invitables: vi.fn().mockResolvedValue(ok({ people: [person(2, 'Juan')], steamFriendsPrivate: false })),
      inviteToRoom: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'rate_limited' } })
    })
    renderGroup()

    await userEvent.click(await screen.findByRole('button', { name: 'Invitar a Juan' }))

    expect(await screen.findByText('Mandaste muchas invitaciones. Probá de nuevo en un rato.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Invitar a Juan' })).toBeEnabled()
  })

  it('sin nadie para invitar, explica cómo aparece la gente y sugiere el link', async () => {
    installApi({ ...inRoom() })
    renderGroup()

    expect(await screen.findByText(/Cuando juegues con alguien en una sala, va a aparecer acá/)).toBeInTheDocument()
  })

  it('con la lista de amigos de Steam privada, explica por qué faltan amigos', async () => {
    installApi({ ...inRoom(), invitables: vi.fn().mockResolvedValue(ok({ people: [], steamFriendsPrivate: true })) })
    renderGroup()

    expect(await screen.findByText(/Tu lista de amigos de Steam es privada/)).toBeInTheDocument()
  })

  it('cuando alguien entra, la lista se vuelve a pedir', async () => {
    const first = room({ members: [GONZA] })
    const withJuan = room({ members: [GONZA, JUAN] })
    const api = installApi({
      myRooms: vi.fn().mockResolvedValue(ok([first])),
      room: vi.fn().mockResolvedValueOnce(ok(first)).mockResolvedValue(ok(withJuan))
    })
    renderGroup()

    await screen.findByRole('list', { name: 'Integrantes' })
    await within(screen.getByRole('list', { name: 'Integrantes' })).findByText('Juan')

    expect(api.invitables.mock.calls.length).toBeGreaterThanOrEqual(2)
  })
})
