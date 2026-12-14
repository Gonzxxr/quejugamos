import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { UpdateState } from '@shared/api'
import { installApi, updateListeners } from '../test/fakeApi'
import { UpdateBanner, useUpdates } from './UpdateBanner'

function Harness() {
  return <UpdateBanner state={useUpdates()} />
}

describe('Aviso de versión nueva', () => {
  it('no aparece mientras no hay nada bajado', async () => {
    installApi()
    render(<Harness />)
    await act(async () => {})
    expect(screen.queryByText('Hay una versión nueva')).not.toBeInTheDocument()
  })

  it('aparece cuando la versión está lista y "Reiniciar" la instala', async () => {
    const api = installApi()
    render(<Harness />)
    await act(async () => {})

    act(() => updateListeners.forEach((l) => l({ kind: 'ready', version: '0.1.1', currentVersion: '0.1.0', enabled: true } satisfies UpdateState)))

    expect(await screen.findByText('Hay una versión nueva')).toBeInTheDocument()
    expect(screen.getByText(/0\.1\.1/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Reiniciar' }))
    expect(api.installUpdate).toHaveBeenCalled()
  })

  it('"Después" lo esconde (se instala solo al cerrar)', async () => {
    installApi()
    render(<Harness />)
    await act(async () => {})
    act(() => updateListeners.forEach((l) => l({ kind: 'ready', version: '0.1.1', currentVersion: '0.1.0', enabled: true })))

    await userEvent.click(await screen.findByRole('button', { name: 'Después' }))

    await waitFor(() => expect(screen.queryByText('Hay una versión nueva')).not.toBeInTheDocument(), { timeout: 3000 })
  })
})
