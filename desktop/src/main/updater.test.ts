import { EventEmitter } from 'node:events'
import { describe, expect, it, vi } from 'vitest'
import type { UpdateState } from '../shared/api'
import { autoUpdateEnabled, CHECK_EVERY_MS, Updates, type UpdaterLike } from './updater'

function fakeUpdater() {
  const em = new EventEmitter()
  const u = Object.assign(em, {
    autoDownload: false,
    autoInstallOnAppQuit: false,
    checkForUpdates: vi.fn().mockResolvedValue(null),
    quitAndInstall: vi.fn()
  })
  return u as typeof u & UpdaterLike
}

describe('Updates', () => {
  it('en desarrollo no busca nada', () => {
    const u = fakeUpdater()
    new Updates(u, '0.1.0', false, vi.fn()).start()
    expect(u.checkForUpdates).not.toHaveBeenCalled()
  })

  it('en la app instalada busca al abrir y cada 4 horas, y baja sola', () => {
    const u = fakeUpdater()
    const every = vi.fn()
    new Updates(u, '0.1.0', true, vi.fn(), vi.fn(), every).start()

    expect(u.checkForUpdates).toHaveBeenCalledTimes(1)
    expect(every).toHaveBeenCalledWith(expect.any(Function), CHECK_EVERY_MS)
    expect(u.autoDownload).toBe(true)
    expect(u.autoInstallOnAppQuit).toBe(true)
  })

  it('avisa a la ventana mientras baja y cuando está lista', () => {
    const u = fakeUpdater()
    const seen: UpdateState[] = []
    const updates = new Updates(u, '0.1.0', true, (s) => seen.push(s), vi.fn(), vi.fn())
    updates.start()

    u.emit('update-available', { version: '0.1.1' })
    u.emit('update-downloaded', { version: '0.1.1' })

    expect(seen.map((s) => s.kind)).toEqual(['downloading', 'ready'])
    expect(updates.current()).toEqual({ kind: 'ready', version: '0.1.1', currentVersion: '0.1.0', enabled: true })
  })

  it('"Reiniciar" instala solo si ya está bajada', () => {
    const u = fakeUpdater()
    const updates = new Updates(u, '0.1.0', true, vi.fn(), vi.fn(), vi.fn())
    updates.start()

    updates.install()
    expect(u.quitAndInstall).not.toHaveBeenCalled()

    u.emit('update-downloaded', { version: '0.1.1' })
    updates.install()
    expect(u.quitAndInstall).toHaveBeenCalledWith(false, true)
  })

  it('sin internet no rompe nada: lo anota y sigue', async () => {
    const u = fakeUpdater()
    u.checkForUpdates.mockRejectedValue(new Error('net::ERR_INTERNET_DISCONNECTED'))
    const log = vi.fn()
    const updates = new Updates(u, '0.1.0', true, vi.fn(), log, vi.fn())
    updates.start()
    u.emit('error', new Error('otra cosa'))
    await new Promise((r) => setTimeout(r, 0))

    expect(log).toHaveBeenCalledWith(expect.stringContaining('ERR_INTERNET_DISCONNECTED'))
    expect(updates.current().kind).toBe('idle')
  })
})

describe('autoUpdateEnabled', () => {
  it('solo en la app instalada fuera de la Store', () => {
    expect(autoUpdateEnabled({ isPackaged: true })).toBe(true)
    expect(autoUpdateEnabled({ isPackaged: true, windowsStore: false })).toBe(true)
  })

  it('nunca en desarrollo, con QJ_DISABLE_UPDATES=1 ni desde la Microsoft Store', () => {
    expect(autoUpdateEnabled({ isPackaged: false })).toBe(false)
    expect(autoUpdateEnabled({ isPackaged: true, disableFlag: '1' })).toBe(false)
    expect(autoUpdateEnabled({ isPackaged: true, windowsStore: true })).toBe(false)
  })
})
