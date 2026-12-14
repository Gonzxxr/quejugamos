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
  recommendations: (filters, limit) => ipcRenderer.invoke(Channels.recommendations, filters, limit),
  myRooms: () => ipcRenderer.invoke(Channels.myRooms),
  createRoom: () => ipcRenderer.invoke(Channels.createRoom),
  joinRoom: (code) => ipcRenderer.invoke(Channels.joinRoom, code),
  room: (roomId) => ipcRenderer.invoke(Channels.room, roomId),
  leaveRoom: (roomId) => ipcRenderer.invoke(Channels.leaveRoom, roomId),
  roomRecommendations: (roomId, filters, limit) => ipcRenderer.invoke(Channels.roomRecommendations, roomId, filters, limit),
  latestRoomRecommendation: (roomId) => ipcRenderer.invoke(Channels.latestRoomRecommendation, roomId),
  chooseGame: (roomId, recommendationId, gameId) => ipcRenderer.invoke(Channels.chooseGame, roomId, recommendationId, gameId),
  copyRoomCode: (code) => ipcRenderer.invoke(Channels.copyRoomCode, code),
  localSystem: () => ipcRenderer.invoke(Channels.localSystem),
  myHardware: () => ipcRenderer.invoke(Channels.myHardware),
  saveHardware: (input) => ipcRenderer.invoke(Channels.saveHardware, input),
  forgetHardware: () => ipcRenderer.invoke(Channels.forgetHardware),
  gpuCatalog: () => ipcRenderer.invoke(Channels.gpuCatalog)
}

contextBridge.exposeInMainWorld('api', api)
contextBridge.exposeInMainWorld('platform', process.platform)
