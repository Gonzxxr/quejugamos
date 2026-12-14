import { mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import type { SecretBox } from '../auth/tokenStore'

/** "Cifrado" reversible para tests; `backend` simula lo que reporta safeStorage. */
export function memoryBox(backend = 'gnome_libsecret', available = true): SecretBox {
  return {
    isEncryptionAvailable: () => available,
    getSelectedStorageBackend: () => backend,
    encryptString: (s) => Buffer.from(`enc:${Buffer.from(s).toString('base64')}`),
    decryptString: (b) => {
      const t = b.toString()
      if (!t.startsWith('enc:')) throw new Error('no se puede descifrar')
      return Buffer.from(t.slice(4), 'base64').toString()
    }
  }
}

export function tempFile(name = 'session.bin'): string {
  return join(mkdtempSync(join(tmpdir(), 'qj-test-')), name)
}
