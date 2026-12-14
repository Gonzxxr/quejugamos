import { motion } from 'motion/react'
import { useId } from 'react'
import { spring } from '../lib/motion'

interface Option<T extends string> {
  value: T
  label: string
}

interface Props<T extends string> {
  label: string
  options: Option<T>[]
  value: T
  onChange: (value: T) => void
}

/** Control segmentado de iOS/macOS: la pastilla se desliza a la opción elegida. */
export function SegmentedControl<T extends string>({ label, options, value, onChange }: Props<T>) {
  const id = useId()
  return (
    <div className="segmented" role="radiogroup" aria-label={label}>
      {options.map((o) => {
        const selected = o.value === value
        return (
          <button
            key={o.value}
            type="button"
            role="radio"
            aria-checked={selected}
            className={`segmented-option ${selected ? 'is-selected' : ''}`}
            onClick={() => onChange(o.value)}
          >
            {selected && <motion.span layoutId={`seg-${id}`} className="segmented-thumb" transition={spring.snappy} />}
            <span className="segmented-label">{o.label}</span>
          </button>
        )
      })}
    </div>
  )
}
