import { AnimatePresence, LayoutGroup, motion, useIsPresent } from 'motion/react'
import { Check, ChevronDown, ChevronRight, Tag, Users, X } from 'lucide-react'
import { useEffect, useState, type ReactNode } from 'react'
import type { RecommendationItem, RecommendationResult } from '@shared/api'
import { formatArs, formatUsd } from '../../lib/format'
import { spring, stagger } from '../../lib/motion'
import { Avatar } from '../Avatar'
import { Button } from '../Button'
import { Cover } from '../Cover'
import { FitBadge } from '../FitBadge'
import { Spinner } from '../Spinner'
import { BATCH, FEATURED } from './filters'

/** "vos" en el modo solo, "ustedes" en una sala: cambia los títulos y el texto de los motivos. */
export type Audience = 'solo' | 'group'

export interface GroupMember {
  userId: number
  displayName: string
  avatarUrl: string | null
}

interface Props {
  result: RecommendationResult
  audience: Audience
  /** Ya no hay más juegos con estos filtros (el backend devolvió menos de lo pedido). */
  exhausted: boolean
  loadingMore: boolean
  onLoadMore: () => void
  /** En una sala: los integrantes, para mostrar a quién le va a gustar cada juego. */
  members?: GroupMember[]
  /** El juego que eligió el grupo, si ya eligieron. */
  chosenGameId?: number | null
  /** Acción extra en el detalle (en una sala: "¡Jugamos este!"). */
  detailAction?: (item: RecommendationItem) => ReactNode
}

/** Las 3 principales, la lista larga con "Ver más" y el detalle al abrir un juego. Lo usan "Para vos" y la sala. */
export function RecResults({ result, audience, exhausted, loadingMore, onLoadMore, members, chosenGameId, detailAction }: Props) {
  const [open, setOpen] = useState<RecommendationItem | null>(null)
  const items = result.items
  const featured = items.slice(0, FEATURED)
  const more = items.slice(FEATURED)
  const group = audience === 'group'

  useEffect(() => {
    if (!open) return
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(null)
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open])

  return (
    <LayoutGroup>
      <ol className="rec-grid" aria-label="Recomendaciones">
        {featured.map((item, i) => (
          <RecommendationCard
            key={item.gameId}
            item={item}
            rank={i + 1}
            index={i}
            members={members}
            chosen={item.gameId === chosenGameId}
            onOpen={() => setOpen(item)}
          />
        ))}
      </ol>
      {result.message && <p className="rec-message t-callout secondary">{result.message}</p>}

      {more.length > 0 && (
        <section className="more" aria-labelledby="more-title">
          <div className="more-header">
            <h2 id="more-title" className="t-title-2">{group ? 'Más para ustedes' : 'Más para esta noche'}</h2>
            <span className="t-callout secondary tabular">{more.length} juegos</span>
          </div>
          <ol className="more-list glass" aria-label="Más recomendaciones">
            {more.map((item, i) => (
              <MoreRow
                key={item.gameId}
                item={item}
                rank={FEATURED + i + 1}
                index={i}
                chosen={item.gameId === chosenGameId}
                audience={audience}
                onOpen={() => setOpen(item)}
              />
            ))}
          </ol>
          <div className="more-footer">
            {exhausted ? (
              <p className="t-callout secondary">No hay más juegos nuevos con estos filtros.</p>
            ) : (
              <Button
                variant="secondary"
                size="lg"
                onClick={onLoadMore}
                disabled={loadingMore}
                icon={loadingMore ? <Spinner size={16} /> : <ChevronDown />}
              >
                {loadingMore ? 'Buscando…' : 'Ver más'}
              </Button>
            )}
          </div>
        </section>
      )}

      <p className="rec-fineprint t-footnote secondary">
        Precios en pesos estimados: dólar oficial más IVA (21%). Steam cobra en dólares.
      </p>

      <AnimatePresence>
        {open && (
          <Detail
            item={open}
            group={group}
            members={members}
            chosen={open.gameId === chosenGameId}
            action={detailAction?.(open)}
            onClose={() => setOpen(null)}
          />
        )}
      </AnimatePresence>
    </LayoutGroup>
  )
}

