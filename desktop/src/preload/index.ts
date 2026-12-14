import { contextBridge, ipcRenderer } from 'electron'
import { Channels, type QueJugamosApi } from '../shared/api'

// Lista cerrada: la ventana no recibe ipcRenderer ni nada genérico, solo estas funciones.
const api: QueJugamosApi = {
  session: () => ipcRenderer.invoke(Channels.session),
  login: () => ipcRenderer.invoke(Channels.login),
  cancelLogin: () => ipcRenderer.invoke(Channels.cancelLogin),
  logout: () => ipcRenderer.invoke(Channels.logout),
  sessionPersists: () => ipcRenderer.invoke(Channels.sessionPersists),
  library: () => ipcRenderer.invoke(Channels.library),
  syncLibrary: () => ipcRenderer.invoke(Channels.syncLibrary),
  recommendations: (filters, limit) => ipcRenderer.invoke(Channels.recommendations, filters, limit)
}

contextBridge.exposeInMainWorld('api', api)
contextBridge.exposeInMainWorld('platform', process.platform)
