import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../components/Toast'
import { SessionContext } from '../lib/session'
import { GONZA, installApi, JUAN, ME, ok, rec, result, room } from '../test/fakeApi'
import { Group } from './Group'

function renderGroup(onApiError = vi.fn()) {
  return render(
    <ToastProvider>
      <SessionContext.Provider value={{ me: ME, onApiError }}>
        <Group pollMs={40} />
      </SessionContext.Provider>
    </ToastProvider>
  )
}

const groupRecs = result(
  [rec(1, 'Brotato'), rec(2, 'Deep Rock Galactic'), rec(3, 'Risk of Rain 2')].map((r) => ({
    ...r,
    players: [
      { userId: 1, displayName: 'Jugador de Prueba', score: 0.8 },
      { userId: 2, displayName: 'Juan', score: 0.2 }
    ]
  }))
)

describe('Grupo: entrada', () => {
  it('sin salas muestra crear y unirse, con el aviso de privacidad', async () => {
    installApi()
    renderGroup()

    expect(await screen.findByRole('button', { name: 'Crear sala' })).toBeInTheDocument()
    expect(screen.getByRole('group', { name: 'Código de la sala' })).toBeInTheDocument()
    expect(screen.getByText(/los demás ven tus horas jugadas/)).toBeInTheDocument()
  })

  it('si ya estaba en una sala, vuelve a ella', async () => {
    installApi({ myRooms: vi.fn().mockResolvedValue(ok([room({ members: [GONZA, JUAN] })])) })
    renderGroup()

    expect(await screen.findByText('K7M2QX'.split('').join(''), { exact: false, selector: '.t-kicker' })).toBeInTheDocument()
    expect(screen.getByRole('list', { name: 'Integrantes' })).toHaveTextContent('Juan')
  })

  it('crear una sala muestra el código para invitar y que hace falta otra persona', async () => {
    installApi()
    renderGroup()

    await userEvent.click(await screen.findByRole('button', { name: 'Crear sala' }))

    expect(await screen.findByLabelText('Código K 7 M 2 Q X')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Recomendar para el grupo' })).toBeDisabled()
    expect(screen.getByText(/pasales el link/)).toBeInTheDocument()
  })

  it('unirse con el código completo entra a la sala', async () => {
    const api = installApi()
    renderGroup()
    await screen.findByRole('button', { name: 'Crear sala' })

    await userEvent.click(screen.getAllByRole('textbox')[0]!)
    await userEvent.keyboard('k7m2qx')

    await waitFor(() => expect(api.joinRoom).toHaveBeenCalledWith('K7M2QX'))
    expect(await screen.findByRole('list', { name: 'Integrantes' })).toHaveTextContent('Juan')
  })

  it('un código que no existe lo dice sin salir de la pantalla', async () => {
    installApi({ joinRoom: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'http', status: 404, message: 'x' } }) })
    renderGroup()
    await screen.findByRole('button', { name: 'Crear sala' })

    await userEvent.click(screen.getAllByRole('textbox')[0]!)
    await userEvent.keyboard('k7m2qx')

    expect(await screen.findByRole('alert')).toHaveTextContent('No encontramos esa sala')
  })
})

