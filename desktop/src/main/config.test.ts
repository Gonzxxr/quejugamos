import { describe, expect, it } from 'vitest'
import { resolveApiUrl } from './config'

describe('resolveApiUrl', () => {
  it('por defecto usa el backend local', () => {
    expect(resolveApiUrl(undefined)).toBe('http://localhost:8080')
  })

  it('acepta https y http local', () => {
    expect(resolveApiUrl('https://api.quejugamos.app/')).toBe('https://api.quejugamos.app')
    expect(resolveApiUrl('http://127.0.0.1:9000')).toBe('http://127.0.0.1:9000')
  })

  it('rechaza http a un servidor remoto (los tokens viajarían sin cifrar)', () => {
    expect(() => resolveApiUrl('http://example.com')).toThrow()
  })
})
