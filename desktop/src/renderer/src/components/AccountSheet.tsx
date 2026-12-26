import { AnimatePresence, motion } from 'motion/react'
import { LogOut, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { ApiError, Me } from '@shared/api'
import { api, errorMessage } from '../lib/api'
import { spring } from '../lib/motion'
import { Avatar } from './Avatar'
import { Button } from './Button'
import { Spinner } from './Spinner'
import { useToast } from './Toast'

/** Lo que hay que escribir para borrar la cuenta: un clic de más no alcanza (D-46). */
const CONFIRM_WORD = 'BORRAR'

interface Props {
  open: boolean
  me: Me
  onClose: () => void
  onLogout: () => void
  onDeleted: () => void
  onApiError: (error: ApiError) => void
}

/** "Tu cuenta": cerrar sesión y borrar la cuenta con todo lo suyo. */
export function AccountSheet({ open, ...rest }: Props) {
  return <AnimatePresence>{open && <Sheet {...rest} />}</AnimatePresence>
}

function Sheet({ me, onClose, onLogout, onDeleted, onApiError }: Omit<Props, 'open'>) {
  const [deleting, setDeleting] = useState(false)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    // Mientras se borra no se puede cerrar: hay que ver cómo terminó.
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && !busy && onClose()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose, busy])

  return (
    <div className="detail-layer">
      <motion.div
        className="detail-scrim"
        initial={{ opacity: 0 }}
        animate={{ opacity: 1 }}
        exit={{ opacity: 0 }}
        onClick={() => !busy && onClose()}
      />
      <motion.section
        className="pc-sheet glass"
        role="dialog"
        aria-modal="true"
        aria-labelledby="account-sheet-title"
        initial={{ opacity: 0, y: 40, scale: 0.96 }}
        animate={{ opacity: 1, y: 0, scale: 1 }}
        exit={{ opacity: 0, y: 24, scale: 0.98, transition: { duration: 0.18 } }}
        transition={spring.smooth}
      >
        <AnimatePresence mode="wait" initial={false}>
          <motion.div
            key={deleting ? 'delete' : 'account'}
            className="account-step"
            initial={{ opacity: 0, x: deleting ? 24 : -24 }}
            animate={{ opacity: 1, x: 0 }}
            exit={{ opacity: 0, transition: { duration: 0.1 } }}
            transition={spring.smooth}
          >
            {deleting ? (
              <DeleteStep onBack={() => setDeleting(false)} onBusy={setBusy} onDeleted={onDeleted} onApiError={onApiError} />
            ) : (
              <>
                <div className="account-who">
                  <Avatar name={me.displayName} url={me.avatarUrl} size={64} />
                  <div>
                    <h2 id="account-sheet-title" className="t-title-2">{me.displayName}</h2>
                    <p className="t-callout secondary">Entraste con Steam</p>
                  </div>
                </div>
                <div className="account-actions">
                  <Button size="lg" onClick={onLogout} icon={<LogOut size={16} />}>Cerrar sesión</Button>
                  <Button size="lg" variant="plain" className="is-destructive" onClick={() => setDeleting(true)} icon={<Trash2 size={16} />}>
                    Borrar mi cuenta
                  </Button>
                </div>
              </>
            )}
          </motion.div>
        </AnimatePresence>
      </motion.section>
    </div>
  )
}

interface DeleteProps {
  onBack: () => void
  onBusy: (busy: boolean) => void
  onDeleted: () => void
  onApiError: (error: ApiError) => void
}

function DeleteStep({ onBack, onBusy, onDeleted, onApiError }: DeleteProps) {
  const [word, setWord] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const toast = useToast()
  const confirmed = word.trim().toUpperCase() === CONFIRM_WORD

  async function remove() {
    if (!confirmed || busy) return
    setBusy(true)
    onBusy(true)
    setError(null)
    const r = await api().deleteAccount()
    setBusy(false)
    onBusy(false)
    if (r.ok) {
      toast('Borramos tu cuenta y tus datos.', 'success')
      return onDeleted()
    }
    onApiError(r.error)
    setError(errorMessage(r.error))
  }

  return (
    <form
      className="account-delete"
      onSubmit={(e) => {
        e.preventDefault()
        void remove()
      }}
    >
      <h2 id="account-sheet-title" className="t-title-2">¿Borrar tu cuenta?</h2>
      <p className="t-body secondary pc-sheet-lead">No se puede deshacer. Si después volvés a entrar, empezás de cero.</p>
      <ul className="account-lost t-callout">
        <li>Tu biblioteca, tus horas y los datos de tu PC</li>
        <li>Tus recomendaciones, los juegos que elegiste o te gustan y lo que opinaste</li>
        <li>Tu lugar en las salas. Tus amigos siguen en ellas sin vos</li>
      </ul>
      <p className="t-footnote secondary">Tu cuenta de Steam no cambia.</p>
      <label className="account-confirm">
        <span className="t-callout">Para confirmar, escribí <strong>{CONFIRM_WORD}</strong></span>
        <input
          className="account-input"
          value={word}
          onChange={(e) => setWord(e.target.value)}
          disabled={busy}
          autoFocus
          autoComplete="off"
          spellCheck={false}
        />
      </label>
      <AnimatePresence>
        {error && (
          <motion.p role="alert" className="t-callout pc-error" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
            {error}
          </motion.p>
        )}
      </AnimatePresence>
      <div className="pc-sheet-actions">
        <Button variant="plain" onClick={onBack} disabled={busy}>Volver</Button>
        <Button type="submit" variant="danger" size="lg" disabled={!confirmed || busy} icon={busy ? <Spinner size={16} /> : undefined}>
          Borrar para siempre
        </Button>
      </div>
    </form>
  )
}