describe('Grupo: sala', () => {
  it('cuando alguien entra, aparece sin recargar', async () => {
    installApi({
      myRooms: vi.fn().mockResolvedValue(ok([room()])),
      room: vi.fn().mockResolvedValue(ok(room({ members: [GONZA, JUAN] })))
    })
    renderGroup()
    const members = await screen.findByRole('list', { name: 'Integrantes' })
    expect(members).not.toHaveTextContent('Juan')

    // Llega con la consulta siguiente.
    await waitFor(() => expect(members).toHaveTextContent('Juan'))
    expect(screen.getByRole('button', { name: 'Recomendar para el grupo' })).toBeEnabled()
  })

  it('en la sala hay tres opciones de biblioteca y se mandan tal cual', async () => {
    const api = installApi({
      myRooms: vi.fn().mockResolvedValue(ok([room({ members: [GONZA, JUAN] })])),
      roomRecommendations: vi.fn().mockResolvedValue(ok(groupRecs))
    })
    renderGroup()

    await userEvent.click(await screen.findByRole('radio', { name: 'Alguno lo tiene' }))
    await userEvent.click(screen.getByRole('button', { name: 'Recomendar para el grupo' }))

    await waitFor(() =>
      expect(api.roomRecommendations).toHaveBeenCalledWith(7, { mode: 'ANY', freeOnly: false, maxPriceArs: null, ownership: 'SOME_OWN' }, 15)
    )
    expect(screen.getByRole('radio', { name: 'Lo tenemos todos' })).toBeInTheDocument()
  })

  it('recomendar muestra "Para ustedes" y cuánto encaja con cada uno', async () => {
    const api = installApi({
      myRooms: vi.fn().mockResolvedValue(ok([room({ members: [GONZA, JUAN] })])),
      roomRecommendations: vi.fn().mockResolvedValue(ok(groupRecs))
    })
    renderGroup()

    await userEvent.click(await screen.findByRole('button', { name: 'Recomendar para el grupo' }))

    expect(await screen.findByRole('heading', { name: /Para ustedes/ })).toBeInTheDocument()
    expect(api.roomRecommendations).toHaveBeenCalledWith(7, { mode: 'ANY', freeOnly: false, maxPriceArs: null }, 15)

    const first = within(screen.getByRole('list', { name: 'Recomendaciones' })).getAllByRole('button')[0]!
    expect(within(first).getByText('Juan: encaja poco')).toBeInTheDocument()
  })

  it('si otro integrante pidió, se ve su resultado sin pedir nada', async () => {
    const api = installApi({
      myRooms: vi.fn().mockResolvedValue(ok([room({ members: [GONZA, JUAN] })])),
      room: vi.fn().mockResolvedValue(
        ok(room({ members: [GONZA, JUAN], latest: { id: 1, requestedBy: 'Juan', createdAt: new Date().toISOString(), chosen: null } }))
      ),
      latestRoomRecommendation: vi.fn().mockResolvedValue(ok(groupRecs))
    })
    renderGroup()
    await screen.findByRole('list', { name: 'Integrantes' })

    expect(await screen.findByText('Lo pidió Juan')).toBeInTheDocument()
    expect(screen.getByText('Brotato')).toBeInTheDocument()
    expect(api.roomRecommendations).not.toHaveBeenCalled()
  })

  it('"¡Jugamos este!" elige el juego y todos ven el aviso', async () => {
    const chosenRoom = room({
      members: [GONZA, JUAN],
      latest: { id: 1, requestedBy: 'Jugador de Prueba', createdAt: new Date().toISOString(), chosen: { gameId: 2, name: 'Deep Rock Galactic', chosenBy: 'Jugador de Prueba', chosenAt: new Date().toISOString() } }
    })
    const api = installApi({
      myRooms: vi.fn().mockResolvedValue(ok([room({ members: [GONZA, JUAN] })])),
      roomRecommendations: vi.fn().mockResolvedValue(ok(groupRecs)),
      chooseGame: vi.fn().mockResolvedValue(ok(chosenRoom))
    })
    renderGroup()
    await userEvent.click(await screen.findByRole('button', { name: 'Recomendar para el grupo' }))
    await userEvent.click(await screen.findByRole('button', { name: /Deep Rock Galactic/ }))

    await userEvent.click(await screen.findByRole('button', { name: '¡Jugamos este!' }))

    expect(api.chooseGame).toHaveBeenCalledWith(7, 1, 2)
    // En CI a veces tarda más de 1 s (falló así al publicar la 0.6.1).
    expect(await screen.findByText('Van a jugar Deep Rock Galactic', {}, { timeout: 5000 })).toBeInTheDocument()
  })

  it('salir pide confirmación y vuelve a la entrada', async () => {
    const api = installApi({ myRooms: vi.fn().mockResolvedValue(ok([room()])) })
    renderGroup()

    await userEvent.click(await screen.findByRole('button', { name: 'Salir de la sala' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Salir' }))

    expect(api.leaveRoom).toHaveBeenCalledWith(7)
    expect(await screen.findByRole('button', { name: 'Crear sala' })).toBeInTheDocument()
  })

  it('si la sala venció, vuelve a la entrada con un aviso', async () => {
    installApi({
      myRooms: vi.fn().mockResolvedValue(ok([room()])),
      room: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'http', status: 404, message: 'x' } })
    })
    renderGroup()
    await screen.findByRole('list', { name: 'Integrantes' })

    expect(await screen.findByText('La sala venció o se cerró.')).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Crear sala' })).toBeInTheDocument()
  })
})
