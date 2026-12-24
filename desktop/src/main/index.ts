import { cpus, totalmem } from 'node:os'
import { join } from 'node:path'
import { app, BrowserWindow, clipboard, ipcMain, safeStorage, session as electronSession, shell } from 'electron'
import { Channels, Events, type MainApi } from '../shared/api'
import { Session } from './api/session'
import { AppService, STEAM_PRIVACY_URL } from './app'
import { TokenStore } from './auth/tokenStore'
import { apiUrl } from './config'
import { INVITE_PROTOCOL, Invites } from './invites'
import { autoUpdateEnabled, Updates } from './updater'
import { installedRamMb } from './ramRound'

const DEV_URL = process.env['ELECTRON_RENDERER_URL']

// En Linux, Chromium elige el llavero según el escritorio y en los que no reconoce (Hyprland, Sway...) cae a
// 'basic_text', que no es cifrado real. Se le pide libsecret (gnome-keyring, KeePassXC, ...): si no hay ninguno,
// vuelve solo a 'basic_text' y TokenStore no guarda nada.
if (process.platform === 'linux' && !app.commandLine.hasSwitch('password-store')) {
  app.commandLine.appendSwitch('password-store', 'gnome-libsecret')
}
let win: BrowserWindow | null = null

/** Trae la ventana al frente (por ejemplo, cuando llega una invitación desde el navegador). */
function showWindow() {
  if (win?.isMinimized()) win.restore()
  win?.show()
  win?.focus()
}

// Las invitaciones llegan como quejugamos://join/CODIGO. Se guarda la última: puede llegar antes de iniciar sesión.
const invites = new Invites((invite) => {
  win?.webContents.send(Events.invite, invite)
  showWindow()
})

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

function registerIpc(api: MainApi) {
  // Solo se atienden pedidos de nuestra ventana principal.
  const handle = <K extends keyof MainApi>(name: K) =>
    ipcMain.handle(Channels[name], (event, ...args: unknown[]) => {
      if (!win || event.sender !== win.webContents) throw new Error('Origen no permitido')
      return (api[name] as (...a: unknown[]) => unknown)(...args)
    })
  for (const name of Object.keys(Channels) as (keyof MainApi)[]) handle(name)
}

const PCI_VENDORS: Record<number, string> = { 0x10de: 'NVIDIA', 0x1002: 'AMD', 0x8086: 'Intel' }

/**
 * Procesador, RAM y fabricantes de las placas, leídos localmente (no se manda nada). El nombre de la placa lo lee
 * la ventana con WebGL, porque Electron en Linux solo da los identificadores PCI (D-17).
 */
async function readLocalSystem() {
  let gpuVendors: string[] = []
  try {
    const info = (await app.getGPUInfo('basic')) as { gpuDevice?: { vendorId?: number }[] }
    gpuVendors = [...new Set((info.gpuDevice ?? []).map((d) => PCI_VENDORS[d.vendorId ?? 0]).filter((v): v is string => !!v))]
  } catch {
    // Sin información de placas: la ventana igual puede detectar la activa.
  }
  return { cpu: cpus()[0]?.model.trim() || null, ramMb: installedRamMb(totalmem()), gpuVendors }
}

/**
 * Abre un juego en Steam: en el cliente si está instalado (steam://store/<id>) y si no, en la tienda web. La URL la
 * arma la app con un número validado; la ventana no puede pedir abrir cualquier cosa.
 */
async function openSteamStore(appId: string) {
  if (!/^[1-9][0-9]{0,9}$/.test(appId)) throw new Error('Juego inválido')
  try {
    await shell.openExternal(`steam://store/${appId}`)
  } catch {
    await shell.openExternal(`https://store.steampowered.com/app/${appId}/`)
  }
}

/** Solo se abren en el navegador el login y la privacidad de Steam, que arma la app; nunca algo que venga de la ventana. */
async function openInBrowser(url: string) {
  if (url === STEAM_PRIVACY_URL) return shell.openExternal(url)
  const u = new URL(url)
  if (u.origin !== new URL(apiUrl).origin) throw new Error('URL no permitida')
  await shell.openExternal(u.toString())
}

if (!app.requestSingleInstanceLock()) {
  app.quit()
} else {
  // Windows y Linux abren una segunda copia con el link en los argumentos; esa copia se cierra sola y avisa a esta.
  app.on('second-instance', (_event, argv) => {
    if (!invites.receiveFromArgv(argv)) showWindow()
  })
  // macOS entrega el link con este evento.
  app.on('open-url', (event, url) => {
    event.preventDefault()
    invites.receive(url)
  })
  // Solo en la app instalada: en desarrollo el protocolo apuntaría al ejecutable de Electron a secas. Desde la
  // Microsoft Store lo registra el paquete (electron-builder.yml, protocols).
  if (app.isPackaged && !process.windowsStore) app.setAsDefaultProtocolClient(INVITE_PROTOCOL)
  invites.receiveFromArgv(process.argv)

  void app.whenReady().then(async () => {
    lockDown()
    // Ver autoUpdateEnabled: ni en desarrollo, ni en las pruebas, ni desde la Microsoft Store.
    // electron-updater es CommonJS: según cómo lo empaquete Node, llega como export con nombre o dentro de default.
    const updaterModule = (await import('electron-updater')) as unknown as {
      autoUpdater?: import('electron-updater').AppUpdater
      default?: { autoUpdater: import('electron-updater').AppUpdater }
    }
    const autoUpdater = (updaterModule.autoUpdater ?? updaterModule.default?.autoUpdater)!
    const updates = new Updates(
      autoUpdater,
      app.getVersion(),
      autoUpdateEnabled({ isPackaged: app.isPackaged, windowsStore: process.windowsStore, disableFlag: process.env['QJ_DISABLE_UPDATES'] }),
      (state) => win?.webContents.send(Events.updateStatus, state),
      (message) => console.warn(message)
    )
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
      (text) => clipboard.writeText(text),
      readLocalSystem,
      updates,
      openSteamStore,
      invites
    )
    registerIpc(service)
    win = createWindow()
    updates.start()

    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) win = createWindow()
    })
  })

  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') app.quit()
  })
}
