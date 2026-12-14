import { useState } from 'react'

/**
 * Portada de Steam (header 460×215). Aparece con un fundido cuando termina de cargar; si no hay o falla,
 * un degradé con la inicial, para que la grilla nunca tenga huecos.
 */
export function Cover({
  url,
  name,
  className = '',
  backdrop = false
}: {
  url: string | null
  name: string
  className?: string
  /** Una copia desenfocada detrás: si el espacio no tiene la proporción de la portada, se ve entera sin bandas. */
  backdrop?: boolean
}) {
  const [state, setState] = useState<'loading' | 'ok' | 'failed'>(url ? 'loading' : 'failed')
  const hue = [...name].reduce((h, c) => (h * 31 + c.charCodeAt(0)) % 360, 7)
  return (
    <div className={`cover ${className}`} data-state={state}>
      {state === 'failed' ? (
        <div
          className="cover-fallback"
          style={{ background: `linear-gradient(135deg, hsl(${hue} 45% 32%), hsl(${(hue + 40) % 360} 55% 18%))` }}
        >
          <span>{name.trim().charAt(0).toUpperCase()}</span>
        </div>
      ) : (
        <>
          {backdrop && <img src={url!} alt="" aria-hidden="true" className="cover-backdrop" />}
          <img
            className="cover-image"
            src={url!}
            alt=""
            loading="lazy"
            decoding="async"
            onLoad={() => setState('ok')}
            onError={() => setState('failed')}
          />
        </>
      )}
    </div>
  )
}
