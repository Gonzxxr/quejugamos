import { AnimatePresence, motion, MotionConfig } from 'motion/react'
import { WifiOff } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import type { ApiError, IncomingInvite, Invite, Me, PcHardware, Room } from '@shared/api'
import { AccountSheet } from './components/AccountSheet'
import { Button } from './components/Button'
import { InviteSheet, type PendingInvite } from './components/InviteSheet'
import { PcSheet } from './components/PcSheet'
import { UpdateBanner, useUpdates } from './components/UpdateBanner'
import { Sidebar, type Route } from './components/Sidebar'
import { Spinner } from './components/Spinner'
import { ToastProvider } from './components/Toast'
import { api, errorMessage } from './lib/api'
import { spring } from './lib/motion'
import { SessionContext } from './lib/session'
import { usePolling } from './lib/usePolling'
import { Group } from './screens/Group'
import { Library } from './screens/Library'
import { Metrics } from './screens/Metrics'
import { MyPc } from './screens/MyPc'
import { Login } from './screens/Login'
import { Recommendations } from './screens/Recommendations'

type Auth =
  | { status: 'booting' }
  | { status: 'offline' }
  | { status: 'out'; notice?: string }
  | { status: 'in'; me: Me }

/** Cada cuánto se fija si un amigo me invitó a su sala (D-27). */
export const INVITE_POLL_MS = 10_000

