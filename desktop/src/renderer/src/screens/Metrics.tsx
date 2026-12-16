import { motion } from 'motion/react'
import { BarChart3, Table2, WifiOff } from 'lucide-react'
import { useState } from 'react'
import type { MetricsReport, Tally } from '@shared/api'
import { Button } from '../components/Button'
import { ANSWER_LABELS } from '../components/FeedbackCard'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { api, errorMessage } from '../lib/api'
import { formatPlaytime } from '../lib/format'
import { spring } from '../lib/motion'
import { useResource } from '../lib/useResource'

const pct = (rate: number | null) => (rate === null ? '—' : `${Math.round(rate * 100)}%`)
const closed = (t: Tally) => t.reached + t.notReached
const counts = (c: number, p: number) => `${c} ${c === 1 ? 'cerrado' : 'cerrados'} · ${p} ${p === 1 ? 'pendiente' : 'pendientes'}`

const dayMonth = new Intl.DateTimeFormat('es-AR', { day: 'numeric', month: 'short', timeZone: 'UTC' })

const STATUS: Record<MetricsReport['recent'][number]['status'], string> = {
  REACHED: 'Llegó',
  NOT_REACHED: 'No llegó',
  PENDING: 'Pendiente'
}

/**
 * La métrica principal (D-19), solo para administradores: de los juegos que alguien abrió en Steam o eligió su
 * grupo, cuántos llegaron a más de 2 horas en los 14 días siguientes. El porcentaje sale de los casos cerrados.
 */
export function Metrics() {
  const { state, reload } = useResource(() => api().adminMetrics())

  return (
    <>
      <PageHeader
        kicker="Solo para vos"
        title="Métricas"
        heading={
          <>
            ¿La app <span className="t-accent">sirve</span>?
          </>
        }
        subtitle="De lo que abren o eligen, cuánto terminan jugando."
      />
      <div className="page-body">
        {state.status === 'loading' && <div className="center-block"><Spinner size={22} label="Cargando" /></div>}
        {state.status === 'error' && state.error.kind !== 'unauthenticated' && (
          <div className="notice glass">
            <span className="notice-icon"><WifiOff size={26} aria-hidden="true" /></span>
            <h2 className="t-title-3">No pudimos traer las métricas</h2>
            <p className="secondary t-callout">{errorMessage(state.error)}</p>
            <Button variant="primary" onClick={() => void reload()}>Reintentar</Button>
          </div>
        )}
        {state.status === 'ready' && <Report report={state.data} />}
      </div>
    </>
  )
}

