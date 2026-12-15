import { expect, test } from '@playwright/test'
import { launchApp } from './electronApp'
import { startFakeBackend, type FakeBackend } from './fakeBackend'

let backend: FakeBackend

test.beforeEach(async () => {
  backend = await startFakeBackend()
})
test.afterEach(async () => backend.close())

test('"¿Te gustó?": responder lo manda, agradece y la tarjeta se va', async () => {
  backend.askFeedback('LIKED')
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()

  const card = win.getByRole('region', { name: '¿Te gustó Brotato?' })
  await expect(card).toBeVisible()
  await card.getByRole('button', { name: 'Me encantó' }).click()

  await expect(win.getByText('¡Gracias! Lo tenemos en cuenta.')).toBeVisible()
  await expect(card).toBeHidden()
  expect(backend.feedbackAnswers).toEqual([{ gameId: 10, answer: 'LOVED' }])
  // Las recomendaciones siguen ahí, debajo.
  await expect(win.getByRole('list', { name: 'Recomendaciones' })).toBeVisible()
  await app.close()
})

test('"¿Qué pasó?" se puede dejar sin responder, con el teclado', async () => {
  backend.askFeedback('WHY_NOT')
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()

  const card = win.getByRole('region', { name: 'No llegaste a jugar Brotato. ¿Qué pasó?' })
  await expect(card).toBeVisible()
  await card.getByRole('button', { name: 'Prefiero no responder' }).focus()
  await win.keyboard.press('Enter')

  await expect(card).toBeHidden()
  expect(backend.feedbackAnswers).toEqual([{ gameId: 10, answer: 'DECLINED' }])
  await app.close()
})
