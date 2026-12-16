import type { UpdateState } from '../shared/api'

/** Lo que se usa de `autoUpdater` (electron-updater); se inyecta para probarlo sin Electron. */
export interface UpdaterLike {
  autoDownload: boolean
  autoInstallOnAppQuit: boolean
  on(event: 'update-available' | 'update-downloaded' | 'error', listener: (arg: { version?: string } | Error) => void): unknown
  checkForUpdates(): Promise<unknown>
  quitAndInstall(isSilent?: boolean, isForceRunAfter?: boolean): void
}

export const CHECK_EVERY_MS = 4 * 60 * 60 * 1000

/**
 * Si la app se actualiza sola desde el repo de instaladores. No en desarrollo ni en las pruebas, ni si se pidió
 * apagarlo (QJ_DISABLE_UPDATES=1), ni instalada desde la Microsoft Store: ahí la actualiza la Store, y un instalador
 * bajado de afuera no puede reemplazar un paquete de la Store.
 */
export function autoUpdateEnabled(env: { isPackaged: boolean; windowsStore?: boolean; disableFlag?: string }): boolean {
  return env.isPackaged && env.windowsStore !== true && env.disableFlag !== '1'
}

/**
 * Autoactualización (D-18): al abrir y cada 4 horas busca una versión nueva en el repo público de instaladores,
 * la baja en segundo plano y avisa a la ventana. Se instala al tocar "Reiniciar" o, si no, al cerrar la app.
 * Solo en la app instalada: en desarrollo y en las pruebas no hace nada.
 */
export class Updates {
  private state: UpdateState

  constructor(
    private readonly updater: UpdaterLike,
    currentVersion: string,
    private readonly enabled: boolean,
    private readonly notify: (state: UpdateState) => void,
    private readonly log: (message: string) => void = () => {},
    private readonly every: (fn: () => void, ms: number) => unknown = setInterval
  ) {
    this.state = { kind: 'idle', currentVersion, enabled }
  }

  start(): void {
    if (!this.enabled) return
    this.updater.autoDownload = true
    this.updater.autoInstallOnAppQuit = true
    this.updater.on('update-available', (info) => {
      this.set({ kind: 'downloading', version: versionOf(info) })
    })
    this.updater.on('update-downloaded', (info) => {
      this.set({ kind: 'ready', version: versionOf(info) })
    })
    this.updater.on('error', (e) => {
      // Sin internet o sin release: no es un problema para el usuario; se reintenta en la próxima vuelta.
      this.log(`No se pudo buscar actualizaciones: ${e instanceof Error ? e.message : String(e)}`)
      if (this.state.kind === 'downloading') this.set({ kind: 'idle' })
    })
    void this.check()
    this.every(() => void this.check(), CHECK_EVERY_MS)
  }

  current(): UpdateState {
    return this.state
  }

  /** "Reiniciar": cierra, instala y vuelve a abrir. Solo si ya está bajada. */
  install(): void {
    if (this.state.kind === 'ready') this.updater.quitAndInstall(false, true)
  }

  private async check() {
    try {
      await this.updater.checkForUpdates()
    } catch (e) {
      this.log(`No se pudo buscar actualizaciones: ${e instanceof Error ? e.message : String(e)}`)
    }
  }

  private set(next: { kind: 'idle' } | { kind: 'downloading' | 'ready'; version: string }) {
    this.state = { ...next, currentVersion: this.state.currentVersion, enabled: this.enabled } as UpdateState
    this.notify(this.state)
  }
}

function versionOf(info: { version?: string } | Error): string {
  return !(info instanceof Error) && typeof info.version === 'string' ? info.version : '?'
}
