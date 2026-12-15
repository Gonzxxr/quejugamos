import { expect, test } from '@playwright/test'
import { launchApp, openedUrls } from './electronApp'
import { startFakeBackend, type FakeBackend } from './fakeBackend'

let backend: FakeBackend

test.beforeEach(async () => {
  backend = await startFakeBackend()
})
test.afterEach(async () => backend.close())

test('"Ver en Steam" abre el juego en Steam y lo anota para la métrica', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()

  await win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button').first().click()
  await win.getByRole('dialog').getByRole('button', { name: 'Ver en Steam' }).click()

  await expect(win.getByRole('button', { name: 'Abierto en Steam' })).toBeVisible()
  expect(await openedUrls(app)).toEqual(['steam://store/1010'])
  await expect.poll(() => backend.openedGames).toEqual([10])
  await app.close()
})

test('el administrador ve la métrica con su gráfico y su tabla', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()

  await win.getByRole('button', { name: 'Métricas' }).click()
  await expect(win.getByText('60%')).toBeVisible()
  await expect(win.getByRole('list', { name: 'Referencias' })).toBeVisible()
  await win.getByRole('button', { name: 'Ver como tabla' }).click()
  await expect(win.getByRole('region', { name: 'Casos cerrados por semana' }).getByRole('table')).toContainText('Semana del')
  await expect(win.getByRole('region', { name: '¿Les gustó?' })).toContainText('No tenía con quién')
  await app.close()
})
