import { AnimatePresence, motion } from 'motion/react'
import { Check, Copy, Gamepad2, Link2, LogOut, Plus, Send, ShieldCheck, Users, WifiOff } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import type { ApiError, Invitables, InvitablePerson, RecommendationItem, RecommendationResult, Room } from '@shared/api'
import { Avatar } from '../components/Avatar'
import { Button } from '../components/Button'
import { CodeInput, CODE_LENGTH } from '../components/CodeInput'
import { PageHeader } from '../components/PageHeader'
import { RecFilters } from '../components/recs/RecFilters'
import { OpenInSteam } from '../components/recs/OpenInSteam'
import { CardsSkeleton, RecResults } from '../components/recs/RecResults'
import { BATCH, FIRST_BATCH, MAX_LIMIT, toRequest } from '../components/recs/filters'
import { Spinner } from '../components/Spinner'
import { useToast } from '../components/Toast'
import { api, errorMessage } from '../lib/api'
import { formatWait } from '../lib/format'
import { spring, stagger } from '../lib/motion'
import { useSession } from '../lib/session'
import { usePolling } from '../lib/usePolling'
import { useRoomFilters } from '../lib/useRoomFilters'

/** Cada cuánto se consulta la sala (integrantes, última recomendación, elegido). Ver D-15. */
export const ROOM_POLL_MS = 3000
const MAX_MEMBERS = 8

type Screen = { kind: 'loading' } | { kind: 'offline'; error: ApiError } | { kind: 'lobby' } | { kind: 'room'; room: Room }

/**
 * @param pollMs cada cuánto consultar la sala (los tests usan menos para no esperar 3 s)
 * @param initialRoom una sala a la que se acaba de entrar (por una invitación): se muestra directo, sin buscarla. */
export function Group({ pollMs = ROOM_POLL_MS, initialRoom }: { pollMs?: number; initialRoom?: Room } = {}) {
  const { onApiError } = useSession()
  const [screen, setScreen] = useState<Screen>(initialRoom ? { kind: 'room', room: initialRoom } : { kind: 'loading' })

  const load = useCallback(async () => {
    setScreen({ kind: 'loading' })
    const r = await api().myRooms()
    if (r.ok) setScreen(r.data[0] ? { kind: 'room', room: r.data[0] } : { kind: 'lobby' })
    else {
      onApiError(r.error)
      setScreen({ kind: 'offline', error: r.error })
    }
  }, [onApiError])

  useEffect(() => {
    if (!initialRoom) void load()
  }, [load, initialRoom])

  return (
    <AnimatePresence mode="wait" initial={false}>
      {screen.kind === 'loading' && (
        <motion.div key="loading" exit={{ opacity: 0 }}>
          <PageHeader title="Con amigos" />
          <div className="page-body center-block">
            <Spinner size={22} label="Cargando" />
          </div>
        </motion.div>
      )}
      {screen.kind === 'offline' && screen.error.kind !== 'unauthenticated' && (
        <motion.div key="offline" exit={{ opacity: 0 }}>
          <PageHeader title="Con amigos" />
          <div className="page-body">
            <div className="notice glass">
              <span className="notice-icon"><WifiOff size={26} aria-hidden="true" /></span>
              <h2 className="t-title-3">No pudimos cargar tus salas</h2>
              <p className="secondary t-callout">{errorMessage(screen.error)}</p>
              <Button variant="primary" onClick={() => void load()}>Reintentar</Button>
            </div>
          </div>
        </motion.div>
      )}
      {screen.kind === 'lobby' && (
        <motion.div key="lobby" initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -8 }} transition={spring.smooth}>
          <Lobby onEnter={(room) => setScreen({ kind: 'room', room })} />
        </motion.div>
      )}
      {screen.kind === 'room' && (
        <motion.div key={`room-${screen.room.id}`} initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -8 }} transition={spring.smooth}>
          <RoomScreen initial={screen.room} pollMs={pollMs} onLeft={() => setScreen({ kind: 'lobby' })} />
        </motion.div>
      )}
    </AnimatePresence>
  )
}

// ---------------------------------------------------------------------------------------------------------------
// Entrada: crear una sala o unirse con un código

