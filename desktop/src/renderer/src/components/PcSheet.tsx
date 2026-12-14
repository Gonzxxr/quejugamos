import { AnimatePresence, motion } from 'motion/react'
import { Cpu, MemoryStick, MonitorCog, ShieldCheck } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { LocalSystem, PcHardware } from '@shared/api'
import { api, errorMessage } from '../lib/api'
import { spring } from '../lib/motion'
import { detectGpu, formatRam, gpuDisplayName, otherGpuVendor } from '../lib/pc'
import { Button } from './Button'
import { Spinner } from './Spinner'

interface Props {
  open: boolean
  onClose: () => void
  onSaved: (pc: PcHardware) => void
}

/**
 * Hoja de permiso (D-17): muestra exactamente lo que se va a mandar antes de mandarlo. La detección es local; nada
 * sale de la PC hasta tocar "Usar mi PC".
 */
export function PcSheet({ open, onClose, onSaved }: Props) {
  return <AnimatePresence>{open && <Sheet onClose={onClose} onSaved={onSaved} />}</AnimatePresence>
}

function Sheet({ onClose, onSaved }: Omit<Props, 'open'>) {
  const [gpu, setGpu] = useState<string | null>(null)
  const [system, setSystem] = useState<LocalSystem | null>(null)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    setGpu(detectGpu())
    void api().localSystem().then(setSystem)
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onClose()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  async function save() {
    setSaving(true)
    setError(null)
    const r = await api().saveHardware({ gpus: gpu ? [gpu] : [], cpu: system?.cpu ?? null, ramMb: system?.ramMb ?? null })
    setSaving(false)
    if (r.ok) onSaved(r.data)
    else setError(errorMessage(r.error))
  }

  const other = system ? otherGpuVendor(gpu, system.gpuVendors) : null

  return (
    <div className="detail-layer">
      <motion.div className="detail-scrim" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onClick={onClose} />
      <motion.section
        className="pc-sheet glass"
        role="dialog"
        aria-modal="true"
        aria-labelledby="pc-sheet-title"
        initial={{ opacity: 0, y: 40, scale: 0.96 }}
        animate={{ opacity: 1, y: 0, scale: 1 }}
        exit={{ opacity: 0, y: 24, scale: 0.98, transition: { duration: 0.18 } }}
        transition={spring.smooth}
      >
        <span className="pc-sheet-icon" aria-hidden="true"><MonitorCog size={30} /></span>
        <h2 id="pc-sheet-title" className="t-title-2">¿Usamos tu PC para recomendarte?</h2>
        <p className="t-body secondary pc-sheet-lead">
          Así te avisamos si cada juego corre en tu compu. Lo que no corre se muestra igual, con un aviso.
        </p>

        <h3 className="t-headline pc-sheet-what">Mandamos solo esto</h3>
        {system ? (
          <ul className="pc-specs" aria-label="Lo que se manda">
            <li>
              <MonitorCog size={18} aria-hidden="true" />
              <span className="secondary t-callout">Placa de video</span>
              <span className="t-callout pc-spec-value" title={gpu ?? undefined}>{gpuDisplayName(gpu) ?? 'No se pudo detectar'}</span>
            </li>
            <li>
              <Cpu size={18} aria-hidden="true" />
              <span className="secondary t-callout">Procesador</span>
              <span className="t-callout pc-spec-value">{system.cpu ?? 'No se pudo leer'}</span>
            </li>
            <li>
              <MemoryStick size={18} aria-hidden="true" />
              <span className="secondary t-callout">Memoria</span>
              <span className="t-callout pc-spec-value">{formatRam(system.ramMb)}</span>
            </li>
          </ul>
        ) : (
          <div className="pc-specs-loading"><Spinner size={18} label="Revisando tu PC" /></div>
        )}
        {other && (
          <p className="pc-note t-footnote">
            Tu PC también tiene una placa {other}. Si es la que usás para jugar, después la elegís en Mi PC.
          </p>
        )}

        <AnimatePresence>
          {error && (
            <motion.p role="alert" className="t-callout pc-error" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
              {error}
            </motion.p>
          )}
        </AnimatePresence>

        <div className="pc-sheet-actions">
          <Button variant="plain" onClick={onClose}>Ahora no</Button>
          <Button variant="primary" size="lg" onClick={() => void save()} disabled={!system || saving} icon={saving ? <Spinner size={16} /> : undefined}>
            Usar mi PC
          </Button>
        </div>
        <p className="pc-sheet-foot t-footnote secondary">
          <ShieldCheck size={13} aria-hidden="true" />
          Nada más de tu PC. Podés corregirlo o borrarlo cuando quieras en Mi PC.
        </p>
      </motion.section>
    </div>
  )
}
