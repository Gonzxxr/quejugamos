import type { Invite } from '../shared/api'
import { normalizeRoomCode } from './app'

/** `quejugamos://join/ABC234` o `quejugamos://join/ABC234?de=7` (D-27). Nada más: cualquier otra forma se descarta. */
const INVITE_LINK = /^quejugamos:\/\/join\/([A-Za-z0-9]{6})\/?(?:\?de=([1-9][0-9]{0,11}))?\/?$/i

export const INVITE_PROTOCOL = 'quejugamos'

/**
 * Lee un link de invitación. El link viene de afuera (de un navegador o de un chat), así que se trata como entrada no
 * confiable: el código tiene que ser uno válido y quien invita, un número entero seguro.
 */
export function parseInviteLink(raw: unknown): Invite | null {
  if (typeof raw !== 'string' || raw.length > 64) return null
  const m = INVITE_LINK.exec(raw.trim())
  if (!m) return null
  const code = normalizeRoomCode(m[1])
  if (!code) return null
  const invitedBy = m[2] ? Number(m[2]) : null
  return { code, invitedBy: invitedBy !== null && Number.isSafeInteger(invitedBy) ? invitedBy : null }
}

/** La invitación que llegó y todavía no se aceptó ni se descartó. Se guarda acá porque puede llegar antes del login. */
export class Invites {
  private current: Invite | null = null

  constructor(private readonly onReceive: (invite: Invite) => void = () => {}) {}

  get pending(): Invite | null {
    return this.current
  }

  /** Revisa los argumentos con los que se abrió la app (Windows y Linux pasan el link ahí). */
  receiveFromArgv(argv: readonly string[]): boolean {
    for (const arg of argv) if (this.receive(arg)) return true
    return false
  }

  /** `true` si era un link de invitación válido. La última invitación reemplaza a la anterior. */
  receive(raw: unknown): boolean {
    const invite = parseInviteLink(raw)
    if (!invite) return false
    this.current = invite
    this.onReceive(invite)
    return true
  }

  dismiss(): void {
    this.current = null
  }
}