/** El precio va en su propia pastilla: se sacan de los motivos los que lo repiten. */
export function visibleReasons(item: RecommendationItem): string[] {
  return item.reasons.filter((r) => r !== 'Gratis' && !r.startsWith('US$'))
}

/** El precio como una entrada troquelada: pesos (lo que importa) y dólares (lo que cobra Steam). */
export function PricePill({ item }: { item: RecommendationItem }) {
  const p = item.price
  if (p.free) {
    return (
      <span className="ticket is-free">
        <span className="ticket-main">Gratis</span>
      </span>
    )
  }
  return (
    <span className="ticket tabular">
      {p.ars !== null && <span className="ticket-main">{formatArs(p.ars)}</span>}
      {p.usdCents !== null && <span className="ticket-side">{formatUsd(p.usdCents)}</span>}
      {p.discountPercent ? <span className="ticket-side ticket-off">-{p.discountPercent}%</span> : null}
    </span>
  )
}

/** "01", "02"... */
export const numeral = (n: number) => String(n).padStart(2, '0')

/** Cómo leer el puntaje de cada integrante (afinidad de 0 a 1 con lo que juega). */
export function fitLabel(score: number): string {
  return score >= 0.6 ? 'Encaja mucho' : score >= 0.3 ? 'Encaja bastante' : 'Encaja poco'
}

/** A quién le va a gustar: el avatar de cada integrante con un anillo que se llena según cuánto encaja. */
function PlayerFit({ item, members, size = 26 }: { item: RecommendationItem; members: GroupMember[]; size?: number }) {
  const byId = new Map(members.map((m) => [m.userId, m]))
  return (
    <ul className="fit" aria-label="Cuánto encaja con cada uno">
      {item.players.map((p) => {
        const m = byId.get(p.userId)
        const pct = Math.round(Math.max(0, Math.min(1, p.score)) * 100)
        return (
          <li key={p.userId} className="fit-player" title={`${p.displayName}: ${fitLabel(p.score).toLowerCase()}`}>
            <span className="fit-ring" style={{ ['--fit' as string]: `${pct}%`, width: size + 6, height: size + 6 }}>
              <Avatar name={p.displayName} url={m?.avatarUrl ?? null} size={size} />
            </span>
            <span className="visually-hidden">
              {p.displayName}: {fitLabel(p.score).toLowerCase()}
            </span>
          </li>
        )
      })}
    </ul>
  )
}

function ChosenBadge() {
  return (
    <span className="chosen-badge t-footnote">
      <Check size={12} aria-hidden="true" /> Elegido
    </span>
  )
}

function RecommendationCard({
  item,
  rank,
  index,
  members,
  chosen,
  onOpen
}: {
  item: RecommendationItem
  rank: number
  index: number
  members?: GroupMember[]
  chosen: boolean
  onOpen: () => void
}) {
  const reasons = visibleReasons(item)
  const feature = rank === 1
  return (
    <motion.li
      className={`rec-item ${feature ? 'is-feature' : 'is-small'}`}
      initial={{ opacity: 0, y: 24 }}
      animate={{ opacity: 1, y: 0 }}
      transition={stagger(index, 0.08)}
    >
      <motion.button
        type="button"
        layoutId={`rec-${item.gameId}`}
        className={`rec-card ${chosen ? 'is-chosen' : ''}`}
        onClick={onOpen}
        whileTap={{ scale: 0.99 }}
        transition={spring.smooth}
        aria-label={`${item.name}: ver por qué`}
      >
        <motion.div layoutId={`rec-cover-${item.gameId}`} className="rec-cover-wrap" transition={spring.smooth}>
          <Cover url={item.coverUrl} name={item.name} className="rec-cover" />
          {chosen && <ChosenBadge />}
        </motion.div>
        <div className="rec-body">
          <span className="t-numeral rec-numeral" aria-hidden="true">{numeral(rank)}</span>
          <motion.h2 layoutId={`rec-title-${item.gameId}`} className="rec-title" transition={spring.smooth}>
            {item.name}
          </motion.h2>
          {feature ? (
            <p className="rec-prose">
              {reasons.slice(0, 3).map((r, i) => (
                <span key={r}>{i === 0 ? <strong>{r}.</strong> : `${r}.`} </span>
              ))}
            </p>
          ) : (
            reasons[0] && <p className="rec-reason t-callout">{reasons[0]}.</p>
          )}
          <div className="rec-meta">
            <PricePill item={item} />
            <FitBadge fits={item.hardware} audience={members ? 'group' : 'solo'} />
            {feature && item.genres.length > 0 && <span className="t-footnote secondary">{item.genres.slice(0, 3).join(' · ')}</span>}
          </div>
          {members && item.players.length > 1 && <PlayerFit item={item} members={members} />}
          {!members && item.ownedBy.length > 0 && (
            <p className="rec-owned t-footnote">
              <Users size={13} aria-hidden="true" />
              Ya lo tiene{item.ownedBy.length > 1 ? 'n' : ''}: {item.ownedBy.join(', ')}
            </p>
          )}
          {feature && <span className="rec-more t-footnote">Ver por qué y abrir en Steam →</span>}
        </div>
      </motion.button>
    </motion.li>
  )
}