function Report({ report: r }: { report: MetricsReport }) {
  const hours = r.thresholdMinutes / 60
  return (
    <>
      <motion.section className="metric-hero glass" initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} transition={spring.smooth}>
        <span className="metric-hero-value tabular">{pct(r.overall.rate)}</span>
        <p className="t-body">
          {r.overall.rate === null
            ? `Todavía no hay casos cerrados: se cierran a los ${r.windowDays} días o cuando alguien pasa las ${hours} horas.`
            : `de los juegos abiertos o elegidos llegaron a más de ${hours} horas en ${r.windowDays} días`}
        </p>
        <p className="t-footnote secondary">
          Sobre {closed(r.overall)} casos cerrados (cada persona y juego cuenta una vez). Los pendientes no cuentan todavía.
        </p>
      </motion.section>

      <ul className="metric-tiles" aria-label="Casos">
        <Tile label="Llegaron" value={r.overall.reached} />
        <Tile label="No llegaron" value={r.overall.notReached} />
        <Tile label="Pendientes" value={r.overall.pending} hint={`dentro de los ${r.windowDays} días`} />
      </ul>

      <ul className="metric-tiles" aria-label="Por tipo">
        <Tile label="Abiertos en Steam" value={pct(r.opened.rate)} hint={counts(closed(r.opened), r.opened.pending)} />
        <Tile label="Elegidos en grupo" value={pct(r.chosen.rate)} hint={counts(closed(r.chosen), r.chosen.pending)} />
        <Tile
          label="Grupos donde llegó al menos la mitad"
          value={pct(r.groups.rate)}
          hint={counts(r.groups.succeeded + r.groups.failed, r.groups.pending)}
        />
      </ul>

      <FeedbackSection feedback={r.feedback} />
      {/* Un backend anterior a D-27 no lo manda: la sección no aparece, el resto sigue andando. */}
      {r.invites && <InvitesSection invites={r.invites} />}

      <WeeklyChart weeks={r.weeks} />

      <section className="metric-section" aria-labelledby="recent-title">
        <h2 id="recent-title" className="t-title-3">Últimos juegos abiertos o elegidos</h2>
        {r.recent.length === 0 ? (
          <p className="t-callout secondary">Todavía nadie abrió un juego desde la app.</p>
        ) : (
          <table className="metric-table glass">
            <thead>
              <tr>
                <th scope="col">Quién</th>
                <th scope="col">Juego</th>
                <th scope="col">Cómo</th>
                <th scope="col">Cuándo</th>
                <th scope="col" className="num">Jugado</th>
                <th scope="col">Estado</th>
              </tr>
            </thead>
            <tbody>
              {r.recent.map((c, i) => (
                <tr key={i}>
                  <td>{c.userName}</td>
                  <td>{c.gameName}</td>
                  <td className="secondary">{c.kind === 'CHOSEN' ? 'Elegido en grupo' : 'Abierto en Steam'}</td>
                  <td className="secondary tabular">{dayMonth.format(new Date(c.acceptedAt))}</td>
                  <td className="num tabular">{formatPlaytime(c.minutesNow)}</td>
                  <td><span className={`metric-status is-${c.status.toLowerCase()}`}>{STATUS[c.status]}</span></td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </>
  )
}

/** Respuestas de "¿Les gustó?" (D-26). Pocos números: tarjetas y una tabla, sin gráfico. */
function FeedbackSection({ feedback: f }: { feedback: MetricsReport['feedback'] }) {
  const liked = f.loved + f.ok + f.notForMe
  const share = (n: number) => (liked === 0 ? undefined : `${Math.round((n / liked) * 100)}% de ${liked}`)
  const whyNot = f.reasons.reduce((sum, x) => sum + x.count, 0)
  return (
    <section className="metric-section" aria-labelledby="feedback-title">
      <h2 id="feedback-title" className="t-title-3">¿Les gustó?</h2>
      {liked === 0 && whyNot === 0 && f.declined === 0 ? (
        <p className="t-callout secondary">Todavía nadie respondió. Se pregunta cuando se cierra cada caso.</p>
      ) : (
        <>
          <ul className="metric-tiles" aria-label="Los que llegaron a las 2 horas">
            <Tile label={ANSWER_LABELS.LOVED} value={f.loved} hint={share(f.loved)} />
            <Tile label={ANSWER_LABELS.OK} value={f.ok} hint={share(f.ok)} />
            <Tile label={ANSWER_LABELS.NOT_FOR_ME} value={f.notForMe} hint={share(f.notForMe)} />
          </ul>
          {whyNot > 0 && (
            <table className="metric-table glass">
              <caption className="visually-hidden">Por qué no llegaron</caption>
              <thead>
                <tr>
                  <th scope="col">Por qué no llegaron</th>
                  <th scope="col" className="num">Veces</th>
                </tr>
              </thead>
              <tbody>
                {f.reasons.map((x) => (
                  <tr key={x.answer}>
                    <td>{ANSWER_LABELS[x.answer]}</td>
                    <td className="num tabular">{x.count}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          {f.declined > 0 && (
            <p className="t-footnote secondary metric-footnote">
              {f.declined === 1 ? '1 persona prefirió no decir' : `${f.declined} personas prefirieron no decir`} por qué no llegó.
            </p>
          )}
        </>
      )}
    </section>
  )
}

/** Invitaciones (D-27): cuánta gente entró y llegó por invitación, y quiénes traen más. Todavía sin beneficios. */
function InvitesSection({ invites: v }: { invites: MetricsReport['invites'] }) {
  const empty = v.joinsByInvite === 0 && v.sent === 0
  return (
    <section className="metric-section" aria-labelledby="invites-title">
      <h2 id="invites-title" className="t-title-3">Invitaciones</h2>
      {empty ? (
        <p className="t-callout secondary">Todavía nadie entró por un link ni por una invitación.</p>
      ) : (
        <>
          <ul className="metric-tiles" aria-label="Invitaciones">
            <Tile label="Cuentas nuevas que trajeron" value={v.broughtIn} />
            <Tile label="Entradas por invitación" value={v.joinsByInvite} hint="por link o desde la app" />
            <Tile
              label="Invitaciones desde la app"
              value={v.sent}
              hint={v.sent === 0 ? undefined : `${v.accepted} aceptadas · ${v.declined} rechazadas`}
            />
          </ul>
          {v.topInviters.length > 0 && (
            <table className="metric-table glass">
              <caption className="visually-hidden">Quiénes trajeron más gente</caption>
              <thead>
                <tr>
                  <th scope="col">Quién invitó</th>
                  <th scope="col" className="num">Cuentas nuevas</th>
                  <th scope="col" className="num">Entradas</th>
                </tr>
              </thead>
              <tbody>
                {v.topInviters.map((x) => (
                  <tr key={x.displayName}>
                    <td>{x.displayName}</td>
                    <td className="num tabular">{x.broughtIn}</td>
                    <td className="num tabular">{x.joins}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </>
      )}
    </section>
  )
}

function Tile({ label, value, hint }: { label: string; value: number | string; hint?: string }) {
  return (
    <li className="metric-tile glass">
      <span className="t-footnote secondary metric-tile-label">{label}</span>
      <span className="metric-tile-value tabular">{value}</span>
      {hint && <span className="t-footnote secondary">{hint}</span>}
    </li>
  )
}

/**
 * Casos cerrados por semana, apilados: llegaron (azul) y no llegaron (naranja). Paleta validada con el validador de
 * la guía de visualización (modo oscuro, contra la superficie). Leyenda, tooltip por segmento y vista de tabla.
 */
function WeeklyChart({ weeks }: { weeks: MetricsReport['weeks'] }) {
  const [asTable, setAsTable] = useState(false)
  const [hover, setHover] = useState<number | null>(null)
  const max = Math.max(1, ...weeks.map((w) => w.reached + w.notReached))
  const ticks = niceTicks(max)
  const top = ticks[ticks.length - 1]!

  return (
    <section className="metric-section" aria-labelledby="weekly-title">
      <div className="metric-section-header">
        <h2 id="weekly-title" className="t-title-3">Casos cerrados por semana</h2>
        <Button variant="plain" icon={asTable ? <BarChart3 /> : <Table2 />} onClick={() => setAsTable((v) => !v)}>
          {asTable ? 'Ver gráfico' : 'Ver como tabla'}
        </Button>
      </div>
      {weeks.length === 0 ? (
        <p className="t-callout secondary">Todavía no hay semanas con casos cerrados.</p>
      ) : asTable ? (
        <table className="metric-table glass">
          <thead>
            <tr>
              <th scope="col">Semana del</th>
              <th scope="col" className="num">Llegaron</th>
              <th scope="col" className="num">No llegaron</th>
            </tr>
          </thead>
          <tbody>
            {weeks.map((w) => (
              <tr key={w.weekStart}>
                <td className="tabular">{dayMonth.format(new Date(w.weekStart))}</td>
                <td className="num tabular">{w.reached}</td>
                <td className="num tabular">{w.notReached}</td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : (
        <div className="weekly glass">
          <ul className="weekly-legend" aria-label="Referencias">
            <li><span className="swatch is-reached" aria-hidden="true" />Llegaron</li>
            <li><span className="swatch is-missed" aria-hidden="true" />No llegaron</li>
          </ul>
          <div className="weekly-chart" role="img" aria-label="Gráfico de casos cerrados por semana; la misma información está en la vista de tabla">
            {/* Eje, líneas y barras comparten la misma caja: así la escala es exacta. */}
            <div className="weekly-plot">
              {ticks.map((t) => (
                <span key={t} className="weekly-tick" style={{ bottom: `${(t / top) * 100}%` }} aria-hidden="true">
                  <span className="weekly-tick-label tabular">{t}</span>
                </span>
              ))}
              <div className="weekly-cols">
                {weeks.map((w, i) => {
                  const total = w.reached + w.notReached
                  return (
                    <div
                      key={w.weekStart}
                      className="weekly-col"
                      onMouseEnter={() => setHover(i)}
                      onMouseLeave={() => setHover((h) => (h === i ? null : h))}
                    >
                      <div className="weekly-stack" style={{ height: `${(total / top) * 100}%` }}>
                        {w.notReached > 0 && <span className="seg is-missed" style={{ flexGrow: w.notReached }} />}
                        {w.reached > 0 && <span className="seg is-reached" style={{ flexGrow: w.reached }} />}
                      </div>
                      {hover === i && (
                        <span className="weekly-tip t-footnote" role="tooltip" style={{ bottom: `calc(${(total / top) * 100}% + 8px)` }}>
                          <strong>Semana del {dayMonth.format(new Date(w.weekStart))}</strong>
                          <span>{w.reached} {w.reached === 1 ? 'llegó' : 'llegaron'} · {w.notReached} no {w.notReached === 1 ? 'llegó' : 'llegaron'}</span>
                        </span>
                      )}
                    </div>
                  )
                })}
              </div>
            </div>
            <div className="weekly-labels" aria-hidden="true">
              {weeks.map((w) => (
                <span key={w.weekStart} className="weekly-label t-footnote secondary tabular">{dayMonth.format(new Date(w.weekStart))}</span>
              ))}
            </div>
          </div>
        </div>
      )}
    </section>
  )
}

/** Marcas del eje redondas: 0, 1, 2... o 0, 5, 10... hasta cubrir el máximo. */
function niceTicks(max: number): number[] {
  const step = max <= 5 ? 1 : max <= 10 ? 2 : max <= 25 ? 5 : Math.ceil(max / 5 / 10) * 10
  const out: number[] = []
  for (let t = 0; t < max + step; t += step) out.push(t)
  return out
}
