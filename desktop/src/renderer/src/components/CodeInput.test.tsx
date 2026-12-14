import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { CodeInput } from './CodeInput'

function Harness({ onComplete = vi.fn() }: { onComplete?: (c: string) => void }) {
  const [v, setV] = useState('')
  return (
    <>
      <CodeInput value={v} onChange={setV} onComplete={onComplete} />
      <output data-testid="value">{v}</output>
    </>
  )
}

const cells = () => screen.getAllByRole('textbox')
const value = () => screen.getByTestId('value').textContent

describe('CodeInput', () => {
  it('escribir avanza solo, pasa a mayúsculas y avisa al completar', async () => {
    const onComplete = vi.fn()
    render(<Harness onComplete={onComplete} />)

    await userEvent.click(cells()[0]!)
    await userEvent.keyboard('k7m2qx')

    expect(value()).toBe('K7M2QX')
    expect(onComplete).toHaveBeenCalledWith('K7M2QX')
  })

  it('ignora los caracteres que no existen en los códigos (0, O, 1, I, L)', async () => {
    render(<Harness />)
    await userEvent.click(cells()[0]!)
    await userEvent.keyboard('O0I1Lk')

    expect(value()).toBe('K')
  })

  it('pegar el código entero llena todas las casillas', () => {
    const onComplete = vi.fn()
    render(<Harness onComplete={onComplete} />)

    fireEvent.paste(cells()[2]!, { clipboardData: { getData: () => ' k7m-2qx ' } })

    expect(value()).toBe('K7M2QX')
    expect(onComplete).toHaveBeenCalledWith('K7M2QX')
  })

  it('Borrar vuelve a la casilla anterior', async () => {
    render(<Harness />)
    await userEvent.click(cells()[0]!)
    await userEvent.keyboard('K7M')
    await userEvent.keyboard('{Backspace}{Backspace}')

    expect(value()).toBe('K')
    expect(cells()[1]).toHaveFocus()
  })
})
