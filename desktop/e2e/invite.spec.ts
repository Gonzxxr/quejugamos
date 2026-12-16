import { expect, test } from '@playwright/test'
import { launchApp } from './electronApp'
import { startFakeBackend, type FakeBackend } from './fakeBackend'

let backend: FakeBackend

test.beforeEach(async () => {
  backend = await startFakeBackend(undefined, 1)
})
test.afterEach(async () => backend.close())

test('abrir la app con un link de invitación: espera al login, pregunta y entra a la sala', async () => {
  const app = await launchApp(backend.url, ['quejugamos://join/K7M2QX?de=2'])
  const win = await app.firstWindow()

  // Antes de iniciar sesión no se muestra nada de la sala.
  await expect(win.getByRole('button', { name: 'Entrar con Steam' })).toBeVisible()
  await expect(win.getByRole('dialog')).toHaveCount(0)

  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  const dialog = win.getByRole('dialog', { name: 'Te invitaron a una sala' })
  await expect(dialog).toContainText('K7M2QX')
  // Nunca se entra solo.
  expect(backend.joinBodies).toHaveLength(0)

  await dialog.getByRole('button', { name: 'Entrar a la sala' }).click()

  await expect(win.getByLabel('Código K 7 M 2 Q X')).toBeVisible()
  await expect(win.getByRole('list', { name: 'Integrantes' })).toContainText('Juan')
  expect(backend.joinBodies).toEqual([{ code: 'K7M2QX', invitedBy: 2 }])
  await app.close()
})

test('un link que llega con la app abierta (segunda copia) aparece al instante', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await expect(win.getByRole('heading', { name: /Qué jugamos hoy/ })).toBeVisible()

  // Windows y Linux abren otra copia con el link; Electron se la entrega a la que ya estaba abierta.
  await app.evaluate(({ app: electronApp }) => {
    electronApp.emit('second-instance', {}, ['quejugamos', 'quejugamos://join/K7M2QX'], '')
  })

  await expect(win.getByRole('dialog', { name: 'Te invitaron a una sala' })).toContainText('K7M2QX')
  await win.getByRole('button', { name: 'Ahora no' }).click()
  await expect(win.getByRole('dialog')).toHaveCount(0)
  expect(backend.joinBodies).toHaveLength(0)
  await app.close()
})

test('un argumento que no es una invitación no muestra nada', async () => {
  const app = await launchApp(backend.url, ['quejugamos://join/MAL', 'https://example.com/join/K7M2QX'])
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()

  await expect(win.getByRole('heading', { name: /Qué jugamos hoy/ })).toBeVisible()
  await expect(win.getByRole('dialog')).toHaveCount(0)
  await app.close()
})

test('el botón "Copiar link" arma el link con la dirección del backend y mi id', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  // El portapapeles de Electron se lee en el proceso principal.
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await win.getByRole('button', { name: 'Grupo' }).click()
  await win.getByRole('button', { name: 'Crear sala' }).click()
  await expect(win.getByLabel('Código K 7 M 2 Q X')).toBeVisible()

  await win.getByRole('button', { name: 'Copiar link' }).click()
  await expect(win.getByRole('button', { name: 'Link copiado' })).toBeVisible()

  const copied = await app.evaluate(({ clipboard }) => clipboard.readText())
  expect(copied).toMatch(new RegExp(`^${backend.url}/unirme/K7M2QX\\?de=\\d+$`))
  await app.close()
})
