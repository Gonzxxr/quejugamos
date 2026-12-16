import { describe, expect, it, vi } from 'vitest'
import { Invites, parseInviteLink } from './invites'

describe('parseInviteLink', () => {
  it('lee el código y quien invita', () => {
    expect(parseInviteLink('quejugamos://join/K7M2QX?de=7')).toEqual({ code: 'K7M2QX', invitedBy: 7 })
  })

  it('sin quien invita, queda vacío', () => {
    expect(parseInviteLink('quejugamos://join/K7M2QX')).toEqual({ code: 'K7M2QX', invitedBy: null })
  })

  it('acepta minúsculas y la barra final que agrega Windows', () => {
    expect(parseInviteLink('QUEJUGAMOS://join/k7m2qx/')).toEqual({ code: 'K7M2QX', invitedBy: null })
    expect(parseInviteLink('quejugamos://join/k7m2qx/?de=3')).toEqual({ code: 'K7M2QX', invitedBy: 3 })
  })

  it('descarta todo lo que no sea exactamente un link de invitación', () => {
    for (const bad of [
      '',
      'quejugamos://join/',
      'quejugamos://join/K7M2Q', // corto
      'quejugamos://join/K7M2QXX', // largo
      'quejugamos://join/K7M2QO', // la O no existe en el alfabeto
      'quejugamos://otra/K7M2QX',
      'https://example.com/join/K7M2QX',
      'quejugamos://join/K7M2QX?de=abc',
      'quejugamos://join/K7M2QX?de=0',
      'quejugamos://join/K7M2QX?de=-1',
      'quejugamos://join/K7M2QX?de=1&x=2',
      'quejugamos://join/K7M2QX/../x',
      'quejugamos://join/K7M2QX?de=1000000000000000',
      '--inspect=9229',
      '/usr/bin/quejugamos'
    ]) {
      expect(parseInviteLink(bad), bad).toBeNull()
    }
    expect(parseInviteLink(42)).toBeNull()
    expect(parseInviteLink(null)).toBeNull()
    expect(parseInviteLink('quejugamos://join/K7M2QX?de=' + '1'.repeat(80))).toBeNull()
  })
})

describe('Invites', () => {
  it('guarda la invitación y avisa', () => {
    const onReceive = vi.fn()
    const invites = new Invites(onReceive)

    expect(invites.receive('quejugamos://join/K7M2QX?de=7')).toBe(true)

    expect(invites.pending).toEqual({ code: 'K7M2QX', invitedBy: 7 })
    expect(onReceive).toHaveBeenCalledWith({ code: 'K7M2QX', invitedBy: 7 })
  })

  it('ignora lo que no es un link, sin pisar la invitación que ya esperaba', () => {
    const onReceive = vi.fn()
    const invites = new Invites(onReceive)
    invites.receive('quejugamos://join/K7M2QX')

    expect(invites.receive('quejugamos://join/MAL')).toBe(false)

    expect(invites.pending?.code).toBe('K7M2QX')
    expect(onReceive).toHaveBeenCalledTimes(1)
  })

  it('la última invitación reemplaza a la anterior', () => {
    const invites = new Invites()
    invites.receive('quejugamos://join/K7M2QX')
    invites.receive('quejugamos://join/ABC234?de=2')

    expect(invites.pending).toEqual({ code: 'ABC234', invitedBy: 2 })
  })

  it('busca el link entre los argumentos con los que se abrió la app', () => {
    const invites = new Invites()

    expect(invites.receiveFromArgv(['/opt/quejugamos', '--no-sandbox', 'quejugamos://join/K7M2QX?de=4'])).toBe(true)
    expect(invites.pending).toEqual({ code: 'K7M2QX', invitedBy: 4 })
    expect(new Invites().receiveFromArgv(['/opt/quejugamos', '--no-sandbox'])).toBe(false)
  })

  it('descartar la deja vacía', () => {
    const invites = new Invites()
    invites.receive('quejugamos://join/K7M2QX')

    invites.dismiss()

    expect(invites.pending).toBeNull()
  })
})
