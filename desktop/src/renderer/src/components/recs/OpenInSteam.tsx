import { Check, ExternalLink } from 'lucide-react'
import { useState } from 'react'
import type { RecommendationItem } from '@shared/api'
import { api, errorMessage } from '../../lib/api'
import { Button } from '../Button'
import { useToast } from '../Toast'

/**
 * "Ver en Steam" (D-19): abre el juego en Steam y cuenta como elegido para la métrica. Si abrís varios, se miden
 * todos. Sin número de Steam conocido, no se muestra.
 */
export function OpenInSteam({ recommendationId, item }: { recommendationId: number; item: RecommendationItem }) {
  const toast = useToast()
  const [opened, setOpened] = useState(false)
  if (!item.steamAppId) return null
  return (
    <Button
      variant={opened ? 'secondary' : 'primary'}
      size="lg"
      icon={opened ? <Check /> : <ExternalLink />}
      onClick={() => {
        setOpened(true)
        void api()
          .openGame(recommendationId, item.gameId, item.steamAppId!)
          .then((r) => {
            if (!r.ok && r.error.kind !== 'offline') toast(errorMessage(r.error))
          })
      }}
    >
      {opened ? 'Abierto en Steam' : 'Ver en Steam'}
    </Button>
  )
}
