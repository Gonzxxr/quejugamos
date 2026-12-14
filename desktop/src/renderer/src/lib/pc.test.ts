import { describe, expect, it } from 'vitest'
import { formatRam, gpuDisplayName, otherGpuVendor } from './pc'

describe('nombres de placa para mostrar', () => {
  it('limpia lo que informa WebGL en cada sistema', () => {
    expect(gpuDisplayName('ANGLE (AMD, AMD Radeon RX 6600 (radeonsi navi23 ACO), OpenGL ES 3.2)')).toBe('AMD Radeon RX 6600')
    expect(gpuDisplayName('ANGLE (NVIDIA, NVIDIA GeForce RTX 3060 Direct3D11 vs_5_0 ps_5_0, D3D11)')).toBe('NVIDIA GeForce RTX 3060')
    expect(gpuDisplayName('NVIDIA GeForce GTX 1650/PCIe/SSE2')).toBe('NVIDIA GeForce GTX 1650')
    expect(gpuDisplayName('Mesa Intel(R) UHD Graphics 620 (KBL GT2)')).toBe('Intel UHD Graphics 620')
    expect(gpuDisplayName(null)).toBeNull()
  })
})

describe('RAM', () => {
  it('se muestra en GB enteros', () => {
    expect(formatRam(16384)).toBe('16 GB')
    expect(formatRam(null)).toBe('No se pudo leer')
  })
})

describe('segunda placa', () => {
  it('avisa una dedicada que no es la activa, pero no la integrada de Intel', () => {
    expect(otherGpuVendor('ANGLE (Intel, Intel(R) UHD Graphics 630 ...)', ['Intel', 'NVIDIA'])).toBe('NVIDIA')
    expect(otherGpuVendor('ANGLE (NVIDIA, NVIDIA GeForce RTX 3060 ...)', ['Intel', 'NVIDIA'])).toBeNull()
  })
})
