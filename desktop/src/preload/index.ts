import { contextBridge, ipcRenderer } from 'electron'
import { Channels, Events, type Invite, type QueJugamosApi, type UpdateState } from '../shared/api'

// Lista cerrada: la ventana no recibe ipcRenderer ni nada genérico, solo estas funciones.
const api: QueJugamosApi = {
  session: () => ipcRenderer.invoke(Channels.session),
  login: () => ipcRenderer.invoke(Channels.login),
  cancelLogin: () => ipcRenderer.invoke(Channels.cancelLogin),
  logout: () => ipcRenderer.invoke(Channels.logout),
  deleteAccount: () => ipcRenderer.invoke(Channels.deleteAccount),
  sessionPersists: () => ipcRenderer.invoke(Channels.sessionPersists),
  library: () => ipcRenderer.invoke(Channels.library),
  syncLibrary: () => ipcRenderer.invoke(Channels.syncLibrary),
  syncProgress: () => ipcRenderer.invoke(Channels.syncProgress),
  openSteamPrivacy: () => ipcRenderer.invoke(Channels.openSteamPrivacy),
  setRoomFilters: (roomId, filters) => ipcRenderer.invoke(Channels.setRoomFilters, roomId, filters),
  recommendations: (filters, limit) => ipcRenderer.invoke(Channels.recommendations, filters, limit),
  favorites: () => ipcRenderer.invoke(Channels.favorites),
  saveFavorites: (gameIds) => ipcRenderer.invoke(Channels.saveFavorites, gameIds),
  gameSuggestions: () => ipcRenderer.invoke(Channels.gameSuggestions),
  searchGames: (query) => ipcRenderer.invoke(Channels.searchGames, query),
  myRooms: () => ipcRenderer.invoke(Channels.myRooms),
  createRoom: () => ipcRenderer.invoke(Channels.createRoom),
  joinRoom: (code, invitedBy) => ipcRenderer.invoke(Channels.joinRoom, code, invitedBy),
  room: (roomId) => ipcRenderer.invoke(Channels.room, roomId),
  leaveRoom: (roomId) => ipcRenderer.invoke(Channels.leaveRoom, roomId),
  roomRecommendations: (roomId, filters, limit) => ipcRenderer.invoke(Channels.roomRecommendations, roomId, filters, limit),
  latestRoomRecommendation: (roomId) => ipcRenderer.invoke(Channels.latestRoomRecommendation, roomId),
  chooseGame: (roomId, recommendationId, gameId) => ipcRenderer.invoke(Channels.chooseGame, roomId, recommendationId, gameId),
  copyRoomCode: (code) => ipcRenderer.invoke(Channels.copyRoomCode, code),
  copyInviteLink: (code) => ipcRenderer.invoke(Channels.copyInviteLink, code),
  pendingInvite: () => ipcRenderer.invoke(Channels.pendingInvite),
  dismissInvite: () => ipcRenderer.invoke(Channels.dismissInvite),
  invitables: (roomId) => ipcRenderer.invoke(Channels.invitables, roomId),
  inviteToRoom: (roomId, userId) => ipcRenderer.invoke(Channels.inviteToRoom, roomId, userId),
  myInvites: () => ipcRenderer.invoke(Channels.myInvites),
  acceptInvite: (inviteId) => ipcRenderer.invoke(Channels.acceptInvite, inviteId),
  declineInvite: (inviteId) => ipcRenderer.invoke(Channels.declineInvite, inviteId),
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
  },
  onInvite: (listener) => {
    const handler = (_event: unknown, invite: Invite) => listener(invite)
    ipcRenderer.on(Events.invite, handler)
    return () => ipcRenderer.removeListener(Events.invite, handler)
  }
}

contextBridge.exposeInMainWorld('api', api)
contextBridge.exposeInMainWorld('platform', process.platform)
