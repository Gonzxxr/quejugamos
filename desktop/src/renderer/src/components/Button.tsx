import { motion, type HTMLMotionProps } from 'motion/react'
import type { ReactNode } from 'react'
import { spring } from '../lib/motion'

type Variant = 'primary' | 'secondary' | 'plain' | 'light' | 'danger'

interface Props extends Omit<HTMLMotionProps<'button'>, 'children'> {
  variant?: Variant
  size?: 'md' | 'lg'
  icon?: ReactNode
  children?: ReactNode
}

/** Botón con respuesta física al presionar (se hunde un poco con un resorte). */
export function Button({ variant = 'secondary', size = 'md', icon, children, className = '', ...rest }: Props) {
  return (
    <motion.button
      type="button"
      className={`btn btn-${variant} btn-${size} ${className}`}
      whileTap={rest.disabled ? undefined : { scale: 0.96 }}
      transition={spring.snappy}
      {...rest}
    >
      {icon && <span className="btn-icon" aria-hidden="true">{icon}</span>}
      {children && <span>{children}</span>}
    </motion.button>
  )
}
