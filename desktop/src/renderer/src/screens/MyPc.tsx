import { AnimatePresence, motion } from 'motion/react'
import { Check, ChevronDown, Cpu, MemoryStick, MonitorCog, RefreshCw, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import type { GpuOption, PcHardware } from '@shared/api'
import { Button } from '../components/Button'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { useToast } from '../components/Toast'
import { api, errorMessage } from '../lib/api'
import { spring } from '../lib/motion'
import { formatRam } from '../lib/pc'
import { useSession } from '../lib/session'

/** Nivel (1 a 12) en palabras, para que no sea un número sin sentido. */
export function tierWords(tier: number | null): string {
  if (tier === null) return 'No la reconocemos'
  if (tier <= 2) return 'Básica'
  if (tier <= 4) return 'De entrada'
  if (tier <= 6) return 'Media'
  if (tier <= 8) return 'Media-alta'
  if (tier <= 10) return 'Alta'
  return 'Muy alta'
}

export function MyPc() {
  const { pc, setPc, askForPc, onApiError } = useSession()
  const toast = useToast()
  const [picking, setPicking] = useState(false)
  const [confirmForget, setConfirmForget] = useState(false)

  async function forget() {
    const r = await api().forgetHardware()
    if (r.ok) {
      setPc?.(null)
      setConfirmForget(false)
      toast('Listo: borramos los datos de tu PC.')
    } else {
      onApiError(r.error)
      toast(errorMessage(r.error))
    }
  }

  return (
    <>
      <PageHeader
        kicker="Solo con tu permiso"
        title="Tu PC"
        heading={
          <>
            Tu <span className="t-accent">PC</span>
          </>
        }
        subtitle="Para avisarte si cada juego corre en tu compu."
      />
      <div className="page-body">
        {pc === undefined && <div className="center-block"><Spinner size={22} label="Cargando" /></div>}

        {pc === null && (
          <motion.div className="notice glass" initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} transition={spring.smooth}>
            <span className="notice-icon"><MonitorCog size={26} aria-hidden="true" /></span>
            <h2 className="t-title-3">Todavía no usamos tu PC</h2>
            <p className="secondary t-callout">Si nos dejás ver tu placa, procesador y memoria, te avisamos qué juegos corren y cuáles pueden andar justo.</p>
            <Button variant="primary" onClick={() => askForPc?.()}>Usar mi PC</Button>
          </motion.div>
        )}

        {pc && (
          <>
            <ul className="pc-cards">
              <PcCard icon={<MonitorCog size={22} />} label="Placa de video" value={pc.gpuName ?? 'No la reconocemos'}
                detail={pc.gpuManual ? 'Elegida a mano' : pc.detectedGpus[0] ?? null} level={tierWords(pc.gpuTier)} index={0} />
              <PcCard icon={<Cpu size={22} />} label="Procesador" value={pc.cpu ?? 'No se pudo leer'} detail={null}
                level={pc.cpuTier === null ? 'No lo reconocemos' : tierWords(pc.cpuTier)} index={1} />
              <PcCard icon={<MemoryStick size={22} />} label="Memoria" value={formatRam(pc.ramMb)} detail={null} level={null} index={2} />
            </ul>

            {pc.gpuName === null && (
              <p className="pc-note t-callout">No reconocimos tu placa. Elegila de la lista para que podamos avisarte qué corre.</p>
            )}

            <div className="pc-actions">
              <Button variant="secondary" icon={<RefreshCw />} onClick={() => askForPc?.()}>Volver a detectar</Button>
              <Button variant="secondary" icon={<ChevronDown />} onClick={() => setPicking((v) => !v)} aria-expanded={picking}>
                Elegir placa a mano
              </Button>
              <AnimatePresence mode="wait" initial={false}>
                {confirmForget ? (
                  <motion.span key="confirm" className="leave-confirm" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
                    <span className="t-callout secondary">¿Borrar los datos de tu PC?</span>
                    <Button variant="plain" onClick={() => setConfirmForget(false)}>Cancelar</Button>
                    <Button variant="secondary" className="is-destructive" onClick={() => void forget()}>Borrar</Button>
                  </motion.span>
                ) : (
                  <motion.span key="forget" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
                    <Button variant="plain" className="is-destructive" icon={<Trash2 />} onClick={() => setConfirmForget(true)}>
                      Dejar de usar mi PC
                    </Button>
                  </motion.span>
                )}
              </AnimatePresence>
            </div>

            <AnimatePresence>
              {picking && (
                <motion.div initial={{ opacity: 0, height: 0 }} animate={{ opacity: 1, height: 'auto' }} exit={{ opacity: 0, height: 0 }} transition={spring.smooth} style={{ overflow: 'hidden' }}>
                  <GpuPicker current={pc} onPicked={(next) => { setPc?.(next); setPicking(false); toast('Listo: usamos la placa que elegiste.') }} />
                </motion.div>
              )}
            </AnimatePresence>

            <p className="pc-foot t-footnote secondary">
              Los niveles son aproximados (no son fps): comparamos tu placa con lo mínimo que pide cada juego en Steam.
            </p>
          </>
        )}
      </div>
    </>
  )
}

