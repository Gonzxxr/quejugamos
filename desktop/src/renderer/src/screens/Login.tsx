import { ArrowUpRight, Gamepad2, KeyRound } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { useEffect, useState } from 'react'
import type { Me } from '@shared/api'
import { Button } from '../components/Button'
import { Spinner } from '../components/Spinner'
import { api, errorMessage } from '../lib/api'
import { spring } from '../lib/motion'

interface Props {
  notice?: string
  onLoggedIn: (me: Me) => void
}

export function Login({ notice, onLoggedIn }: Props) {
  const [waiting, setWaiting] = useState(false)
  const [error, setError] = useState<string | null>(notice ?? null)
  const [persists, setPersists] = useState(true)

  useEffect(() => {
    void api().sessionPersists().then(setPersists)
  }, [])

  async function login() {
    setError(null)
    setWaiting(true)
    const r = await api().login()
    setWaiting(false)
    if (r.ok) onLoggedIn(r.data)
    else if (!(r.error.kind === 'login_failed' && r.error.reason === 'cancelled')) setError(errorMessage(r.error))
  }

  return (
    <div className="login">
      <div className="login-mesh" aria-hidden="true">
        <span className="blob blob-1" />
        <span className="blob blob-2" />
        <span className="blob blob-3" />
      </div>
      <div className="login-titlebar drag" />

      <motion.section
        className="login-card glass"
        initial={{ opacity: 0, y: 24, scale: 0.97 }}
        animate={{ opacity: 1, y: 0, scale: 1 }}
        transition={{ ...spring.smooth, delay: 0.05 }}
        aria-labelledby="login-title"
      >
        <motion.div
          className="app-icon"
          initial={{ scale: 0.6, rotate: -12, opacity: 0 }}
          animate={{ scale: 1, rotate: 0, opacity: 1 }}
          transition={{ ...spring.bouncy, delay: 0.18 }}
          aria-hidden="true"
        >
          <Gamepad2 size={38} strokeWidth={1.8} />
        </motion.div>

        <h1 id="login-title" className="t-large-title">QuéJugamos</h1>
        <p className="login-tagline t-body secondary">
          Descubrí qué jugar, solo o con amigos. Te proponemos tres juegos y te decimos por qué.
        </p>

        <div className="login-action">
          <AnimatePresence mode="popLayout" initial={false}>
            {waiting ? (
              <motion.div
                key="waiting"
                className="login-waiting"
                initial={{ opacity: 0, y: 8 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -8 }}
                transition={spring.snappy}
              >
                <div className="login-waiting-row t-headline">
                  <Spinner size={16} />
                  Esperando a Steam…
                </div>
                <p className="t-subhead secondary">Se abrió tu navegador. Iniciá sesión ahí y volvé.</p>
                <Button variant="plain" onClick={() => void api().cancelLogin()}>
                  Cancelar
                </Button>
              </motion.div>
            ) : (
              <motion.div
                key="idle"
                initial={{ opacity: 0, y: 8 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -8 }}
                transition={spring.snappy}
              >
                <Button variant="light" size="lg" icon={<ArrowUpRight />} onClick={() => void login()}>
                  Entrar con Steam
                </Button>
              </motion.div>
            )}
          </AnimatePresence>
        </div>

        <AnimatePresence>
          {error && !waiting && (
            <motion.p
              key={error}
              className="login-error t-callout"
              role="alert"
              initial={{ opacity: 0, height: 0 }}
              animate={{ opacity: 1, height: 'auto' }}
              exit={{ opacity: 0, height: 0 }}
              transition={spring.smooth}
            >
              {error}
            </motion.p>
          )}
        </AnimatePresence>

        <p className="login-fineprint t-footnote secondary">
          Usamos tu biblioteca pública de Steam para recomendarte. Nunca vemos tu contraseña.
        </p>
        {!persists && (
          <p className="login-fineprint t-footnote secondary login-keyring">
            <KeyRound size={13} aria-hidden="true" />
            Tu sistema no tiene un llavero, así que no guardamos la sesión: vas a entrar cada vez que abras la app.
          </p>
        )}
      </motion.section>
    </div>
  )
}