/** @param invitePollMs cada cuánto buscar invitaciones (los tests usan menos para no esperar 10 s) */
export function App({ invitePollMs = INVITE_POLL_MS }: { invitePollMs?: number } = {}) {
  const [auth, setAuth] = useState<Auth>({ status: 'booting' })
  const [route, setRoute] = useState<Route>('for-you')
  const [pc, setPc] = useState<PcHardware | null | undefined>(undefined)
  const [pcSheet, setPcSheet] = useState(false)
  const [accountSheet, setAccountSheet] = useState(false)
  const updates = useUpdates()
  /** Invitación que llegó por un link y espera respuesta (D-27). */
  const [invite, setInvite] = useState<Invite | null>(null)
  /** Invitaciones que mandaron amigos desde su app (D-27), la más nueva primero. */
  const [liveInvites, setLiveInvites] = useState<IncomingInvite[]>([])
  /** Las que ya rechacé en esta sesión: no vuelven a aparecer aunque el pedido tarde en llegar. */
  const declined = useRef(new Set<number>())
  /** La sala a la que se entró desde una invitación: "Con amigos" abre directo ahí. */
  const [joinedRoom, setJoinedRoom] = useState<Room | null>(null)

  const boot = useCallback(async () => {
    setAuth({ status: 'booting' })
    const r = await api().session()
    if (r.ok) setAuth(r.data ? { status: 'in', me: r.data } : { status: 'out' })
    else setAuth(r.error.kind === 'offline' ? { status: 'offline' } : { status: 'out' })
  }, [])

  useEffect(() => {
    void boot()
  }, [boot])

  const refreshMe = useCallback(async () => {
    const r = await api().session()
    if (r.ok && r.data) {
      const me = r.data
      setAuth((a) => (a.status === 'in' ? { status: 'in', me } : a))
    }
  }, [])

  // "Mi PC" se carga al entrar; null si todavía no dio permiso.
  const signedIn = auth.status === 'in'
  useEffect(() => {
    if (!signedIn) return setPc(undefined)
    void api().myHardware().then((r) => setPc(r.ok ? r.data : null))
  }, [signedIn])

  // La invitación puede haber llegado antes de abrir la ventana (o antes de iniciar sesión): se pide al entrar, y
  // las que lleguen después avisan solas.
  useEffect(() => {
    let alive = true
    if (signedIn) void api().pendingInvite().then((i) => alive && i && setInvite(i))
    const stop = api().onInvite((i) => setInvite(i))
    return () => {
      alive = false
      stop()
    }
  }, [signedIn])

  const checkInvites = useCallback(async () => {
    const r = await api().myInvites()
    if (r.ok) setLiveInvites(r.data.filter((i) => !declined.current.has(i.id)))
  }, [])
  useEffect(() => {
    if (signedIn) void checkInvites()
    else setLiveInvites([])
  }, [signedIn, checkInvites])
  usePolling(checkInvites, invitePollMs, signedIn)

  // Primero la del link (la acaba de tocar), después la más nueva de los amigos.
  const pendingInvite: PendingInvite | null = !signedIn
    ? null
    : invite
      ? { kind: 'link', invite }
      : liveInvites[0]
        ? { kind: 'live', invite: liveInvites[0] }
        : null

  const forget = useCallback((p: PendingInvite) => {
    if (p.kind === 'link') {
      setInvite(null)
      void api().dismissInvite()
    } else {
      declined.current.add(p.invite.id)
      setLiveInvites((list) => list.filter((i) => i.id !== p.invite.id))
    }
  }, [])

  const dismissInvite = useCallback(
    (p: PendingInvite) => {
      forget(p)
      // Rechazar la de un amigo: no se la vuelve a mandar para esa sala.
      if (p.kind === 'live') void api().declineInvite(p.invite.id)
    },
    [forget]
  )

  const navigate = useCallback((next: Route) => {
    setJoinedRoom(null)
    setRoute(next)
  }, [])

  const closeAccount = useCallback(() => setAccountSheet(false), [])
  const askForPc = useCallback(() => setPcSheet(true), [])

  /** Cualquier pantalla que reciba "sesión vencida" vuelve al login con un aviso. */
  const onApiError = useCallback((error: ApiError) => {
    if (error.kind !== 'unauthenticated') return
    setAccountSheet(false)
    setAuth({ status: 'out', notice: errorMessage(error) })
  }, [])

  /** Vuelve al inicio sin rastros de quien estaba: puede entrar otra persona en la misma PC. */
  const signOut = useCallback(() => {
    setAccountSheet(false)
    setJoinedRoom(null)
    setInvite(null)
    setRoute('for-you')
    setAuth({ status: 'out' })
  }, [])

  const logout = useCallback(async () => {
    await api().logout()
    signOut()
  }, [signOut])

  return (
    <MotionConfig reducedMotion="user">
      <ToastProvider>
        <SessionContext.Provider value={{ me: auth.status === 'in' ? auth.me : null, onApiError, refreshMe, pc, setPc, askForPc }}>
          <AnimatePresence mode="wait">
            {auth.status === 'booting' && (
              <motion.div key="boot" className="center-screen drag" exit={{ opacity: 0 }}>
                <Spinner size={22} label="Cargando" />
              </motion.div>
            )}
            {auth.status === 'offline' && (
              <motion.div key="offline" className="center-screen drag" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
                <div className="notice glass">
                  <span className="notice-icon"><WifiOff size={26} aria-hidden="true" /></span>
                  <h1 className="t-title-2">Sin conexión</h1>
                  <p className="secondary">No pudimos llegar a QuéJugamos. Revisá tu conexión.</p>
                  <Button variant="primary" onClick={() => void boot()}>Reintentar</Button>
                </div>
              </motion.div>
            )}
            {auth.status === 'out' && (
              <motion.div key="login" className="fill" exit={{ opacity: 0, scale: 1.02, transition: { duration: 0.25 } }}>
                <Login notice={auth.notice} onLoggedIn={(me) => setAuth({ status: 'in', me })} />
              </motion.div>
            )}
            {auth.status === 'in' && (
              <motion.div
                key="app"
                className="shell"
                initial={{ opacity: 0, scale: 0.985 }}
                animate={{ opacity: 1, scale: 1 }}
                transition={spring.smooth}
              >
                <Sidebar me={auth.me} route={route} onNavigate={navigate} onAccount={() => setAccountSheet(true)} version={updates?.currentVersion} />
                <main className="content">
                  <AnimatePresence mode="wait" initial={false}>
                    <motion.div
                      key={route}
                      className="page"
                      initial={{ opacity: 0, y: 10 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={{ opacity: 0, y: -6, transition: { duration: 0.14 } }}
                      transition={spring.smooth}
                    >
                      {route === 'for-you' ? <Recommendations /> : route === 'group' ? <Group key={joinedRoom?.id ?? 'group'} initialRoom={joinedRoom ?? undefined} /> : route === 'pc' ? <MyPc /> : route === 'metrics' ? <Metrics /> : <Library />}
                    </motion.div>
                  </AnimatePresence>
                </main>
              </motion.div>
            )}
          </AnimatePresence>
          <UpdateBanner state={updates} />
          <InviteSheet
            invite={pendingInvite}
            onApiError={onApiError}
            onDismiss={dismissInvite}
            onJoined={(room) => {
              if (pendingInvite) forget(pendingInvite)
              setJoinedRoom(room)
              setRoute('group')
            }}
          />
          {auth.status === 'in' && (
            <AccountSheet
              open={accountSheet}
              me={auth.me}
              onClose={closeAccount}
              onLogout={() => void logout()}
              onDeleted={signOut}
              onApiError={onApiError}
            />
          )}
          <PcSheet
            open={pcSheet && auth.status === 'in'}
            onClose={() => setPcSheet(false)}
            onSaved={(saved) => {
              setPc(saved)
              setPcSheet(false)
            }}
          />
        </SessionContext.Provider>
      </ToastProvider>
    </MotionConfig>
  )
}
