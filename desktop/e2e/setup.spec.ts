import { expect, test } from '@playwright/test'
import { launchApp, openedUrls } from './electronApp'
import { startFakeBackend, type FakeBackend } from './fakeBackend'

let backend: FakeBackend

test.beforeEach(async () => {
  backend = await startFakeBackend()
})
test.afterEach(async () => backend.close())

test('con el perfil privado guía, abre Steam y al cambiarlo sigue solo', async () => {
  backend.steamProfile(true)
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()

  await expect(win.getByRole('heading', { name: 'Tu perfil de Steam es privado' })).toBeVisible()
  await win.getByRole('button', { name: 'Abrir Steam' }).click()
  await expect.poll(() => openedUrls(app)).toContain('https://steamcommunity.com/my/edit/settings')

  backend.steamProfile(false)
  await win.getByRole('button', { name: 'Ya lo cambié' }).click()

  await expect(win.getByText(/¡Listo! Encontramos/)).toBeVisible()
  await expect(win.getByRole('heading', { name: 'Tu perfil de Steam es privado' })).toHaveCount(0)
  await app.close()
})

test('la primera vez espera la biblioteca, dice el lugar en la fila y entra sola', async () => {
  backend.waitingLibrary(240)
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await expect(win.getByText(/Estás en la fila: 240 personas/)).toBeVisible()

  backend.waitingLibrary(null)

  await expect(win.getByText(/¡Listo! Encontramos/)).toBeVisible({ timeout: 15_000 })
  await expect(win.getByText(/Estás en la fila/)).toHaveCount(0)
  await app.close()
})