function Lobby({ onEnter }: { onEnter: (room: Room) => void }) {
  const { onApiError } = useSession()
  const [code, setCode] = useState('')
  const [busy, setBusy] = useState<'create' | 'join' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [shake, setShake] = useState(0)

  async function create() {
    setBusy('create')
    setError(null)
    const r = await api().createRoom()
    setBusy(null)
    if (r.ok) onEnter(r.data)
    else {
      onApiError(r.error)
      setError(errorMessage(r.error))
    }
  }

  async function join(value = code) {
    if (value.length !== CODE_LENGTH || busy) return
    setBusy('join')
    setError(null)
    const r = await api().joinRoom(value)
    setBusy(null)
    if (r.ok) return onEnter(r.data)
    onApiError(r.error)
    setShake((n) => n + 1)
    setError(
      r.error.kind === 'http' && r.error.status === 404
        ? 'No encontramos esa sala. Revisá el código (las salas duran 24 horas).'
        : r.error.kind === 'rate_limited'
          ? 'Demasiados códigos incorrectos. Probá de nuevo en unos minutos.'
          : errorMessage(r.error)
    )
  }

  return (
    <>
      <PageHeader
        kicker="Salas de 24 horas"
        title="Con amigos, ¿qué jugamos?"
        heading={
          <>
            Con <span className="t-accent">amigos</span>, ¿qué jugamos?
          </>
        }
        subtitle="Juntá al grupo y les recomendamos algo que todos puedan jugar."
      />
      <div className="page-body">
        <div className="lobby">
          <motion.section
            className="lobby-card glass"
            initial={{ opacity: 0, y: 16 }}
            animate={{ opacity: 1, y: 0 }}
            transition={stagger(0, 0.08)}
            aria-labelledby="create-title"
          >
            <span className="lobby-icon is-blue" aria-hidden="true"><Plus size={26} /></span>
            <h2 id="create-title" className="t-title-2">Crear una sala</h2>
            <p className="t-callout secondary">Te damos un código para pasarle a tus amigos. La sala dura 24 horas y entran hasta {MAX_MEMBERS}.</p>
            <Button variant="primary" size="lg" onClick={() => void create()} disabled={busy !== null} icon={busy === 'create' ? <Spinner size={16} /> : undefined}>
              Crear sala
            </Button>
          </motion.section>

          <motion.section
            className="lobby-card glass"
            initial={{ opacity: 0, y: 16 }}
            animate={{ opacity: 1, y: 0 }}
            transition={stagger(1, 0.08)}
            aria-labelledby="join-title"
          >
            <span className="lobby-icon is-purple" aria-hidden="true"><Users size={24} /></span>
            <h2 id="join-title" className="t-title-2">Unirme con un código</h2>
            <p className="t-callout secondary">Escribí o pegá el código que te pasaron.</p>
            <CodeInput
              key={shake}
              value={code}
              onChange={(v) => {
                setCode(v)
                setError(null)
              }}
              onComplete={(v) => void join(v)}
              invalid={shake > 0 && error !== null}
              disabled={busy === 'join'}
            />
            <AnimatePresence>
              {error && (
                <motion.p
                  key={error}
                  role="alert"
                  className="t-callout lobby-error"
                  initial={{ opacity: 0, height: 0 }}
                  animate={{ opacity: 1, height: 'auto' }}
                  exit={{ opacity: 0, height: 0 }}
                  transition={spring.smooth}
                >
                  {error}
                </motion.p>
              )}
            </AnimatePresence>
            <Button
              variant="secondary"
              size="lg"
              onClick={() => void join()}
              disabled={code.length !== CODE_LENGTH || busy !== null}
              icon={busy === 'join' ? <Spinner size={16} /> : undefined}
            >
              Entrar
            </Button>
          </motion.section>
        </div>

        <p className="lobby-consent t-footnote secondary">
          <ShieldCheck size={14} aria-hidden="true" />
          Al entrar a una sala, los demás ven tus horas jugadas en los motivos de las recomendaciones. Nadie ve tu
          biblioteca si no estás en la sala.
        </p>
      </div>
    </>
  )
}

// ---------------------------------------------------------------------------------------------------------------
// La sala

