import { contextBridge, ipcRenderer } from 'electron'
import { Channels, Events, type QueJugamosApi, type UpdateState } from '../shared/api'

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
  gpuCatalog: () => ipcRenderer.invoke(Channels.gpuCatalog),
  updateStatus: () => ipcRenderer.invoke(Channels.updateStatus),
  openGame: (recommendationId, gameId, steamAppId) => ipcRenderer.invoke(Channels.openGame, recommendationId, gameId, steamAppId),
  adminMetrics: () => ipcRenderer.invoke(Channels.adminMetrics),
  pendingFeedback: () => ipcRenderer.invoke(Channels.pendingFeedback),
  answerFeedback: (gameId, answer) => ipcRenderer.invoke(Channels.answerFeedback, gameId, answer),
  snoozeFeedback: (gameId) => ipcRenderer.invoke(Channels.snoozeFeedback, gameId),
  styles: () => ipcRenderer.invoke(Channels.styles),
  installUpdate: () => ipcRenderer.invoke(Channels.installUpdate),
  onUpdateStatus: (listener) => {
    // Se le pasa a la ventana solo el estado, nunca el evento de IPC (que da acceso a ipcRenderer).
    const handler = (_event: unknown, state: UpdateState) => listener(state)
    ipcRenderer.on(Events.updateStatus, handler)
    return () => ipcRenderer.removeListener(Events.updateStatus, handler)
  }
}

contextBridge.exposeInMainWorld('api', api)
contextBridge.exposeInMainWorld('platform', process.platform)
