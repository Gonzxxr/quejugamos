import { readFile, rm, writeFile } from 'node:fs/promises'

/** Lo que se usa de `safeStorage` de Electron; se inyecta para poder probarlo sin Electron. */
export interface SecretBox {
  isEncryptionAvailable(): boolean
  /** En Linux: 'gnome_libsecret', 'kwallet', ... o 'basic_text' si no hay llavero (eso NO es cifrado real). */
  getSelectedStorageBackend?(): string
  encryptString(plain: string): Buffer
  decryptString(encrypted: Buffer): string
}

/**
 * Guarda el token de refresco cifrado con el llavero del sistema. El token de acceso nunca se guarda en disco.
 *
 * Si el sistema no tiene llavero (en Linux `safeStorage` cae a 'basic_text', una clave fija en el código de
 * Chromium), guardarlo sería casi texto plano: en ese caso no se guarda y hay que entrar cada vez que se abre la app.
 */
export class TokenStore {
  constructor(
    private readonly box: SecretBox,
    private readonly file: string
  ) {}

  canPersist(): boolean {
    if (!this.box.isEncryptionAvailable()) return false
    const backend = this.box.getSelectedStorageBackend?.()
    return backend !== 'basic_text' && backend !== 'unknown'
  }

  async load(): Promise<string | null> {
    if (!this.canPersist()) return null
    try {
      return this.box.decryptString(await readFile(this.file))
    } catch {
      // No existe, o se cifró con otro llavero: se descarta.
      await this.clear()
      return null
    }
  }

  async save(refreshToken: string): Promise<void> {
    if (!this.canPersist()) return
    await writeFile(this.file, this.box.encryptString(refreshToken), { mode: 0o600 })
  }

  async clear(): Promise<void> {
    await rm(this.file, { force: true })
  }
}
