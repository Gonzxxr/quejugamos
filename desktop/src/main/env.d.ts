/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** URL del backend fijada al compilar (ver config.ts). Vacía en desarrollo. */
  readonly MAIN_VITE_API_URL?: string
}
