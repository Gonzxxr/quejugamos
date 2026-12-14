import { AnimatePresence, motion } from 'motion/react'

/**
 * Fondo de la ventana: la portada destacada, enorme y desenfocada, como en Apple Music y Apple TV.
 * Sin imagen, un degradé de color que se mueve lento.
 */
export function AmbientBackground({ image }: { image: string | null }) {
  return (
    <div className="ambient" aria-hidden="true">
      <div className="ambient-mesh" />
      <AnimatePresence>
        {image && (
          <motion.img
            key={image}
            src={image}
            alt=""
            className="ambient-image"
            initial={{ opacity: 0, scale: 1.15 }}
            animate={{ opacity: 0.5, scale: 1.25 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 1.2, ease: [0.22, 1, 0.36, 1] }}
          />
        )}
      </AnimatePresence>
      <div className="ambient-veil" />
    </div>
  )
}
