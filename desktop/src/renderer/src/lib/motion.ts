import type { Transition } from 'motion/react'

/**
 * Resortes de la app. Una sola fuente para que todo se mueva con la misma física.
 * - snappy: respuesta a una acción (botones, controles, cambiar de pestaña).
 * - smooth: entradas de contenido y cambios de tamaño.
 * - bouncy: algo que "llega" y merece atención (la tarjeta abierta, un éxito).
 */
export const spring = {
  snappy: { type: 'spring', stiffness: 520, damping: 38, mass: 0.9 },
  smooth: { type: 'spring', stiffness: 260, damping: 32, mass: 1 },
  bouncy: { type: 'spring', stiffness: 380, damping: 24, mass: 1 }
} satisfies Record<string, Transition>

/** Entrada escalonada para listas y grillas. */
export const stagger = (i: number, step = 0.045, max = 0.5) => ({
  ...spring.smooth,
  delay: Math.min(i * step, max)
})
