import { afterEach, describe, expect, it } from 'vitest'
import type { FeedbackAnswer } from '../shared/api'
import { AppService, isFeedbackAnswer } from './app'
import { Session } from './api/session'
import { TokenStore } from './auth/tokenStore'
import { fakeBackend, json } from './test/fakeBackend'
import { memoryBox, tempFile } from './test/memoryBox'

let backend: Awaited<ReturnType<typeof fakeBackend>>
afterEach(async () => backend?.close())

/** `pending`: lo que responde el backend a la pregunta pendiente (undefined = 204, sin pregunta). */
async function service(pending?: unknown) {
  backend = await fakeBackend((req, res) => {
    if (req.path === '/api/v1/me/feedback/pending') {
      if (pending === undefined) {
        res.writeHead(204)
        res.end()
        return
      }
      json(res, 200, pending)
      return
    }
    res.writeHead(204)
    res.end()
  })
  const session = new Session(backend.url, new TokenStore(memoryBox(), tempFile()))
  await session.adopt({ accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900 })
  return new AppService(session, { apiUrl: backend.url, openExternal: async () => {} }, () => true, () => {}, () => {})
}

describe('¿Les gustó? (D-26)', () => {
  it('sin pregunta pendiente (204) devuelve null', async () => {
    const s = await service()
    expect(await s.pendingFeedback()).toEqual({ ok: true, data: null })
  })

  it('con pregunta, la devuelve tal cual', async () => {
    const hades = { gameId: 42, gameName: 'Hades', coverUrl: null, question: 'LIKED', minutesPlayed: 200 }
    const s = await service(hades)
    expect(await s.pendingFeedback()).toEqual({ ok: true, data: hades })
  })

  it('manda la respuesta y el "Ahora no" al backend', async () => {
    const s = await service()
    expect((await s.answerFeedback(42, 'LOVED')).ok).toBe(true)
    expect(backend.requests.at(-1)).toMatchObject({ method: 'POST', path: '/api/v1/me/feedback', body: { gameId: 42, answer: 'LOVED' } })

    expect((await s.snoozeFeedback(42)).ok).toBe(true)
    expect(backend.requests.at(-1)).toMatchObject({ method: 'POST', path: '/api/v1/me/feedback/snooze', body: { gameId: 42 } })
  })

  it('no reenvía respuestas inventadas ni ids raros que mande la ventana', async () => {
    const s = await service()
    const before = backend.requests.length
    for (const bad of ['LOVE', 'loved', '', 'DROP TABLE', 42, null] as unknown as FeedbackAnswer[]) {
      expect((await s.answerFeedback(42, bad)).ok).toBe(false)
    }
    for (const id of [0, -1, 1.5, Number.NaN, '42' as unknown as number]) {
      expect((await s.answerFeedback(id, 'LOVED')).ok).toBe(false)
      expect((await s.snoozeFeedback(id)).ok).toBe(false)
    }
    expect(backend.requests.length).toBe(before)
  })

  it('acepta exactamente las diez respuestas del backend', () => {
    const all = ['LOVED', 'OK', 'NOT_FOR_ME', 'NOT_BOUGHT', 'TOO_EXPENSIVE', 'NO_ONE', 'DOESNT_RUN', 'CHANGED_MIND', 'OTHER', 'DECLINED']
    expect(all.every(isFeedbackAnswer)).toBe(true)
    expect(isFeedbackAnswer('toString')).toBe(false)
  })
})
