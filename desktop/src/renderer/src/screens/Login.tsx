import { KeyRound } from 'lucide-react'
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

/** La portada (dirección Club, D-24): título gigante con la palabra resaltada y la marca a la derecha. */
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
      <div className="login-titlebar drag" />
      <motion.section
        className="login-poster"
        initial={{ opacity: 0, y: 18 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ ...spring.smooth, delay: 0.05 }}
        aria-labelledby="login-title"
      >
        <span className="t-kicker login-kicker">Para jugar con amigos</span>
        <h1 id="login-title" className="login-title">
          ¿Qué <span className="t-accent">jugamos</span> hoy?
        </h1>
        <p className="login-tagline t-body secondary">
          Tres juegos para vos o para todo el grupo, y por qué. Miramos lo que jugás en Steam, lo que tiene cada uno y cuánto sale en pesos.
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
                <Button variant="primary" size="lg" onClick={() => void login()}>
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
          Usamos tu biblioteca pública de Steam. Nunca vemos tu contraseña.
        </p>
        {!persists && (
          <p className="login-fineprint t-footnote secondary login-keyring">
            <KeyRound size={13} aria-hidden="true" />
            Tu sistema no tiene un llavero, así que no guardamos la sesión: vas a entrar cada vez que abras la app.
          </p>
        )}
      </motion.section>

      <motion.div
        className="login-art"
        aria-hidden="true"
        initial={{ opacity: 0, scale: 0.92, rotate: -6 }}
        animate={{ opacity: 1, scale: 1, rotate: 0 }}
        transition={{ ...spring.smooth, delay: 0.15 }}
      >
        <span className="mark">¿?</span>
        <span className="login-chip">
          <b>1</b> Counter-Strike
        </span>
        <span className="login-chip">
          <b>2</b> Risk of Rain
        </span>
        <span className="login-chip">
          <b>3</b> Vampire Survivors
        </span>
      </motion.div>
    </div>
  )
}