/** Fila de la lista larga: portada chica, nombre, el mejor motivo y el precio. Se abre igual que una tarjeta. */
function MoreRow({
  item,
  rank,
  index,
  chosen,
  audience,
  onOpen
}: {
  item: RecommendationItem
  rank: number
  index: number
  chosen: boolean
  audience: Audience
  onOpen: () => void
}) {
  const reason = visibleReasons(item)[0]
  return (
    <motion.li
      className="more-item"
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      transition={stagger(index % BATCH, 0.03, 0.35)}
    >
      <motion.button
        type="button"
        layoutId={`rec-${item.gameId}`}
        className={`more-row ${chosen ? 'is-chosen' : ''}`}
        onClick={onOpen}
        whileTap={{ scale: 0.99 }}
        transition={spring.smooth}
        aria-label={`${item.name}: ver por qué`}
      >
        <span className="more-rank t-numeral" aria-hidden="true">{numeral(rank)}</span>
        <motion.div layoutId={`rec-cover-${item.gameId}`} className="more-cover-wrap" transition={spring.smooth}>
          <Cover url={item.coverUrl} name={item.name} className="more-cover" />
        </motion.div>
        <span className="more-text">
          <motion.span layoutId={`rec-title-${item.gameId}`} className="more-name" transition={spring.smooth}>
            {item.name}
          </motion.span>
          <span className="t-subhead secondary more-reason">{reason ?? item.genres.slice(0, 3).join(' · ')}</span>
        </span>
        <span className="more-end">
          <FitBadge fits={item.hardware} audience={audience} compact />
          {chosen ? <ChosenBadge /> : <PricePill item={item} />}
        </span>
        <ChevronRight size={18} className="more-chevron" aria-hidden="true" />
      </motion.button>
    </motion.li>
  )
}

