import { useCallback, useEffect, useRef, useState } from 'react'
import type { ApiError, Room, SharedFilters } from '@shared/api'
import { DEFAULT_FILTERS, describeChange, fromRequest, toRequest, type FilterState } from '../components/recs/filters'
import { loadStyles } from '../components/recs/RecFilters'
import { api } from './api'

/** Varios toques seguidos se mandan juntos. */
const SEND_AFTER_MS = 350
const NOTE_MS = 6000

/**
 * Los filtros de la sala, iguales para todos (D-47). Un cambio mío se ve al instante y se manda; los de los demás
 * llegan con el sondeo de la sala. Mientras tengo algo sin mandar no se pisa lo que estoy tocando: el mío queda último.
 */
export function useRoomFilters(room: Room, meId: number | undefined, onError: (error: ApiError) => void) {
  const [filters, setFilters] = useState<FilterState>(() => (room.filters ? fromRequest(room.filters.values) : DEFAULT_FILTERS))
  const [note, setNote] = useState<{ id: number; who: string; what: string } | null>(null)
  const shown = useRef(filters)
  const version = useRef(room.filters?.version ?? 0)
  const pending = useRef<FilterState | null>(null)
  const sending = useRef<Promise<void>>(undefined)
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined)
  const noteTimer = useRef<ReturnType<typeof setTimeout>>(undefined)
  const latestError = useRef(onError)
  latestError.current = onError
  const roomId = room.id

  /** Manda lo pendiente, y termina cuando la sala ya lo tiene. */
  const flush = useCallback(async () => {
    clearTimeout(timer.current)
    while (sending.current || pending.current) {
      if (sending.current) {
        await sending.current
        continue
      }
      const mine = pending.current!
      pending.current = null
      sending.current = api()
        .setRoomFilters(roomId, toRequest(mine))
        .then((r) => {
          if (r.ok) version.current = Math.max(version.current, r.data.filters?.version ?? 0)
          else {
            // No llegó: el próximo sondeo vuelve a mostrar lo que tiene la sala.
            version.current = -1
            latestError.current(r.error)
          }
        })
        .finally(() => {
          sending.current = undefined
        })
    }
  }, [roomId])

  const change = useCallback(
    (next: FilterState) => {
      shown.current = next
      pending.current = next
      setFilters(next)
      setNote(null)
      clearTimeout(timer.current)
      timer.current = setTimeout(() => void flush(), SEND_AFTER_MS)
    },
    [flush]
  )

  const receive = useCallback(
    (incoming: SharedFilters | null | undefined) => {
      if (pending.current || sending.current) return
      if (!incoming || incoming.version <= version.current) return
      version.current = incoming.version
      const before = shown.current
      const next = fromRequest(incoming.values)
      if (JSON.stringify(toRequest(before)) === JSON.stringify(toRequest(next))) return
      shown.current = next
      setFilters(next)
      if (!incoming.changedBy || incoming.changedById === meId) return
      const who = incoming.changedBy
      void loadStyles().then((styles) => {
        clearTimeout(noteTimer.current)
        setNote({ id: incoming.version, who, what: describeChange(before, next, styles) })
        noteTimer.current = setTimeout(() => setNote(null), NOTE_MS)
      })
    },
    [meId]
  )

  // Si se va de la pantalla con un cambio sin mandar, se manda igual.
  useEffect(
    () => () => {
      clearTimeout(noteTimer.current)
      void flush()
    },
    [flush]
  )

  return { filters, change, receive, flush, note }
}
