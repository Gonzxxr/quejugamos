import { expect, test } from '@playwright/test'
import { launchApp } from './electronApp'
import { startFakeBackend, type FakeBackend } from './fakeBackend'

let backend: FakeBackend

test.beforeEach(async () => {
  backend = await startFakeBackend()
})
test.afterEach(async () => backend.close())

test('entrar, ver recomendaciones, filtrar, abrir el detalle, la biblioteca y salir', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()

  // Login: el "navegador" sigue la redirección hasta el loopback de la app.
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await expect(win.getByRole('heading', { name: /Qué jugamos hoy/ })).toBeVisible()
  await expect(win.getByText('Jugador de Prueba')).toBeVisible()
  expect(backend.calls).toContain('POST /api/v1/auth/token')

  // Tres tarjetas, con el precio en pesos y sin repetirlo en los motivos.
  const cards = win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button')
  await expect(cards).toHaveCount(3)
  await expect(cards.first()).toContainText('Brotato')
  await expect(cards.first()).toContainText('$ 6.038')
  await expect(cards.first()).not.toContainText('con impuestos')

  // Detalle con los tags; Escape lo cierra.
  await cards.first().click()
  const dialog = win.getByRole('dialog', { name: 'Brotato' })
  await expect(dialog).toContainText('Bullet Hell')
  await win.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)

  // Filtros.
  await win.getByRole('radio', { name: 'Cooperativo' }).click()
  await expect(cards.first()).toContainText('Deep Rock Galactic')
  await win.getByRole('radio', { name: '$ 10.000' }).click()
  await expect(cards).toHaveCount(1)
  await expect(cards.first()).toContainText('Brotato')
  await win.getByRole('switch', { name: 'Solo gratis' }).click()
  await expect(cards.first()).toContainText('Shooter Gratis')
  await expect(win.getByText('Solo encontramos un juego gratis nuevo')).toBeVisible()

  // Biblioteca y sincronizar (la segunda vez el backend pide esperar).
  await win.getByRole('button', { name: 'Juegos' }).click()
  await expect(win.getByText('3 juegos · 703 h jugadas')).toBeVisible()
  await expect(win.getByRole('region', { name: 'Jugado hace poco' })).toContainText('Vampire Survivors')
  await win.getByRole('button', { name: 'Sincronizar' }).click()
  await expect(win.getByRole('button', { name: 'Sincronizando…' })).toBeDisabled()

  // Salir.
  await win.getByRole('button', { name: 'Tu cuenta' }).click()
  await win.getByRole('button', { name: 'Cerrar sesión' }).click()
  await expect(win.getByRole('button', { name: 'Entrar con Steam' })).toBeVisible()
  expect(backend.calls).toContain('POST /api/v1/auth/logout')

  await app.close()
})

test('borrar la cuenta: hay que escribir la palabra, y vuelve al inicio sin sesión guardada', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await win.getByRole('button', { name: 'Tu cuenta' }).click()
  await win.getByRole('button', { name: 'Borrar mi cuenta' }).click()

  const remove = win.getByRole('button', { name: 'Borrar para siempre' })
  await expect(remove).toBeDisabled()
  await win.getByRole('textbox').fill('borrar')
  expect(backend.calls).not.toContain('DELETE /api/v1/me')
  await remove.click()

  await expect(win.getByRole('button', { name: 'Entrar con Steam' })).toBeVisible()
  await expect(win.getByText('Borramos tu cuenta y tus datos.')).toBeVisible()
  expect(backend.calls).toContain('DELETE /api/v1/me')

  await win.reload()
  await expect(win.getByRole('button', { name: 'Entrar con Steam' })).toBeVisible()
  await app.close()
})

test('la ventana no tiene acceso a Node ni a los tokens', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  await expect(win.getByRole('heading', { name: /Qué jugamos hoy/ })).toBeVisible()

  const exposed = await win.evaluate(() => ({
    require: typeof (globalThis as { require?: unknown }).require,
    process: typeof (globalThis as { process?: unknown }).process,
    apiKeys: Object.keys(window.api).sort(),
    storage: JSON.stringify({ ...localStorage }) + JSON.stringify({ ...sessionStorage })
  }))

  expect(exposed.require).toBe('undefined')
  expect(exposed.process).toBe('undefined')
  // Lista explícita a propósito: sumar una función a la ventana tiene que ser una decisión revisada.
  // D-26 sumó pendingFeedback, answerFeedback y snoozeFeedback: solo ids numéricos y respuestas de una lista cerrada.
  // D-27 sumó copyInviteLink, pendingInvite, dismissInvite y onInvite: el link lo arma el proceso principal y el que
  // llega de afuera se valida ahí; la ventana solo recibe un código y un número ya revisados. El paso 2 sumó
  // invitables, inviteToRoom, myInvites, acceptInvite y declineInvite: solo ids enteros positivos.
  // D-46 sumó deleteAccount: sin parámetros, siempre borra la cuenta de la sesión abierta.
  // D-47 sumó setRoomFilters; D-48, syncProgress y openSteamPrivacy (abre una dirección fija, sin parámetros).
  // D-50 sumó favorites, saveFavorites, gameSuggestions y searchGames: ids enteros (de 3 a 10) y un texto corto, escapado.
  expect(exposed.apiKeys).toEqual([
    'acceptInvite', 'adminMetrics', 'answerFeedback', 'cancelLogin', 'chooseGame', 'copyInviteLink', 'copyRoomCode',
    'createRoom', 'declineInvite', 'deleteAccount', 'dismissInvite', 'favorites', 'forgetHardware',
    'gameSuggestions', 'gpuCatalog', 'installUpdate', 'invitables',
    'inviteToRoom', 'joinRoom', 'latestRoomRecommendation', 'leaveRoom', 'library', 'localSystem', 'login', 'logout',
    'myHardware', 'myInvites', 'myRooms', 'onInvite', 'onUpdateStatus', 'openGame', 'openSteamPrivacy', 'pendingFeedback', 'pendingInvite',
    'recommendations',
    'room', 'roomRecommendations', 'saveFavorites', 'saveHardware', 'searchGames', 'session', 'sessionPersists', 'setRoomFilters', 'snoozeFeedback', 'styles',
    'syncLibrary', 'syncProgress', 'updateStatus'
  ])
  expect(exposed.storage).not.toContain('e2e-')
  await app.close()
})

test('la app no navega a otro sitio ni abre ventanas', async () => {
  const app = await launchApp(backend.url)
  const win = await app.firstWindow()
  const before = win.url()

  await win.evaluate(() => {
    window.open('https://example.com')
    window.location.href = 'https://example.com'
  })
  await win.waitForTimeout(500)

  expect(app.windows()).toHaveLength(1)
  expect(win.url()).toBe(before)
  await app.close()
})