/** La tarjeta se expande a una hoja con todo el detalle (transición compartida, como en App Store). */
function Detail({
  item,
  group,
  members,
  chosen,
  action,
  onClose
}: {
  item: RecommendationItem
  group: boolean
  members?: GroupMember[]
  chosen: boolean
  action?: ReactNode
  onClose: () => void
}) {
  const reasons = visibleReasons(item)
  // Mientras se cierra (la tarjeta vuelve a su lugar con un resorte), la capa ya no bloquea clics ni es un diálogo.
  const present = useIsPresent()
  const byId = new Map((members ?? []).map((m) => [m.userId, m]))
  return (
    <div className="detail-layer" style={present ? undefined : { pointerEvents: 'none' }}>
      <motion.div
        className="detail-scrim"
        initial={{ opacity: 0 }}
        animate={{ opacity: 1 }}
        exit={{ opacity: 0 }}
        transition={{ duration: 0.25 }}
        onClick={onClose}
      />
      <motion.section
        layoutId={`rec-${item.gameId}`}
        className="detail-sheet"
        role={present ? 'dialog' : undefined}
        aria-modal={present ? 'true' : undefined}
        aria-labelledby="detail-title"
        transition={spring.smooth}
      >
        <motion.div layoutId={`rec-cover-${item.gameId}`} className="detail-cover-wrap" transition={spring.smooth}>
          <Cover url={item.coverUrl} name={item.name} className="detail-cover" />
          {chosen && <ChosenBadge />}
        </motion.div>
        <button type="button" className="detail-close" onClick={onClose} aria-label="Cerrar" autoFocus>
          <X size={16} aria-hidden="true" />
        </button>
        <motion.div
          className="detail-body"
          initial={{ opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0, transition: { ...spring.smooth, delay: 0.08 } }}
          exit={{ opacity: 0, transition: { duration: 0.1 } }}
        >
          <motion.h2 layoutId={`rec-title-${item.gameId}`} id="detail-title" className="t-title-1 detail-title" transition={spring.smooth}>
            {item.name}
          </motion.h2>
          <div className="rec-meta">
            <PricePill item={item} />
            <FitBadge fits={item.hardware} audience={group ? 'group' : 'solo'} />
            {item.genres.length > 0 && <span className="t-body secondary">{item.genres.join(' · ')}</span>}
          </div>

          {action && <div className="detail-action">{action}</div>}

          <h3 className="detail-section t-headline">{group ? 'Por qué se lo recomendamos' : 'Por qué te lo recomendamos'}</h3>
          <ul className="rec-reasons is-large">
            {reasons.map((r) => (
              <li key={r} className="t-body">
                <Check size={17} aria-hidden="true" />
                <span>{r}</span>
              </li>
            ))}
          </ul>

          {group && item.players.length > 1 && (
            <>
              <h3 className="detail-section t-headline">
                <Users size={14} aria-hidden="true" /> Para cada uno
              </h3>
              <ul className="fit-list">
                {[...item.players]
                  .sort((a, b) => b.score - a.score)
                  .map((p) => (
                    <li key={p.userId} className="fit-row">
                      <Avatar name={p.displayName} url={byId.get(p.userId)?.avatarUrl ?? null} size={28} />
                      <span className="t-body fit-name">{p.displayName}</span>
                      <span className="fit-meter" aria-hidden="true">
                        <motion.span
                          initial={{ scaleX: 0 }}
                          animate={{ scaleX: Math.max(0.04, Math.min(1, p.score)) }}
                          transition={{ ...spring.smooth, delay: 0.15 }}
                        />
                      </span>
                      <span className="t-subhead secondary fit-label">{fitLabel(p.score)}</span>
                    </li>
                  ))}
              </ul>
            </>
          )}

          {item.tags.length > 0 && (
            <>
              <h3 className="detail-section t-headline">
                <Tag size={14} aria-hidden="true" /> Tags de la comunidad
              </h3>
              <ul className="chips">
                {item.tags.slice(0, 12).map((t) => (
                  <li key={t} className="chip t-subhead">{t}</li>
                ))}
              </ul>
            </>
          )}
        </motion.div>
      </motion.section>
    </div>
  )
}

export function CardsSkeleton() {
  return (
    <ol className="rec-grid" aria-label="Buscando recomendaciones" aria-busy="true">
      {[0, 1, 2].map((i) => (
        <li key={i} className="rec-item">
          <div className="rec-card is-skeleton">
            <div className="rec-cover-wrap"><div className="cover rec-cover skeleton" /></div>
            <div className="rec-body">
              <span className="skeleton skeleton-line" style={{ width: '60%', height: 18 }} />
              <span className="skeleton skeleton-line" style={{ width: '40%' }} />
              <span className="skeleton skeleton-line" style={{ width: '85%', marginTop: 18 }} />
              <span className="skeleton skeleton-line" style={{ width: '75%' }} />
            </div>
          </div>
        </li>
      ))}
    </ol>
  )
}
