import { AnimatePresence, motion, useReducedMotion } from 'motion/react'
import { Check, ChevronDown, ExternalLink, MousePointer2, RefreshCw } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import type { LinkedAccount, Me, SyncProgress } from '@shared/api'
import { api, errorMessage } from '../lib/api'
import { formatCount } from '../lib/format'
import { spring } from '../lib/motion'
import { useSession } from '../lib/session'
import { usePolling } from '../lib/usePolling'
import { Button } from './Button'
import { Spinner } from './Spinner'
import { useToast } from './Toast'

const POLL_MS = 2000
/** Con mucha fila no hace falta preguntar tan seguido. */
const LONG_QUEUE_POLL_MS = 10_000
const LONG_QUEUE = 30
/** Después de abrir Steam, cada cuánto se fija solo si ya es público, y hasta cuándo. */
const WATCH_EVERY_MS = 20_000
const WATCH_FOR_MS = 10 * 60_000

export const steamAccount = (me: Me | null): LinkedAccount | undefined => me?.accounts.find((a) => a.provider === 'STEAM')

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

/**
 * Lo que falta para tener la biblioteca (D-48): esperarla la primera vez, o poner público el perfil de Steam. Con la
 * biblioteca al día no muestra nada.
 */
export function SteamSetup({ onLongQueue }: { onLongQueue?: (long: boolean) => void }) {
  const { me } = useSession()
  const toast = useToast()
  const visibility = steamAccount(me)?.profileVisibility
  const step = visibility === 'UNKNOWN' ? 'waiting' : visibility === 'PRIVATE' ? 'private' : null
  const before = useRef(step)

  useEffect(() => {
    if (before.current && !step && visibility === 'PUBLIC') {
      void api()
        .library()
        .then((r) => {
          if (r.ok && r.data.length > 0) toast(`¡Listo! Encontramos ${formatCount(r.data.length)} ${r.data.length === 1 ? 'juego' : 'juegos'}.`, 'success')
        })
    }
    before.current = step
  }, [step, visibility, toast])

  return (
    <AnimatePresence mode="wait" initial={false}>
      {step && (
        <motion.section
          key={step}
          className="setup"
          aria-labelledby="setup-title"
          initial={{ opacity: 0, y: 16 }}
          animate={{ opacity: 1, y: 0 }}
          exit={{ opacity: 0, scale: 0.98, transition: { duration: 0.18 } }}
          transition={spring.smooth}
        >
          {step === 'waiting' ? <Waiting onLongQueue={onLongQueue} /> : <PrivateGuide />}
        </motion.section>
      )}
    </AnimatePresence>
  )
}

// ---------------------------------------------------------------------------------------------------------------
// La primera biblioteca

function Waiting({ onLongQueue }: { onLongQueue?: (long: boolean) => void }) {
  const { refreshMe, onApiError } = useSession()
  const [progress, setProgress] = useState<SyncProgress | null>(null)
  const [problem, setProblem] = useState<string | null>(null)
  /** Terminó pero mis datos no cambiaron: si se repite, hay que ofrecer reintentar en vez de girar para siempre. */
  const idle = useRef(0)
  const long = (progress?.ahead ?? 0) >= LONG_QUEUE

  const look = useCallback(async () => {
    const r = await api().syncProgress()
    // Sin conexión un momento: se sigue preguntando.
    if (!r.ok) return onApiError(r.error)
    setProgress(r.data)
    if (r.data.state === 'IDLE') {
      await refreshMe?.()
      if (++idle.current >= 3) setProblem('No pudimos traer tus juegos.')
    } else if (r.data.state === 'FAILED') {
      setProblem('Steam no nos respondió.')
    }
  }, [refreshMe, onApiError])

  useEffect(() => {
    void look()
  }, [look])
  usePolling(look, long ? LONG_QUEUE_POLL_MS : POLL_MS, problem === null)
  useEffect(() => onLongQueue?.(long || problem !== null), [long, problem, onLongQueue])

  async function retry() {
    const r = await api().syncLibrary()
    if (!r.ok) return setProblem(errorMessage(r.error))
    idle.current = 0
    setProgress(null)
    setProblem(null)
  }

  return (
    <div className="setup-waiting">
      <Deck still={problem !== null} />
      <div>
        <h2 id="setup-title" className="t-title-2">{problem ?? 'Trayendo tus juegos de Steam'}</h2>
        {problem ? (
          <div className="setup-actions">
            <Button variant="primary" onClick={() => void retry()}>Reintentar</Button>
          </div>
        ) : (
          <p className="t-body secondary" role="status">{queueText(progress?.ahead ?? 0)}</p>
        )}
      </div>
    </div>
  )
}

