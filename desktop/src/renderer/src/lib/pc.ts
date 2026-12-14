/**
 * El nombre de la placa de video activa, leído con WebGL (WEBGL_debug_renderer_info). Funciona igual en Windows
 * ("ANGLE (NVIDIA, NVIDIA GeForce RTX 3060 Direct3D11 ...)") y en Linux ("ANGLE (AMD, AMD Radeon RX 6600 ...)").
 * Local: no manda nada. null si no hay WebGL o es un render por software (no dice nada de la placa real).
 */
export function detectGpu(): string | null {
  try {
    const gl = document.createElement('canvas').getContext('webgl')
    if (!gl) return null
    const ext = gl.getExtension('WEBGL_debug_renderer_info')
    const renderer = String(ext ? gl.getParameter(ext.UNMASKED_RENDERER_WEBGL) : gl.getParameter(gl.RENDERER))
    if (!renderer || /swiftshader|llvmpipe|software/i.test(renderer)) return null
    return renderer.slice(0, 200)
  } catch {
    return null
  }
}

/**
 * Nombre limpio para mostrar: "ANGLE (AMD, AMD Radeon RX 6600 (radeonsi navi23 ACO), OpenGL ES 3.2)" ->
 * "AMD Radeon RX 6600". Se manda igual el texto completo (es lo que entiende el backend).
 */
export function gpuDisplayName(renderer: string | null): string | null {
  if (!renderer) return null
  let name = renderer
  const angle = /^ANGLE \((.*)\)$/.exec(name.trim())
  if (angle) {
    // ANGLE (Fabricante, Placa (driver...), API): la placa es la segunda parte.
    const parts = angle[1]!.split(/,(?![^(]*\))/).map((p) => p.trim())
    name = parts[1] ?? parts[0] ?? name
  }
  return name
    .replace(/\s*\(.*?\)\s*/g, ' ')
    .replace(/\/PCIe\/SSE2|\s+Direct3D\S*.*$/i, '')
    .replace(/^Mesa\s+/i, '')
    .replace(/\s+/g, ' ')
    .trim()
}

/** Fabricante que aparece en el nombre de la placa detectada. */
export function vendorOf(renderer: string | null): string | null {
  if (!renderer) return null
  if (/nvidia|geforce|rtx|gtx/i.test(renderer)) return 'NVIDIA'
  if (/amd|radeon|ati\b/i.test(renderer)) return 'AMD'
  if (/intel/i.test(renderer)) return 'Intel'
  return null
}

/** 16384 -> "16 GB" (el proceso principal ya redondea la RAM a la instalada). */
export function formatRam(mb: number | null): string {
  if (!mb) return 'No se pudo leer'
  return `${Math.ceil(mb / 1024)} GB`
}

/** Si el sistema ve una placa de otro fabricante que la activa (notebook con integrada y dedicada). */
export function otherGpuVendor(renderer: string | null, vendors: string[]): string | null {
  const active = vendorOf(renderer)
  return vendors.find((v) => v !== active && v !== 'Intel') ?? null
}
