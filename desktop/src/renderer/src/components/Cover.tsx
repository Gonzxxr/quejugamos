import { useState } from 'react'

/**
 * Portada de Steam (header 460×215). Aparece con un fundido cuando termina de cargar; si no hay o falla,
 * una ficha de papel con la inicial en serif, para que la grilla nunca tenga huecos.
 */
export function Cover({ url, name, className = '' }: { url: string | null; name: string; className?: string }) {
  const [state, setState] = useState<'loading' | 'ok' | 'failed'>(url ? 'loading' : 'failed')
  return (
    <div className={`cover ${className}`} data-state={state}>
      {state === 'failed' ? (
        <div className="cover-fallback">
          <span>{name.trim().charAt(0).toUpperCase()}</span>
        </div>
      ) : (
        <>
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
