import { _electron as electron, test, type ElectronApplication, type Locator, type Page } from '@playwright/test'
import { execFileSync } from 'node:child_process'
import { mkdirSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { startFakeBackend, type FakeBackend } from '../fakeBackend'

/**
 * Clips para la página web: la app real contra el backend falso, con datos de demo (juegos, portadas y precios
 * reales del catálogo; los jugadores son inventados). Un cursor dibujado muestra qué se toca.
 */
const OUT = join(import.meta.dirname, 'out')
const FIXTURES = join(import.meta.dirname, 'fixtures')
const SIZE = { width: 1240, height: 820 }

async function launch(backend: FakeBackend, name: string): Promise<{ app: ElectronApplication; win: Page; start: () => void; save: () => Promise<void> }> {
  const dir = join(OUT, name)
  rmSync(dir, { recursive: true, force: true })
  mkdirSync(dir, { recursive: true })
  const app = await electron.launch({
    args: [join(import.meta.dirname, '..', '..')],
    env: { ...process.env, QJ_API_URL: backend.url, ELECTRON_RENDERER_URL: '', QJ_DISABLE_UPDATES: '1' }
  })
  await app.evaluate(({ shell }, api) => {
    shell.openExternal = async (url: string) => {
      if (url.startsWith(api)) await fetch(url, { redirect: 'follow' })
    }
  }, backend.url)
  const win = await app.firstWindow()
  await win.waitForLoadState('load')
  // Cuadros directo de Chromium (la grabación de video de Playwright deja la ventana de Electron sin pintar). Cada
  // cuadro llega con su hora, así el video respeta los tiempos reales de las animaciones.
  const cdp = await win.context().newCDPSession(win)
  const frames: { file: string; t: number }[] = []
  /** Desde qué hora empieza el clip (lo de antes, como el login, se descarta). Por hora y no por cuadro: Chromium
   * entrega los cuadros con algo de retraso. */
  let startAt = 0
  cdp.on('Page.screencastFrame', (f) => {
    const file = join(dir, `${String(frames.length).padStart(5, '0')}.jpg`)
    writeFileSync(file, Buffer.from(f.data, 'base64'))
    frames.push({ file, t: f.metadata.timestamp ?? Date.now() / 1000 })
    void cdp.send('Page.screencastFrameAck', { sessionId: f.sessionId }).catch(() => {})
  })
  await cdp.send('Page.startScreencast', { format: 'jpeg', quality: 92, everyNthFrame: 1 })
  return {
    app,
    win,
    start: () => {
      startAt = Date.now() / 1000
    },
    save: async () => {
      await cdp.send('Page.stopScreencast').catch(() => {})
      await app.close()
      const clip = frames.filter((f) => f.t >= startAt)
      if (clip.length === 0) throw new Error('No llegó ningún cuadro')
      // Lista para ffmpeg con la duración real de cada cuadro.
      const lines = clip.map((f, i) => `file '${f.file}'\nduration ${Math.max(0.001, (clip[i + 1]?.t ?? f.t + 0.04) - f.t).toFixed(4)}`)
      writeFileSync(join(dir, 'frames.txt'), `${lines.join('\n')}\nfile '${clip.at(-1)!.file}'\n`)
      execFileSync('ffmpeg', ['-y', '-loglevel', 'error', '-f', 'concat', '-safe', '0', '-i', join(dir, 'frames.txt'),
        '-vf', `fps=30,scale=1600:-2:flags=lanczos,format=yuv420p`, '-c:v', 'libx264', '-crf', '21', '-preset', 'slow',
        '-movflags', '+faststart', '-an', join(OUT, `${name}.mp4`)])
      console.log(name, clip.length, 'cuadros')
    }
  }
}

/** Un cursor dibujado (las grabaciones no muestran el del sistema). */
async function addCursor(win: Page) {
  await win.evaluate(() => {
    const c = document.createElement('div')
    c.id = 'demo-cursor'
    c.innerHTML =
      '<svg width="26" height="26" viewBox="0 0 24 24"><path d="M4 2 L4 19 L8.6 14.8 L11.6 21.4 L14.4 20.2 L11.4 13.6 L17.6 13.6 Z" fill="#fff" stroke="#101114" stroke-width="1.4" stroke-linejoin="round"/></svg>'
    Object.assign(c.style, {
      position: 'fixed', left: '0', top: '0', zIndex: '99999', pointerEvents: 'none',
      transform: 'translate(900px, 700px)', transition: 'transform 700ms cubic-bezier(0.22, 1, 0.36, 1)',
      filter: 'drop-shadow(0 2px 4px rgba(0,0,0,.5))'
    })
    document.body.appendChild(c)
  })
}

/** Una captura fija, sin el cursor dibujado. */
async function still(win: Page, file: string) {
  await win.evaluate(() => document.getElementById('demo-cursor')?.style.setProperty('opacity', '0'))
  await win.screenshot({ path: join(OUT, file) })
  await win.evaluate(() => document.getElementById('demo-cursor')?.style.setProperty('opacity', '1'))
}

async function moveTo(win: Page, target: Locator) {
  const box = await target.boundingBox()
  if (!box) throw new Error('El elemento no está a la vista')
  const x = box.x + box.width / 2 - 4
  const y = box.y + box.height / 2 - 3
  await win.evaluate(([px, py]) => {
    const c = document.getElementById('demo-cursor')!
    c.style.transform = `translate(${px}px, ${py}px)`
  }, [x, y])
  await win.waitForTimeout(800)
}

async function tap(win: Page, target: Locator) {
  await moveTo(win, target)
  await win.evaluate(() => {
    const c = document.getElementById('demo-cursor')!
    c.animate([{ scale: '1' }, { scale: '0.8' }, { scale: '1' }], { duration: 220 })
  })
  await target.click()
}

async function signIn(win: Page) {
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  // La barra lateral solo existe ya adentro (el login también dice «¿Qué jugamos hoy?»), y las recomendaciones cargadas.
  await win.getByRole('button', { name: 'Grupo' }).waitFor()
  await win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button').first().waitFor()
  await win.waitForTimeout(700)
}

test('grupo: invitar, entra el amigo, recomendar y elegir', async () => {
  const backend = await startFakeBackend(FIXTURES, 2)
  const { win, start, save } = await launch(backend, 'grupo')
  await win.getByRole('button', { name: 'Entrar con Steam' }).waitFor()
  await win.waitForTimeout(800)
  await win.screenshot({ path: join(OUT, 'login.png') })
  await signIn(win)
  await addCursor(win)
  await win.waitForTimeout(300)
  start()
  await win.waitForTimeout(500)
  await tap(win, win.getByRole('button', { name: 'Grupo' }))
  await win.waitForTimeout(500)
  await tap(win, win.getByRole('button', { name: 'Crear sala' }))
  await win.waitForTimeout(900)
  await tap(win, win.getByRole('button', { name: 'Invitar a Juan' }))
  await win.getByRole('list', { name: 'Integrantes' }).getByText('Juan').waitFor({ timeout: 15_000 })
  await win.waitForTimeout(1400)
  await still(win, 'sala.png')
  await tap(win, win.getByRole('button', { name: 'Recomendar para el grupo' }))
  const results = win.getByRole('heading', { name: 'Para ustedes' }).first()
  await results.waitFor()
  await win.waitForTimeout(400)
  await results.evaluate((el) => {
    // Que el título quede a la vista, debajo de la barra compacta de arriba.
    ;(el as HTMLElement).style.scrollMarginTop = '96px'
    el.scrollIntoView({ behavior: 'smooth', block: 'start' })
  })
  await win.waitForTimeout(2600)
  await still(win, 'para-ustedes.png')
  await tap(win, win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button').first())
  await win.waitForTimeout(1800)
  await tap(win, win.getByRole('button', { name: '¡Jugamos este!' }))
  await win.waitForTimeout(2400)
  await save()
  await backend.close()
})

test('invitación: un amigo te invita y entrás', async () => {
  const backend = await startFakeBackend(FIXTURES, 10_000)
  const { win, start, save } = await launch(backend, 'invitacion')
  await signIn(win)
  await addCursor(win)
  start()
  await win.waitForTimeout(1200)
  backend.friendInvitesMe()
  // La app consulta cada 10 s; para el clip, se fuerza la consulta volviendo a la ventana.
  await win.evaluate(() => document.dispatchEvent(new Event('visibilitychange')))
  const dialog = win.getByRole('dialog', { name: 'Juan te invitó a su sala' })
  await dialog.waitFor({ timeout: 15_000 })
  await win.waitForTimeout(1600)
  await tap(win, dialog.getByRole('button', { name: 'Entrar a la sala' }))
  await win.getByRole('list', { name: 'Integrantes' }).waitFor()
  await win.waitForTimeout(2200)
  await save()
  await backend.close()
})

test('para vos: filtros', async () => {
  const backend = await startFakeBackend(FIXTURES, 10_000)
  const { win, start, save } = await launch(backend, 'para-vos')
  await signIn(win)
  await addCursor(win)
  start()
  await win.waitForTimeout(1500)
  await still(win, 'para-vos.png')
  await tap(win, win.getByRole('radio', { name: 'Cooperativo' }))
  await win.waitForTimeout(1800)
  await tap(win, win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button').first())
  await win.waitForTimeout(2600)
  await win.keyboard.press('Escape')
  await win.waitForTimeout(800)
  await save()
  await backend.close()
})
