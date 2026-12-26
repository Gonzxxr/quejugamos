import { expect, test } from '@playwright/test'
import { launchApp } from './electronApp'
import { startFakeBackend, type FakeBackend } from './fakeBackend'

let backend: FakeBackend

test.beforeEach(async () => {
  backend = await startFakeBackend()
})
test.afterEach(async () => backend.close())

test('una cuenta sin juegos elige tres (uno buscándolo) y las recomendaciones cambian', async () => {
  backend.withoutGames()
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()

  await expect(win.getByRole('heading', { name: 'Elegí tres juegos que te gustan' })).toBeVisible()
  await expect(win.getByRole('button', { name: 'Listo' })).toBeDisabled()
  await win.getByRole('button', { name: 'Hades', exact: true }).click()
  await win.getByRole('button', { name: 'Stardew Valley', exact: true }).click()
  await win.getByRole('textbox', { name: 'Buscar un juego' }).fill('celes')
  await win.getByRole('button', { name: 'Celeste', exact: true }).click()
  await win.getByRole('button', { name: 'Listo' }).click()

  await expect(win.getByText('Porque te gusta Hades').first()).toBeVisible()
  await expect(win.getByText('Hades, Stardew Valley, Celeste')).toBeVisible()
  expect(backend.favorites()).toEqual(['Hades', 'Stardew Valley', 'Celeste'])

  await win.getByRole('button', { name: 'Cambiar' }).click()
  await win.getByRole('button', { name: 'Sacar Celeste' }).click()
  await win.getByRole('button', { name: 'Terraria', exact: true }).click()
  await win.getByRole('button', { name: 'Listo' }).click()
  await expect(win.getByText('Hades, Stardew Valley, Terraria')).toBeVisible()
  await app.close()
})

test('con el perfil privado, primero la guía y abajo "Mientras tanto"', async () => {
  backend.withoutGames()
  backend.steamProfile(true)
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()

  const guide = win.getByRole('heading', { name: 'Tu perfil de Steam es privado' })
  const pick = win.getByRole('heading', { name: 'Mientras tanto, elegí tres juegos que te gustan' })
  await expect(guide).toBeVisible()
  await expect(pick).toBeVisible()
  expect((await guide.boundingBox())!.y).toBeLessThan((await pick.boundingBox())!.y)
  await app.close()
})