/** Steam deja pedir más o menos una biblioteca por segundo. */
export function queueText(ahead: number): string {
  if (ahead < 5) return 'Tarda unos segundos.'
  const minutes = Math.ceil(ahead / 60)
  return `Estás en la fila: ${formatCount(ahead)} personas antes que vos. ${minutes === 1 ? 'Falta alrededor de un minuto' : `Faltan unos ${formatCount(minutes)} minutos`}.`
}

/** Tres tapas que se van barajando. */
function Deck({ still }: { still: boolean }) {
  const [turn, setTurn] = useState(0)
  useEffect(() => {
    if (still) return
    const t = setInterval(() => setTurn((n) => n + 1), 900)
    return () => clearInterval(t)
  }, [still])
  return (
    <div className="setup-deck" aria-hidden="true">
      {[0, 1, 2].map((card) => {
        const place = (card + turn) % 3
        return (
          <motion.span
            key={card}
            className={`setup-tile is-${card}`}
            style={{ zIndex: place }}
            initial={false}
            animate={{ x: (place - 1) * 18, y: (1 - place) * 7, rotate: (place - 1) * 9, scale: 0.86 + place * 0.07 }}
            transition={spring.bouncy}
          />
        )
      })}
    </div>
  )
}

// ---------------------------------------------------------------------------------------------------------------
// Perfil privado

function PrivateGuide() {
  const { refreshMe } = useSession()
  const [status, setStatus] = useState<'idle' | 'checking' | 'still' | { error: string }>('idle')
  const [watchingSince, setWatchingSince] = useState<number | null>(null)
  const running = useRef(false)
  const alive = useRef(true)

  /** @param loud lo pidió la persona: se muestra que está trabajando y qué pasó */
  const check = useCallback(
    async (loud: boolean) => {
      if (running.current) return
      running.current = true
      if (loud) setStatus('checking')
      try {
        let r = await api().syncLibrary()
        if (loud && !r.ok && r.error.kind === 'rate_limited' && r.error.retryAfterSeconds <= 60) {
          await sleep(r.error.retryAfterSeconds * 1000)
          if (!alive.current) return
          r = await api().syncLibrary()
        }
        if (!r.ok) {
          if (loud) setStatus({ error: errorMessage(r.error) })
          return
        }
        for (let i = 0; i < 30 && alive.current; i++) {
          const p = await api().syncProgress()
          if (p.ok && (p.data.state === 'IDLE' || p.data.state === 'FAILED')) break
          await sleep(1500)
        }
        // Si ya es público, esta guía desaparece sola.
        await refreshMe?.()
        if (loud && alive.current) setStatus('still')
      } finally {
        running.current = false
      }
    },
    [refreshMe]
  )

  // Al abrir la app y al volver del navegador: puede que ya lo haya cambiado.
  useEffect(() => {
    alive.current = true
    void check(false)
    const onFocus = () => void check(false)
    window.addEventListener('focus', onFocus)
    return () => {
      alive.current = false
      window.removeEventListener('focus', onFocus)
    }
  }, [check])

  useEffect(() => {
    if (watchingSince === null) return
    const t = setInterval(() => {
      if (Date.now() - watchingSince > WATCH_FOR_MS) setWatchingSince(null)
      else void check(false)
    }, WATCH_EVERY_MS)
    return () => clearInterval(t)
  }, [watchingSince, check])

  function open() {
    void api().openSteamPrivacy()
    setStatus('idle')
    setWatchingSince(Date.now())
  }

  const phase = useDemo()
  const active = phase === 0 ? 0 : phase < DONE ? 1 : 2
  return (
    <div className="setup-guide">
      <div>
        <h2 id="setup-title" className="t-title-2">Tu perfil de Steam es privado</h2>
        <p className="t-body secondary">Por eso no podemos ver tus juegos ni recomendarte bien. Se arregla en un minuto:</p>
        <ol className="setup-steps t-callout">
          <Step n={1} active={active === 0}>Abrí tu privacidad en Steam.</Step>
          <Step n={2} active={active === 1}>
            <>
              Poné en <strong>Público</strong> tu <strong>perfil</strong>, los <strong>detalles de los juegos</strong> y la{' '}
              <strong>lista de amigos</strong>.
            </>
          </Step>
          <Step n={3} active={active === 2}>Volvé acá. Lo detectamos solos.</Step>
        </ol>
        <p className="t-footnote secondary">
          Si no se abre ahí: Mi perfil → Editar perfil → Configuración de privacidad. La lista de amigos es para invitarlos a
          tus salas. Si ves la casilla que mantiene privado tu tiempo de juego, dejala sin marcar: con las horas acertamos mucho más.
        </p>
        <div className="setup-actions">
          <Button variant="primary" size="lg" icon={<ExternalLink />} onClick={open}>Abrir Steam</Button>
          <Button size="lg" icon={status === 'checking' ? <Spinner size={16} /> : <RefreshCw />} disabled={status === 'checking'} onClick={() => void check(true)}>
            {status === 'checking' ? 'Revisando…' : 'Ya lo cambié'}
          </Button>
        </div>
        <p className="setup-status t-callout secondary" role="status">
          {typeof status === 'object'
            ? status.error
            : status === 'still'
              ? 'Todavía lo vemos privado. Steam puede tardar un minuto en actualizarlo.'
              : watchingSince !== null && status === 'idle'
                ? 'Cuando lo cambies, tus juegos aparecen solos.'
                : ''}
        </p>
      </div>
      <SteamDemo phase={phase} />
    </div>
  )
}

