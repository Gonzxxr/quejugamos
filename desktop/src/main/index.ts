import { join } from 'node:path'
import { app, BrowserWindow, clipboard, ipcMain, safeStorage, session as electronSession, shell } from 'electron'
import { Channels, type QueJugamosApi } from '../shared/api'
import { Session } from './api/session'
import { AppService } from './app'
import { TokenStore } from './auth/tokenStore'
import { apiUrl } from './config'

const DEV_URL = process.env['ELECTRON_RENDERER_URL']

// En Linux, Chromium elige el llavero según el escritorio y en los que no reconoce (Hyprland, Sway...) cae a
// 'basic_text', que no es cifrado real. Se le pide libsecret (gnome-keyring, KeePassXC, ...): si no hay ninguno,
// vuelve solo a 'basic_text' y TokenStore no guarda nada.
if (process.platform === 'linux' && !app.commandLine.hasSwitch('password-store')) {
  app.commandLine.appendSwitch('password-store', 'gnome-libsecret')
}
let win: BrowserWindow | null = null

function createWindow(): BrowserWindow {
  const w = new BrowserWindow({
    width: 1240,
    height: 820,
    minWidth: 960,
    minHeight: 640,
    show: false,
    title: 'QuéJugamos',
    backgroundColor: '#000000',
    // Barra de título integrada al contenido, como en las apps de macOS. En Windows y Linux quedan los
    // botones del sistema dibujados sobre la ventana.
    titleBarStyle: 'hidden',
    ...(process.platform === 'darwin'
      ? { trafficLightPosition: { x: 20, y: 20 } }
      : { titleBarOverlay: { color: '#00000000', symbolColor: '#ffffff', height: 52 } }),
    webPreferences: {
      preload: join(import.meta.dirname, '../preload/index.cjs'),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      webSecurity: true,
      spellcheck: false
    }
  })
  w.once('ready-to-show', () => w.show())
  if (DEV_URL) void w.loadURL(DEV_URL)
  else void w.loadFile(join(import.meta.dirname, '../renderer/index.html'))
  return w
}

/** La ventana solo muestra la app: no navega a otro lado, no abre ventanas y no pide permisos. */
function lockDown() {
  app.on('web-contents-created', (_e, contents) => {
    contents.setWindowOpenHandler(() => ({ action: 'deny' }))
    contents.on('will-navigate', (event, url) => {
      if (!(DEV_URL && url.startsWith(DEV_URL))) event.preventDefault()
    })
    contents.on('will-attach-webview', (event) => event.preventDefault())
  })
  electronSession.defaultSession.setPermissionRequestHandler((_wc, _perm, callback) => callback(false))
  electronSession.defaultSession.setPermissionCheckHandler(() => false)
}

function registerIpc(api: QueJugamosApi) {
  // Solo se atienden pedidos de nuestra ventana principal.
  const handle = <K extends keyof QueJugamosApi>(name: K) =>
    ipcMain.handle(Channels[name], (event, ...args: unknown[]) => {
      if (!win || event.sender !== win.webContents) throw new Error('Origen no permitido')
      return (api[name] as (...a: unknown[]) => unknown)(...args)
    })
  for (const name of Object.keys(Channels) as (keyof QueJugamosApi)[]) handle(name)
}

/** Solo se abren en el navegador las URLs que arma la app (el login), nunca algo que venga de la ventana. */
async function openInBrowser(url: string) {
  const u = new URL(url)
  if (u.origin !== new URL(apiUrl).origin) throw new Error('URL no permitida')
  await shell.openExternal(u.toString())
}

if (!app.requestSingleInstanceLock()) {
  app.quit()
} else {
  app.on('second-instance', () => {
    if (win?.isMinimized()) win.restore()
    win?.focus()
  })

  void app.whenReady().then(() => {
    lockDown()
    const store = new TokenStore(safeStorage, join(app.getPath('userData'), 'session.bin'))
    const service = new AppService(
      new Session(apiUrl, store),
      { apiUrl, openExternal: openInBrowser },
      () => store.canPersist(),
      () => {
        if (win?.isMinimized()) win.restore()
        win?.show()
        win?.focus()
      },
      (text) => clipboard.writeText(text)
    )
    registerIpc(service)
    win = createWindow()

    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) win = createWindow()
    })
  })

  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') app.quit()
  })
}