function RoomScreen({ initial, pollMs, onLeft }: { initial: Room; pollMs: number; onLeft: () => void }) {
  const { me, onApiError } = useSession()
  const toast = useToast()
  const [room, setRoom] = useState<Room>(initial)
  const [result, setResult] = useState<RecommendationResult | null>(null)
  const [asking, setAsking] = useState(false)
  const [loadingMore, setLoadingMore] = useState(false)
  const [confirmLeave, setConfirmLeave] = useState(false)
  const [choosing, setChoosing] = useState<number | null>(null)
  const limit = useRef(FIRST_BATCH)
  /** El id de la recomendación que ya tenemos completa; si la sala informa otra, se pide. */
  const loadedId = useRef<number | null>(null)

  const syncLatest = useCallback(
    async (r: Room) => {
      if (!r.latest || r.latest.id === loadedId.current) return
      loadedId.current = r.latest.id
      const latest = await api().latestRoomRecommendation(r.id)
      if (latest.ok) setResult(latest.data)
      else loadedId.current = null
    },
    []
  )

  const handleRoomError = useCallback(
    (error: ApiError) => {
      onApiError(error)
      if (error.kind === 'http' && (error.status === 404 || error.status === 409)) {
        toast('La sala venció o se cerró.')
        onLeft()
      }
    },
    [onApiError, onLeft, toast]
  )

  useEffect(() => {
    void syncLatest(initial)
  }, [initial, syncLatest])

  const shared = useRoomFilters(initial, me?.id, handleRoomError)

  usePolling(async () => {
    const r = await api().room(room.id)
    if (r.ok) {
      setRoom(r.data)
      shared.receive(r.data.filters)
      await syncLatest(r.data)
    } else if (r.error.kind !== 'offline') {
      handleRoomError(r.error)
    }
  }, pollMs)


  async function ask(nextLimit: number) {
    await shared.flush()
    const r = await api().roomRecommendations(room.id, toRequest(shared.filters), nextLimit)
    if (r.ok) {
      limit.current = nextLimit
      loadedId.current = r.data.id
      setResult(r.data)
      setRoom((prev) => ({
        ...prev,
        latest: { id: r.data.id, requestedBy: me?.displayName ?? '', createdAt: new Date().toISOString(), chosen: null }
      }))
    } else {
      handleRoomError(r.error)
      if (r.error.kind !== 'unauthenticated') toast(errorMessage(r.error))
    }
  }

  async function recommend() {
    setAsking(true)
    await ask(FIRST_BATCH)
    setAsking(false)
  }

  async function loadMore() {
    setLoadingMore(true)
    await ask(Math.min(limit.current + BATCH, MAX_LIMIT))
    setLoadingMore(false)
  }

  async function choose(item: RecommendationItem) {
    if (!result) return
    setChoosing(item.gameId)
    const r = await api().chooseGame(room.id, result.id, item.gameId)
    setChoosing(null)
    // Además de avisarle a la sala, abre el juego en Steam a quien lo eligió (D-19).
    if (r.ok && item.steamAppId) void api().openGame(result.id, item.gameId, item.steamAppId)
    if (r.ok) setRoom(r.data)
    else {
      handleRoomError(r.error)
      if (r.error.kind !== 'unauthenticated') toast(errorMessage(r.error))
    }
  }

  async function leave() {
    const r = await api().leaveRoom(room.id)
    if (r.ok || (r.error.kind === 'http' && r.error.status === 404)) {
      onLeft()
    } else {
      onApiError(r.error)
      toast(errorMessage(r.error))
    }
  }

  const alone = room.members.length < 2
  const chosen = result && room.latest?.id === result.id ? room.latest.chosen : null
  const exhausted = !result || result.items.length < limit.current || limit.current >= MAX_LIMIT
  const expiresIn = (new Date(room.expiresAt).getTime() - Date.now()) / 1000

  return (
    <>
      <PageHeader
        kicker={`Sala ${room.code} · vence en ${formatWait(Math.max(0, expiresIn))}`}
        title="Con amigos"
        heading={
          <>
            Con <span className="t-accent">amigos</span>
          </>
        }
        actions={
          <AnimatePresence mode="wait" initial={false}>
            {confirmLeave ? (
              <motion.div key="confirm" className="leave-confirm" initial={{ opacity: 0, scale: 0.95 }} animate={{ opacity: 1, scale: 1 }} exit={{ opacity: 0 }} transition={spring.snappy}>
                <span className="t-callout secondary">¿Salir de la sala?</span>
                <Button variant="plain" onClick={() => setConfirmLeave(false)}>Cancelar</Button>
                <Button variant="secondary" className="is-destructive" onClick={() => void leave()}>Salir</Button>
              </motion.div>
            ) : (
              <motion.div key="leave" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
                <Button variant="secondary" icon={<LogOut />} onClick={() => setConfirmLeave(true)}>Salir de la sala</Button>
              </motion.div>
            )}
          </AnimatePresence>
        }
      />

      <div className="page-body">
        <section className="room-top" aria-label="Sala">
          <CodeCard code={room.code} />
          <Members room={room} />
          <InvitePeople roomId={room.id} memberCount={room.members.length} full={room.members.length >= MAX_MEMBERS} />
        </section>

        <div className="room-ask">
          <RecFilters value={shared.filters} onChange={shared.change} group runsOnlyLabel="Solo lo que corre en todas las PCs" />
          <div className="filters-note t-callout" role="status">
            <AnimatePresence mode="wait">
              {shared.note && (
                <motion.span
                  key={shared.note.id}
                  initial={{ opacity: 0, y: 6 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0, transition: { duration: 0.15 } }}
                  transition={spring.bouncy}
                >
                  <strong>{shared.note.who}</strong> {shared.note.what}
                </motion.span>
              )}
            </AnimatePresence>
          </div>
          <Button
            variant="primary"
            size="lg"
            onClick={() => void recommend()}
            disabled={alone || asking}
            icon={asking ? <Spinner size={16} /> : undefined}
          >
            {result ? 'Recomendar de nuevo' : 'Recomendar para el grupo'}
          </Button>
        </div>
        {alone && <p className="room-hint t-callout secondary">Hace falta al menos otra persona en la sala para recomendar en grupo.</p>}

        <AnimatePresence>
          {chosen && (
            <motion.div
              key={`${chosen.gameId}-${chosen.chosenBy}`}
              className="chosen-banner glass"
              role="status"
              initial={{ opacity: 0, y: -12, scale: 0.97 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={{ opacity: 0, y: -8 }}
              transition={spring.bouncy}
            >
              <span className="chosen-banner-icon" aria-hidden="true"><Gamepad2 size={22} /></span>
              <span>
                <strong className="t-headline">Van a jugar {chosen.name}</strong>
                <span className="t-subhead secondary"> · lo eligió {chosen.chosenBy}</span>
              </span>
            </motion.div>
          )}
        </AnimatePresence>

        {asking && !result && <CardsSkeleton />}

        {result && (
          <section className="for-you" aria-labelledby="for-you-title">
            <div className="for-you-header">
              <h2 id="for-you-title" className="t-large-title">Para <span className="t-accent">ustedes</span></h2>
              {room.latest && room.latest.id === result.id && (
                <span className="t-callout secondary">Lo pidió {room.latest.requestedBy}</span>
              )}
            </div>
            {result.items.length === 0 ? (
              <div className="notice glass">
                <h3 className="t-title-3">Nada para todos con estos filtros</h3>
                <p className="secondary t-callout">{result.message ?? 'Probá con otro modo o un presupuesto más alto.'}</p>
              </div>
            ) : (
              <RecResults
                result={result}
                audience="group"
                exhausted={exhausted}
                loadingMore={loadingMore}
                onLoadMore={() => void loadMore()}
                members={room.members}
                chosenGameId={chosen?.gameId ?? null}
                detailAction={(item) =>
                  chosen?.gameId === item.gameId ? (
                    <span className="detail-actions">
                      <span className="chosen-note t-callout"><Check size={16} aria-hidden="true" /> Lo eligió {chosen.chosenBy}</span>
                      <OpenInSteam recommendationId={result.id} item={item} />
                    </span>
                  ) : (
                    <Button
                      variant="primary"
                      size="lg"
                      icon={choosing === item.gameId ? <Spinner size={16} /> : <Gamepad2 />}
                      disabled={choosing !== null}
                      onClick={() => void choose(item)}
                    >
                      ¡Jugamos este!
                    </Button>
                  )
                }
              />
            )}
          </section>
        )}
      </div>
    </>
  )
}

function CodeCard({ code }: { code: string }) {
  const [copied, setCopied] = useState<'code' | 'link' | null>(null)
  async function copy(what: 'code' | 'link') {
    if (await (what === 'code' ? api().copyRoomCode(code) : api().copyInviteLink(code))) {
      setCopied(what)
      setTimeout(() => setCopied(null), 1800)
    }
  }
  return (
    <div className="code-card glass">
      <span className="t-footnote secondary code-card-label">Código para invitar</span>
      <span className="code-card-code tabular" aria-label={`Código ${code.split('').join(' ')}`}>
        {code.split('').map((c, i) => (
          <span key={i}>{c}</span>
        ))}
      </span>
      <div className="code-card-actions">
        <Button variant="secondary" onClick={() => void copy('code')} icon={copied === 'code' ? <Check /> : <Copy />} aria-live="polite">
          {copied === 'code' ? 'Copiado' : 'Copiar'}
        </Button>
        <Button variant="primary" onClick={() => void copy('link')} icon={copied === 'link' ? <Check /> : <Link2 />} aria-live="polite">
          {copied === 'link' ? 'Link copiado' : 'Copiar link'}
        </Button>
      </div>
    </div>
  )
}

/**
 * "Gente para invitar" (D-27): quienes jugaron conmigo en una sala o recomendación, y mis amigos de Steam que usan
 * la app. Se vuelve a pedir cuando entra alguien (el que entró deja de estar en la lista).
 */
function InvitePeople({ roomId, memberCount, full }: { roomId: number; memberCount: number; full: boolean }) {
  const { onApiError } = useSession()
  const toast = useToast()
  const [data, setData] = useState<Invitables | null>(null)
  const [sending, setSending] = useState<number | null>(null)

  useEffect(() => {
    let alive = true
    void api().invitables(roomId).then((r) => {
      if (!alive) return
      if (r.ok) setData(r.data)
      else onApiError(r.error)
    })
    return () => {
      alive = false
    }
  }, [roomId, memberCount, onApiError])

  async function invite(person: InvitablePerson) {
    setSending(person.userId)
    const r = await api().inviteToRoom(roomId, person.userId)
    setSending(null)
    if (r.ok) {
      setData((d) => d && { ...d, people: d.people.map((p) => (p.userId === person.userId ? { ...p, invited: true } : p)) })
      return
    }
    onApiError(r.error)
    if (r.error.kind === 'unauthenticated') return
    toast(
      r.error.kind === 'rate_limited'
        ? 'Mandaste muchas invitaciones. Probá de nuevo en un rato.'
        : r.error.kind === 'http' && r.error.status === 409
          ? 'La sala venció o se cerró.'
          : errorMessage(r.error)
    )
  }

  if (!data) return null
  return (
    <section className="invite-people glass" aria-labelledby="invite-people-title">
      <div className="members-header">
        <h2 id="invite-people-title" className="t-headline">Invitar</h2>
        {data.people.length > 0 && <span className="t-callout secondary">Les aparece en su app (en segundos)</span>}
      </div>
      {data.people.length === 0 ? (
        <p className="t-subhead secondary">
          Cuando juegues con alguien en una sala, va a aparecer acá para invitarlo con un toque. Mientras, copiá el link
          y pasáselo.
        </p>
      ) : (
        <ul className="invite-list" aria-label="Gente para invitar">
          <AnimatePresence initial={false}>
            {data.people.map((p) => (
              <motion.li key={p.userId} className="invite-row" layout exit={{ opacity: 0, height: 0 }} transition={spring.smooth}>
                <Avatar name={p.displayName} url={p.avatarUrl} size={36} />
                <span className="invite-row-text">
                  <span className="t-subhead invite-row-name">{p.displayName}</span>
                  <span className="t-footnote secondary">
                    {[p.playedTogether && 'Jugaron juntos', p.steamFriend && 'Amigo en Steam'].filter(Boolean).join(' · ')}
                  </span>
                </span>
                {p.invited ? (
                  <span className="invite-sent t-footnote" aria-label={`${p.displayName}: invitado`}>
                    <Check size={14} aria-hidden="true" /> Invitado
                  </span>
                ) : (
                  <Button
                    variant="secondary"
                    icon={sending === p.userId ? <Spinner size={14} /> : <Send />}
                    disabled={full || sending !== null}
                    aria-label={`Invitar a ${p.displayName}`}
                    onClick={() => void invite(p)}
                  >
                    Invitar
                  </Button>
                )}
              </motion.li>
            ))}
          </AnimatePresence>
        </ul>
      )}
      {data.steamFriendsPrivate && (
        <p className="t-footnote secondary invite-note">
          Tu lista de amigos de Steam es privada: solo vemos a los amigos que tienen la suya pública. Si querés que
          aparezcan todos, cambiala en Steam, en Perfil › Privacidad › Lista de amigos.
        </p>
      )}
    </section>
  )
}

function Members({ room }: { room: Room }) {
  return (
    <div className="members glass">
      <div className="members-header">
        <span className="t-headline">En la sala</span>
        <span className="t-callout secondary tabular">{room.members.length} de {MAX_MEMBERS}</span>
      </div>
      <ul className="members-list" aria-label="Integrantes">
        <AnimatePresence initial={false}>
          {room.members.map((m) => (
            <motion.li
              key={m.userId}
              className="member"
              layout
              initial={{ opacity: 0, scale: 0.4 }}
              animate={{ opacity: 1, scale: 1 }}
              exit={{ opacity: 0, scale: 0.6 }}
              transition={spring.bouncy}
            >
              <Avatar name={m.displayName} url={m.avatarUrl} size={44} />
              <span className="t-subhead member-name">{m.displayName}</span>
            </motion.li>
          ))}
        </AnimatePresence>
      </ul>
      {room.members.length < 2 && (
        <p className="t-subhead secondary members-hint">Invitá a tus amigos o pasales el link. Cuando entren, aparecen acá.</p>
      )}
    </div>
  )
}
