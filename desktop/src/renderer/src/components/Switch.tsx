import { motion } from 'motion/react'
import { spring } from '../lib/motion'

interface Props {
  label: string
  checked: boolean
  onChange: (checked: boolean) => void
}

/** Interruptor estilo iOS, con su etiqueta clickeable. */
export function Switch({ label, checked, onChange }: Props) {
  return (
    <button type="button" role="switch" aria-checked={checked} className="switch" onClick={() => onChange(!checked)}>
      <span className="switch-label t-callout">{label}</span>
      <span className={`switch-track ${checked ? 'is-on' : ''}`} aria-hidden="true">
        <motion.span className="switch-knob" layout transition={spring.snappy} />
      </span>
    </button>
  )
}
