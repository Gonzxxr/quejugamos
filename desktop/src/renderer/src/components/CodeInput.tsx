import { motion } from 'motion/react'
import { useRef, type ClipboardEvent, type KeyboardEvent } from 'react'
import { spring } from '../lib/motion'

/** Mismo alfabeto que el backend: sin 0/O ni 1/I/L, para que no se confundan al dictarlo. */
const ALLOWED = /[A-HJ-KM-NP-Z2-9]/
export const CODE_LENGTH = 6

interface Props {
  value: string
  onChange: (value: string) => void
  /** Se llama al completar los 6 caracteres (escribiendo o pegando). */
  onComplete?: (code: string) => void
  invalid?: boolean
  disabled?: boolean
}

function clean(text: string): string {
  return [...text.toUpperCase()].filter((c) => ALLOWED.test(c)).join('').slice(0, CODE_LENGTH)
}

/**
 * Seis casillas como las de los códigos de verificación: saltan solas a la siguiente, Borrar vuelve a la anterior
 * y se puede pegar el código entero en cualquiera. Si el código es incorrecto, las casillas tiemblan.
 */
export function CodeInput({ value, onChange, onComplete, invalid = false, disabled = false }: Props) {
  const refs = useRef<(HTMLInputElement | null)[]>([])
  // El valor más reciente: al mover el foco, la casilla nueva todavía ve el render anterior.
  const current = useRef(value)
  current.current = value
  const chars = [...value.padEnd(CODE_LENGTH, ' ')].slice(0, CODE_LENGTH)

  function set(next: string, focusIndex: number) {
    current.current = next
    onChange(next)
    refs.current[Math.min(focusIndex, CODE_LENGTH - 1)]?.focus()
    if (next.length === CODE_LENGTH) onComplete?.(next)
  }

  function onInput(i: number, raw: string) {
    const typed = clean(raw)
    if (!typed) return
    // Si se escribe en una casilla del medio, se reemplaza desde ahí.
    const next = (current.current.slice(0, i) + typed).slice(0, CODE_LENGTH)
    set(next, next.length)
  }

  function onKeyDown(i: number, e: KeyboardEvent<HTMLInputElement>) {
    if (e.key === 'Backspace') {
      e.preventDefault()
      const v = current.current
      const cut = v.length > i ? i : i - 1
      if (cut < 0) return
      current.current = v.slice(0, cut)
      onChange(current.current)
      refs.current[cut]?.focus()
    } else if (e.key === 'ArrowLeft') {
      refs.current[Math.max(0, i - 1)]?.focus()
    } else if (e.key === 'ArrowRight') {
      refs.current[Math.min(current.current.length, i + 1, CODE_LENGTH - 1)]?.focus()
    }
  }

  function onPaste(e: ClipboardEvent<HTMLInputElement>) {
    e.preventDefault()
    const pasted = clean(e.clipboardData.getData('text'))
    if (pasted) set(pasted, pasted.length)
  }

  return (
    <motion.div
      className={`code-input ${invalid ? 'is-invalid' : ''}`}
      role="group"
      aria-label="Código de la sala"
      animate={invalid ? { x: [0, -10, 9, -6, 4, 0] } : { x: 0 }}
      transition={invalid ? { duration: 0.42 } : spring.snappy}
    >
      {chars.map((c, i) => (
        <input
          key={i}
          ref={(el) => {
            refs.current[i] = el
          }}
          className={`code-cell ${c.trim() ? 'is-filled' : ''}`}
          value={c.trim()}
          // El cursor siempre va a la primera casilla vacía.
          onFocus={() => {
            const len = current.current.length
            if (i > len) refs.current[len]?.focus()
          }}
          onChange={(e) => onInput(i, e.target.value.slice(-1) || e.target.value)}
          onKeyDown={(e) => onKeyDown(i, e)}
          onPaste={onPaste}
          inputMode="text"
          autoCapitalize="characters"
          autoComplete="off"
          spellCheck={false}
          maxLength={2}
          disabled={disabled}
          aria-label={`Carácter ${i + 1} de ${CODE_LENGTH}`}
          aria-invalid={invalid || undefined}
        />
      ))}
    </motion.div>
  )
}
