import { AnimatePresence, motion } from 'motion/react'
import { ShieldCheck, Users } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { ApiError, IncomingInvite, Invite, Result, Room } from '@shared/api'
import { api, errorMessage } from '../lib/api'
import { spring } from '../lib/motion'
import { Avatar } from './Avatar'
import { Button } from './Button'
import { Spinner } from './Spinner'

/** Lo que se muestra: una invitación por link, o una que mandó un amigo desde su app (D-27). */
export type PendingInvite = { kind: 'link'; invite: Invite } | { kind: 'live'; invite: IncomingInvite }

interface Props {
  invite: PendingInvite | null
  onJoined: (room: Room) => void
  /** "Ahora no" (o Escape, o cerrar). Para una invitación de un amigo, es rechazarla. */
  onDismiss: (invite: PendingInvite) => void
  /** Para avisar de una sesión vencida. */
  onApiError: (error: ApiError) => void
}

const keyOf = (p: PendingInvite) => (p.kind === 'link' ? `link-${p.invite.code}` : `live-${p.invite.id}`)

/**
 * Invitación a una sala (D-27). Entrar es aceptar que el grupo vea las horas de cada uno (D-11), así que nunca se
 * entra solo: primero se pregunta, con el aviso a la vista.
 */
export function InviteSheet({ invite, onJoined, onDismiss, onApiError }: Props) {
  return (
    <AnimatePresence>
      {invite && <Sheet key={keyOf(invite)} pending={invite} onJoined={onJoined} onDismiss={onDismiss} onApiError={onApiError} />}
    </AnimatePresence>
  )
}

function Sheet({ pending, onJoined, onDismiss, onApiError }: Omit<Props, 'invite'> & { pending: PendingInvite }) {
  const [joining, setJoining] = useState(false)
  const [error, setError] = useState<string | null>(null)
  /** La sala ya no está (venció, está llena o el código era otro): no tiene sentido reintentar. */
  const [gone, setGone] = useState(false)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onDismiss(pending)
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onDismiss, pending])

  async function join() {
    setJoining(true)
    setError(null)
    const r: Result<Room> =
      pending.kind === 'link'
        ? await api().joinRoom(pending.invite.code, pending.invite.invitedBy)
        : await api().acceptInvite(pending.invite.id)
    setJoining(false)
    if (r.ok) return onJoined(r.data)
    onApiError(r.error)
    if (r.error.kind === 'http' && r.error.status === 404) {
      setGone(true)
      setError('Esa sala ya no existe. Las salas duran 24 horas: pedile a tu amigo que arme otra.')
    } else if (r.error.kind === 'http' && r.error.status === 409) {
      setGone(true)
      setError(pending.kind === 'live' ? 'La sala venció o se llenó.' : 'La sala está llena.')
    } else {
      setError(errorMessage(r.error))
    }
  }

  const code = pending.invite.code
  const from = pending.kind === 'live' ? pending.invite.from : null
  const members = pending.kind === 'live' ? pending.invite.members : null
  return (
    <div className="detail-layer">
      <motion.div className="detail-scrim" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onClick={() => onDismiss(pending)} />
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
        {from ? (
          <motion.span className="invite-from" initial={{ scale: 0.6, rotate: -8 }} animate={{ scale: 1, rotate: 0 }} transition={spring.bouncy}>
            <Avatar name={from.displayName} url={from.avatarUrl} size={56} />
            <span className="invite-from-badge" aria-hidden="true"><Users size={14} /></span>
          </motion.span>
        ) : (
          <span className="pc-sheet-icon" aria-hidden="true"><Users size={30} /></span>
        )}
        <h2 id="invite-sheet-title" className="t-title-2">
          {from ? `${from.displayName} te invitó a su sala` : 'Te invitaron a una sala'}
        </h2>
        <p className="t-body secondary pc-sheet-lead">
          {members !== null && members > 1
            ? `Ya son ${members}. Entrás y QuéJugamos busca qué jugar con todos.`
            : 'Entrás y QuéJugamos busca qué jugar con todos los que están adentro.'}
        </p>
        <p className="invite-code tabular" aria-label={`Sala ${code.split('').join(' ')}`}>{code}</p>

        <AnimatePresence>
          {error && (
            <motion.p role="alert" className="t-callout pc-error" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
              {error}
            </motion.p>
          )}
        </AnimatePresence>

        <div className="pc-sheet-actions">
          <Button variant="plain" onClick={() => onDismiss(pending)}>{gone ? 'Cerrar' : 'Ahora no'}</Button>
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
