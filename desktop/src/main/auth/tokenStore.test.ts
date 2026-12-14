import { readFile, writeFile } from 'node:fs/promises'
import { existsSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { memoryBox, tempFile } from '../test/memoryBox'
import { TokenStore } from './tokenStore'

describe('TokenStore', () => {
  it('guarda el token cifrado y lo recupera', async () => {
    const file = tempFile()
    const store = new TokenStore(memoryBox(), file)

    await store.save('refresh-1')

    expect((await readFile(file)).toString()).not.toContain('refresh-1')
    expect(await new TokenStore(memoryBox(), file).load()).toBe('refresh-1')
  })

  it('sin llavero real (basic_text de Linux) no guarda nada en disco', async () => {
    const file = tempFile()
    const store = new TokenStore(memoryBox('basic_text'), file)

    await store.save('refresh-1')

    expect(store.canPersist()).toBe(false)
    expect(existsSync(file)).toBe(false)
    expect(await store.load()).toBeNull()
  })

  it('sin cifrado disponible tampoco guarda', () => {
    expect(new TokenStore(memoryBox('gnome_libsecret', false), tempFile()).canPersist()).toBe(false)
  })

  it('un archivo que no se puede descifrar se descarta', async () => {
    const file = tempFile()
    await writeFile(file, 'basura')

    expect(await new TokenStore(memoryBox(), file).load()).toBeNull()
    expect(existsSync(file)).toBe(false)
  })

  it('clear borra el archivo', async () => {
    const file = tempFile()
    const store = new TokenStore(memoryBox(), file)
    await store.save('x')

    await store.clear()

    expect(existsSync(file)).toBe(false)
  })
})