function Step({ n, active, children }: { n: number; active: boolean; children: React.ReactNode }) {
  return (
    <li className={active ? 'is-active' : ''}>
      <span className="setup-step-n" aria-hidden="true">{n}</span>
      <span>{children}</span>
    </li>
  )
}

/** Las opciones como las muestra Steam; en inglés también, porque muchos lo tienen así. */
const OPTIONS = [
  { label: 'Mi perfil', english: 'My profile' },
  { label: 'Detalles de los juegos', english: 'Game details' },
  { label: 'Lista de amigos', english: 'Friends List' }
]
const ROW_PX = 54

/** Cuánto dura cada momento de la demostración: quieto; por cada opción, ir y tocarla; y listo. */
const PHASES_MS = [1400, ...OPTIONS.flatMap(() => [850, 800]), 2800]
const DONE = PHASES_MS.length - 1

/** Con "reducir movimiento" queda en el final: cómo tiene que verse. */
function useDemo(): number {
  const still = useReducedMotion()
  const [phase, setPhase] = useState(0)
  useEffect(() => {
    if (still) return
    const t = setTimeout(() => setPhase((p) => (p + 1) % PHASES_MS.length), PHASES_MS[phase])
    return () => clearTimeout(t)
  }, [phase, still])
  return still ? DONE : phase
}

/** Dibujo de la página de Steam con un cursor que muestra qué tocar. */
function SteamDemo({ phase }: { phase: number }) {
  const cursor = phase === 0 ? { x: 40, y: 210 } : { x: 262, y: 78 + Math.floor((phase - 1) / 2) * ROW_PX }
  const pressing = phase > 0 && phase % 2 === 0
  return (
    <div className="setup-demo" aria-hidden="true">
      <div className="setup-demo-bar"><i /><i /><i /><span>Steam · Privacidad</span></div>
      {OPTIONS.map((o, i) => (
        <DemoRow key={o.label} {...o} open={phase >= 2 + i * 2} />
      ))}
      <AnimatePresence>
        {phase === DONE ? (
          <motion.div key="ok" className="setup-demo-ok t-headline" initial={{ opacity: 0, scale: 0.8 }} animate={{ opacity: 1, scale: 1 }} exit={{ opacity: 0 }} transition={spring.bouncy}>
            <Check size={16} /> ¡Listo!
          </motion.div>
        ) : (
          <motion.span
            key="cursor"
            className="setup-demo-cursor"
            initial={{ opacity: 0, x: 40, y: 210 }}
            animate={{ opacity: 1, ...cursor, scale: pressing ? 0.82 : 1 }}
            exit={{ opacity: 0 }}
            transition={spring.smooth}
          >
            <MousePointer2 size={24} />
          </motion.span>
        )}
      </AnimatePresence>
    </div>
  )
}

function DemoRow({ label, english, open }: { label: string; english: string; open: boolean }) {
  return (
    <div className="setup-demo-row t-callout">
      <span>
        {label}
        <small>{english}</small>
      </span>
      <motion.span key={String(open)} className={`setup-demo-value ${open ? 'is-open' : ''}`} initial={{ scale: 0.85 }} animate={{ scale: 1 }} transition={spring.bouncy}>
        {open ? 'Público' : 'Privado'} <ChevronDown size={14} />
      </motion.span>
    </div>
  )
}