function PcCard({ icon, label, value, detail, level, index }: {
  icon: React.ReactNode; label: string; value: string; detail: string | null; level: string | null; index: number
}) {
  return (
    <motion.li className="pc-card glass" initial={{ opacity: 0, y: 14 }} animate={{ opacity: 1, y: 0 }} transition={{ ...spring.smooth, delay: index * 0.06 }}>
      <span className="pc-card-icon" aria-hidden="true">{icon}</span>
      <span className="t-footnote secondary pc-card-label">{label}</span>
      <span className="t-title-3 pc-card-value">{value}</span>
      {level && <span className="pc-level t-footnote">{level}</span>}
      {detail && <span className="t-footnote secondary pc-card-detail" title={detail}>{detail}</span>}
    </motion.li>
  )
}

/** Lista de la tabla, agrupada por fabricante, para corregir la detección. */
function GpuPicker({ current, onPicked }: { current: PcHardware; onPicked: (pc: PcHardware) => void }) {
  const { onApiError } = useSession()
  const toast = useToast()
  const [options, setOptions] = useState<GpuOption[] | null>(null)
  const [query, setQuery] = useState('')
  const [saving, setSaving] = useState<string | null>(null)

  useEffect(() => {
    void api().gpuCatalog().then((r) => {
      if (r.ok) setOptions(r.data)
      else onApiError(r.error)
    })
  }, [onApiError])

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase()
    return (options ?? []).filter((o) => !q || o.name.toLowerCase().includes(q) || o.vendor.toLowerCase().includes(q)).reverse()
  }, [options, query])

  async function pick(option: GpuOption) {
    setSaving(option.name)
    const r = await api().saveHardware({ gpus: current.detectedGpus, cpu: current.cpu, ramMb: current.ramMb, chosenGpu: option.name })
    setSaving(null)
    if (r.ok) onPicked(r.data)
    else {
      onApiError(r.error)
      toast(errorMessage(r.error))
    }
  }

  return (
    <div className="gpu-picker glass">
      <input
        className="gpu-search t-body"
        placeholder="Buscar: 1060, RX 580, Iris Xe…"
        aria-label="Buscar placa"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        autoFocus
      />
      {options === null ? (
        <div className="center-block"><Spinner size={18} label="Cargando placas" /></div>
      ) : (
        <ul className="gpu-list" aria-label="Placas">
          {filtered.map((o) => (
            <li key={o.name}>
              <button type="button" className="gpu-option" onClick={() => void pick(o)} disabled={saving !== null}>
                <span className="gpu-vendor t-footnote">{o.vendor}</span>
                <span className="t-callout gpu-name">{o.name}</span>
                <span className="t-footnote secondary">{tierWords(o.tier)}</span>
                {saving === o.name ? <Spinner size={14} /> : current.gpuManual && current.gpuName === o.name ? <Check size={16} aria-hidden="true" /> : null}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
