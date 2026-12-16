import { AnimatePresence, motion } from 'motion/react'
import { ShieldCheck, Users } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { ApiError, Invite, Room } from '@shared/api'
import { api, errorMessage } from '../lib/api'
import { spring } from '../lib/motion'
import { Button } from './Button'
import { Spinner } from './Spinner'

interface Props {
  /** La invitación que llegó por un link; `null` si no hay ninguna. */
  invite: Invite | null
  onJoined: (room: Room) => void
  onDismiss: () => void
  /** Para avisar de una sesión vencida. */
  onApiError: (error: ApiError) => void
}

/**
 * Invitación a una sala (D-27). Entrar es aceptar que el grupo vea las horas de cada uno (D-11), así que nunca se
 * entra solo al abrir el link: primero se pregunta, con el aviso a la vista.
 */
export function InviteSheet({ invite, onJoined, onDismiss, onApiError }: Props) {
  return (
    <AnimatePresence>
      {invite && <Sheet key={invite.code} invite={invite} onJoined={onJoined} onDismiss={onDismiss} onApiError={onApiError} />}
    </AnimatePresence>
  )
}

function Sheet({ invite, onJoined, onDismiss, onApiError }: Omit<Props, 'invite'> & { invite: Invite }) {
  const [joining, setJoining] = useState(false)
  const [error, setError] = useState<string | null>(null)
  /** La sala ya no está (venció o el código era otro): no tiene sentido reintentar. */
  const [gone, setGone] = useState(false)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onDismiss()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onDismiss])

  async function join() {
    setJoining(true)
    setError(null)
    const r = await api().joinRoom(invite.code, invite.invitedBy)
    setJoining(false)
    if (r.ok) return onJoined(r.data)
    onApiError(r.error)
    if (r.error.kind === 'http' && r.error.status === 404) {
      setGone(true)
      setError('Esa sala ya no existe. Las salas duran 24 horas: pedile a tu amigo que arme otra.')
    } else if (r.error.kind === 'http' && r.error.status === 409) {
      setGone(true)
      setError('La sala está llena.')
    } else {
      setError(errorMessage(r.error))
    }
  }

  const spaced = invite.code.split('').join(' ')
  return (
    <div className="detail-layer">
      <motion.div className="detail-scrim" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onClick={onDismiss} />
      <motion.section
        className="pc-sheet glass"
        role="dialog"
        aria-modal="true"
        aria-labelledby="invite-sheet-title"
        initial={{ opacity: 0, y: 40, scale: 0.96 }}
        animate={{ opacity: 1, y: 0, scale: 1 }}
        exit={{ opacity: 0, y: 24, scale: 0.98, transition: { duration: 0.18 } }}
        transition={spring.smooth}
      >
        <span className="pc-sheet-icon" aria-hidden="true"><Users size={30} /></span>
        <h2 id="invite-sheet-title" className="t-title-2">Te invitaron a una sala</h2>
        <p className="t-body secondary pc-sheet-lead">
          Entrás y QuéJugamos busca qué jugar con todos los que están adentro.
        </p>
        <p className="invite-code tabular" aria-label={`Sala ${spaced}`}>{invite.code}</p>

        <AnimatePresence>
          {error && (
            <motion.p role="alert" className="t-callout pc-error" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
              {error}
            </motion.p>
          )}
        </AnimatePresence>

        <div className="pc-sheet-actions">
          <Button variant="plain" onClick={onDismiss}>{gone ? 'Cerrar' : 'Ahora no'}</Button>
          {!gone && (
            <Button variant="primary" size="lg" autoFocus onClick={() => void join()} disabled={joining} icon={joining ? <Spinner size={16} /> : undefined}>
              Entrar a la sala
            </Button>
          )}
        </div>
        <p className="pc-sheet-foot t-footnote secondary">
          <ShieldCheck size={13} aria-hidden="true" />
          Al entrar, el grupo ve las horas que jugaste a cada juego. Podés salir de la sala cuando quieras.
        </p>
      </motion.section>
    </div>
  )
}
