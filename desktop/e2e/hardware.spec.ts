import { expect, test } from '@playwright/test'
import { launchApp } from './electronApp'
import { startFakeBackend, type FakeBackend } from './fakeBackend'

let backend: FakeBackend

test.beforeEach(async () => {
  backend = await startFakeBackend()
})
test.afterEach(async () => backend.close())

test('con permiso, la app usa la PC: avisa lo que no corre y el interruptor lo saca', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()

  // Sin permiso no se manda nada de la PC.
  await expect(win.getByText('¿Corre en tu PC?')).toBeVisible()
  expect(backend.calls).not.toContain('PUT /api/v1/me/hardware')

  await win.getByRole('note').getByRole('button', { name: 'Usar mi PC' }).click()
  const sheet = win.getByRole('dialog', { name: '¿Usamos tu PC para recomendarte?' })
  await expect(sheet.getByRole('list', { name: 'Lo que se manda' })).toBeVisible()
  await sheet.getByRole('button', { name: 'Usar mi PC' }).click()
  expect(backend.calls).toContain('PUT /api/v1/me/hardware')

  // Lo que no corre se muestra con aviso.
  const cards = win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button')
  await expect(cards.nth(1)).toContainText('Tu PC no llega')
  await expect(cards.first()).toContainText('Corre en tu PC')

  // "Solo lo que corre" lo saca.
  await win.getByRole('switch', { name: 'Solo lo que corre' }).click()
  await expect(cards).toHaveCount(2)
  await expect(win.getByText('Tu PC no llega')).toHaveCount(0)

  // Mi PC: se puede borrar.
  await win.getByRole('button', { name: 'Mi PC' }).click()
  await win.getByRole('button', { name: 'Dejar de usar mi PC' }).click()
  await win.getByRole('button', { name: 'Borrar' }).click()
  await expect(win.getByText('Todavía no usamos tu PC')).toBeVisible()
  expect(backend.calls).toContain('DELETE /api/v1/me/hardware')
  await app.close()
})
