import { expect, test } from '@playwright/test'
import { launchApp } from './electronApp'
import { startFakeBackend, type FakeBackend } from './fakeBackend'

let backend: FakeBackend

test.beforeEach(async () => {
  // El amigo entra a la sala después de la primera consulta (cada 3 s, como en la app real).
  backend = await startFakeBackend(undefined, 1)
})
test.afterEach(async () => backend.close())

test('crear una sala, ver entrar a un amigo, recomendar para los dos y elegir', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await win.getByRole('button', { name: 'Grupo' }).click()

  await win.getByRole('button', { name: 'Crear sala' }).click()
  await expect(win.getByLabel('Código K 7 M 2 Q X')).toBeVisible()
  await expect(win.getByRole('button', { name: 'Recomendar para el grupo' })).toBeDisabled()

  // Juan entra desde su app: aparece solo, sin recargar.
  const members = win.getByRole('list', { name: 'Integrantes' })
  await expect(members).toContainText('Juan', { timeout: 10_000 })

  await win.getByRole('button', { name: 'Recomendar para el grupo' }).click()
  await expect(win.getByRole('heading', { name: 'Para ustedes' })).toBeVisible()
  const cards = win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button')
  await expect(cards).toHaveCount(3)
  await expect(cards.first()).toContainText('Juan: encaja')

  await cards.nth(1).click()
  await win.getByRole('button', { name: '¡Jugamos este!' }).click()
  await win.keyboard.press('Escape')
  await expect(win.getByText('Van a jugar Counter-Strike: Source')).toBeVisible()

  await win.getByRole('button', { name: 'Salir de la sala' }).click()
  await win.getByRole('button', { name: 'Salir', exact: true }).click()
  await expect(win.getByRole('button', { name: 'Crear sala' })).toBeVisible()
  await app.close()
})

test('lo que elige el amigo desde su app se ve en la mía', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await win.getByRole('button', { name: 'Grupo' }).click()
  await win.getByRole('button', { name: 'Crear sala' }).click()
  await expect(win.getByRole('list', { name: 'Integrantes' })).toContainText('Juan', { timeout: 10_000 })
  await win.getByRole('button', { name: 'Recomendar para el grupo' }).click()
  await expect(win.getByRole('heading', { name: 'Para ustedes' })).toBeVisible()

  backend.friendChooses(10)

  await expect(win.getByText('Van a jugar Brotato')).toBeVisible({ timeout: 10_000 })
  await expect(win.getByText('lo eligió Juan', { exact: false })).toBeVisible()
  await app.close()
})

test('un código que no existe se avisa en la misma pantalla', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await win.getByRole('button', { name: 'Grupo' }).click()

  await win.getByLabel('Carácter 1 de 6').click()
  await win.keyboard.type('abcdef')

  await expect(win.getByRole('alert')).toContainText('No encontramos esa sala')
  await app.close()
})

test('los filtros son de la sala: el mío le llega y el suyo aparece solo', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await win.getByRole('button', { name: 'Grupo' }).click()
  await win.getByRole('button', { name: 'Crear sala' }).click()
  await expect(win.getByRole('list', { name: 'Integrantes' })).toContainText('Juan', { timeout: 10_000 })

  await win.getByRole('radio', { name: 'Cooperativo' }).click()
  await expect.poll(() => backend.roomFilters()?.['mode']).toBe('COOP')

  backend.friendFilters({ mode: 'COOP', styles: ['ROGUELIKE'] })

  await expect(win.getByText('Juan eligió Roguelike')).toBeVisible({ timeout: 10_000 })
  await expect(win.getByRole('button', { name: 'Roguelike' })).toHaveAttribute('aria-pressed', 'true')
  await expect(win.getByRole('radio', { name: 'Cooperativo' })).toBeChecked()
  await app.close()
})
