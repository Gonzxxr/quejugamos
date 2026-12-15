import { Check, X } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { useEffect, useId, useState } from 'react'
import type { FeedbackAnswer, PendingFeedback, Result } from '@shared/api'
import { api, errorMessage } from '../lib/api'
import { formatPlaytime } from '../lib/format'
import { spring } from '../lib/motion'
import { Cover } from './Cover'
import { useToast } from './Toast'

export const ANSWER_LABELS: Record<FeedbackAnswer, string> = {
  LOVED: 'Me encantó',
  OK: 'Estuvo bien',
  NOT_FOR_ME: 'No era para mí',
  NOT_BOUGHT: 'Todavía no lo compré',
  TOO_EXPENSIVE: 'Me salió caro',
  NO_ONE: 'No tenía con quién',
  DOESNT_RUN: 'No corre en mi PC',
  CHANGED_MIND: 'Cambié de idea',
  OTHER: 'Otra cosa',
  DECLINED: 'Prefiero no responder'
}

const LIKED: FeedbackAnswer[] = ['LOVED', 'OK', 'NOT_FOR_ME']
const WHY_NOT: FeedbackAnswer[] = ['NOT_BOUGHT', 'TOO_EXPENSIVE', 'NO_ONE', 'DOESNT_RUN', 'CHANGED_MIND', 'OTHER']

/** Cuánto se ve el "¡Gracias!" antes de que la tarjeta se cierre. */
export const THANKS_MS = 1600

type Phase = { kind: 'asking' } | { kind: 'sending' } | { kind: 'thanks' } | { kind: 'gone' }

/**
 * "¿Les gustó?" (D-26): una pregunta por juego elegido, cuando se cierra su caso de la métrica. Si llegó a las
 * 2 horas, si le gustó; si no llegó, qué pasó (y puede no responder). "Ahora no" la esconde unos días.
 */
export function FeedbackCard() {
  const [pending, setPending] = useState<PendingFeedback | null>(null)
  const [phase, setPhase] = useState<Phase>({ kind: 'asking' })
  const toast = useToast()
  const headingId = useId()

  useEffect(() => {
    let alive = true
    void api().pendingFeedback().then((r) => {
      // Sin conexión o con error, simplemente no se pregunta: no es algo que el usuario haya pedido.
      if (alive && r.ok) setPending(r.data)
    })
    return () => {
      alive = false
    }
  }, [])

  useEffect(() => {
    if (phase.kind !== 'thanks') return
    const t = setTimeout(() => setPhase({ kind: 'gone' }), THANKS_MS)
    return () => clearTimeout(t)
  }, [phase.kind])

  async function send(action: () => Promise<Result<void>>, thanks: boolean) {
    setPhase({ kind: 'sending' })
    const r = await action()
    if (!r.ok) {
      setPhase({ kind: 'asking' })
      if (r.error.kind !== 'unauthenticated') toast(errorMessage(r.error))
      return
    }
    setPhase(thanks ? { kind: 'thanks' } : { kind: 'gone' })
  }

  const answer = (a: FeedbackAnswer) => pending && void send(() => api().answerFeedback(pending.gameId, a), a !== 'DECLINED')
  const snooze = () => pending && void send(() => api().snoozeFeedback(pending.gameId), false)

  const visible = pending !== null && phase.kind !== 'gone'
  const busy = phase.kind === 'sending'
  const liked = pending?.question === 'LIKED'
  const title = pending ? (liked ? `¿Te gustó ${pending.gameName}?` : `No llegaste a jugar ${pending.gameName}. ¿Qué pasó?`) : undefined

  return (
    <AnimatePresence initial={false}>
      {visible && (
        <motion.section
          key={pending.gameId}
          className="feedback-card glass"
          aria-labelledby={headingId}
          initial={{ opacity: 0, y: -8, height: 0 }}
          animate={{ opacity: 1, y: 0, height: 'auto' }}
          exit={{ opacity: 0, y: -8, height: 0, marginBottom: 0 }}
          transition={spring.smooth}
        >
          <div className="feedback-inner">
            <Cover url={pending.coverUrl} name={pending.gameName} className="feedback-cover" />

            <AnimatePresence mode="wait" initial={false}>
              {phase.kind === 'thanks' ? (
                <motion.div
                  key="thanks"
                  className="feedback-thanks"
                  initial={{ opacity: 0, scale: 0.96 }}
                  animate={{ opacity: 1, scale: 1 }}
                  transition={spring.bouncy}
                >
                  <span className="feedback-check" aria-hidden="true"><Check size={18} strokeWidth={3} /></span>
                  {/* Se enfoca al aparecer (después de que se va la pregunta), para que el foco no se pierda con los botones. */}
                  <p ref={(el) => el?.focus()} tabIndex={-1} className="t-headline">¡Gracias! Lo tenemos en cuenta.</p>
                </motion.div>
              ) : (
                <motion.div key="ask" className="feedback-body" exit={{ opacity: 0, transition: { duration: 0.12 } }}>
                  <p className="t-footnote secondary feedback-eyebrow">
                    {liked ? `Le dedicaste ${formatPlaytime(pending.minutesPlayed)} desde que lo elegiste` : 'Lo elegiste hace un par de semanas'}
                  </p>
                  {/* aria-label: el resaltado es inline-block y Chromium leería "Hades ?" con un espacio de más. */}
                  <h2 id={headingId} className="t-title-3 feedback-title" aria-label={title}>
                    {liked ? (
                      <>¿Te gustó <span className="t-accent">{pending.gameName}</span>?</>
                    ) : (
                      <>No llegaste a jugar <span className="t-accent">{pending.gameName}</span>. ¿Qué pasó?</>
                    )}
                  </h2>
                  {!liked && <p className="t-callout secondary">Si querés contarnos, nos ayuda a recomendarte mejor.</p>}

                  <div className="feedback-answers" role="group" aria-labelledby={headingId}>
                    {(liked ? LIKED : WHY_NOT).map((a) => (
                      <button key={a} type="button" className="style-chip feedback-chip" disabled={busy} onClick={() => answer(a)}>
                        {ANSWER_LABELS[a]}
                      </button>
                    ))}
                    {!liked && (
                      <button type="button" className="btn btn-plain btn-md feedback-decline" disabled={busy} onClick={() => answer('DECLINED')}>
                        {ANSWER_LABELS.DECLINED}
                      </button>
                    )}
                  </div>
                </motion.div>
              )}
            </AnimatePresence>

            {phase.kind !== 'thanks' && (
              <button type="button" className="icon-btn feedback-close" aria-label="Ahora no" title="Ahora no" disabled={busy} onClick={snooze}>
                <X size={16} aria-hidden="true" />
              </button>
            )}
          </div>
        </motion.section>
      )}
    </AnimatePresence>
  )
}
