import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { PendingFeedback, Result } from '@shared/api'
import { installApi, ok } from '../test/fakeApi'
import { FeedbackCard, THANKS_MS } from './FeedbackCard'
import { ToastProvider } from './Toast'

const HADES_LIKED: PendingFeedback = { gameId: 42, gameName: 'Hades', coverUrl: null, question: 'LIKED', minutesPlayed: 200 }
const HADES_WHY_NOT: PendingFeedback = { ...HADES_LIKED, question: 'WHY_NOT', minutesPlayed: 0 }

function renderCard() {
  return render(
    <ToastProvider>
      <FeedbackCard />
    </ToastProvider>
  )
}

afterEach(() => {
  vi.useRealTimers()
})

describe('¿Les gustó?', () => {
  it('sin pregunta pendiente no muestra nada', async () => {
    const api = installApi()
    renderCard()
    await waitFor(() => expect(api.pendingFeedback).toHaveBeenCalled())
    expect(screen.queryByRole('region')).not.toBeInTheDocument()
  })

  it('si llegó a las 2 horas pregunta si le gustó, con las horas', async () => {
    installApi({ pendingFeedback: vi.fn().mockResolvedValue(ok(HADES_LIKED)) })
    renderCard()

    const card = await screen.findByRole('region', { name: '¿Te gustó Hades?' })
    expect(within(card).getByText('Le dedicaste 3,3 h desde que lo elegiste')).toBeInTheDocument()
    const answers = within(card).getByRole('group', { name: '¿Te gustó Hades?' })
    expect(within(answers).getAllByRole('button').map((b) => b.textContent)).toEqual(['Me encantó', 'Estuvo bien', 'No era para mí'])
    expect(within(card).queryByRole('button', { name: 'Prefiero no responder' })).not.toBeInTheDocument()
  })

  it('responder manda la respuesta, agradece y se cierra', async () => {
    const api = installApi({ pendingFeedback: vi.fn().mockResolvedValue(ok(HADES_LIKED)) })
    renderCard()

    await userEvent.click(await screen.findByRole('button', { name: 'Me encantó' }))
    expect(api.answerFeedback).toHaveBeenCalledWith(42, 'LOVED')
    const thanks = await screen.findByText('¡Gracias! Lo tenemos en cuenta.')
    // El foco no se pierde cuando desaparecen los botones: queda en el agradecimiento.
    expect(thanks).toHaveFocus()
    await waitFor(() => expect(screen.queryByRole('region')).not.toBeInTheDocument(), { timeout: THANKS_MS + 2000 })
  })

  it('si no llegó pregunta qué pasó, y se puede no responder', async () => {
    const api = installApi({ pendingFeedback: vi.fn().mockResolvedValue(ok(HADES_WHY_NOT)) })
    renderCard()

    const card = await screen.findByRole('region', { name: 'No llegaste a jugar Hades. ¿Qué pasó?' })
    expect(within(card).getByText('Si querés contarnos, nos ayuda a recomendarte mejor.')).toBeInTheDocument()
    expect(within(card).getByRole('button', { name: 'No tenía con quién' })).toBeInTheDocument()

    await userEvent.click(within(card).getByRole('button', { name: 'Prefiero no responder' }))
    expect(api.answerFeedback).toHaveBeenCalledWith(42, 'DECLINED')
    // Sin "¡Gracias!": no contestó nada, la tarjeta simplemente se va.
    expect(screen.queryByText('¡Gracias! Lo tenemos en cuenta.')).not.toBeInTheDocument()
    await waitFor(() => expect(screen.queryByRole('region')).not.toBeInTheDocument())
  })

  it('"Ahora no" la pospone y la cierra', async () => {
    const api = installApi({ pendingFeedback: vi.fn().mockResolvedValue(ok(HADES_LIKED)) })
    renderCard()

    await userEvent.click(await screen.findByRole('button', { name: 'Ahora no' }))
    expect(api.snoozeFeedback).toHaveBeenCalledWith(42)
    expect(api.answerFeedback).not.toHaveBeenCalled()
    await waitFor(() => expect(screen.queryByRole('region')).not.toBeInTheDocument())
  })

  it('si falla al mandar, avisa y la deja para reintentar', async () => {
    const failed: Result<void> = { ok: false, error: { kind: 'offline' } }
    const api = installApi({
      pendingFeedback: vi.fn().mockResolvedValue(ok(HADES_LIKED)),
      answerFeedback: vi.fn().mockResolvedValueOnce(failed).mockResolvedValueOnce(ok(undefined))
    })
    renderCard()

    await userEvent.click(await screen.findByRole('button', { name: 'Estuvo bien' }))
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('No pudimos conectar con QuéJugamos'))
    const retry = screen.getByRole('button', { name: 'Estuvo bien' })
    expect(retry).toBeEnabled()

    await userEvent.click(retry)
    expect(api.answerFeedback).toHaveBeenCalledTimes(2)
    expect(await screen.findByText('¡Gracias! Lo tenemos en cuenta.')).toBeInTheDocument()
  })

  it('mientras manda, no se puede tocar otra respuesta', async () => {
    let finish: (r: Result<void>) => void = () => {}
    installApi({
      pendingFeedback: vi.fn().mockResolvedValue(ok(HADES_LIKED)),
      answerFeedback: vi.fn().mockReturnValue(new Promise<Result<void>>((resolve) => (finish = resolve)))
    })
    renderCard()

    await userEvent.click(await screen.findByRole('button', { name: 'Me encantó' }))
    expect(screen.getByRole('button', { name: 'No era para mí' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Ahora no' })).toBeDisabled()
    await act(async () => finish(ok(undefined)))
  })

  it('si no se puede traer la pregunta, no muestra nada ni molesta', async () => {
    installApi({ pendingFeedback: vi.fn().mockResolvedValue({ ok: false, error: { kind: 'offline' } }) })
    renderCard()
    await new Promise((r) => setTimeout(r, 50))
    expect(screen.queryByRole('region')).not.toBeInTheDocument()
    expect(screen.getByRole('status')).toBeEmptyDOMElement()
  })
})
