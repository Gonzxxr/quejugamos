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
      // Lista para ffmpeg con la duración real de cada cuadro. Los tiempos muertos (esperar a que entre alguien) se
      // acortan a 1,5 s, y el último cuadro se sostiene un poco antes del fundido.
      const durations = clip.map((f, i) => (i === clip.length - 1 ? 0.9 : Math.min(1.5, Math.max(0.001, clip[i + 1]!.t - f.t))))
      const lines = clip.map((f, i) => `file '${f.file}'\nduration ${durations[i]!.toFixed(4)}`)
      writeFileSync(join(dir, 'frames.txt'), `${lines.join('\n')}\nfile '${clip.at(-1)!.file}'\n`)
      const total = durations.reduce((a, b) => a + b, 0)
      // Entra y sale con un fundido corto al color de fondo: así la repetición del clip no se nota como un corte.
      const fades = `fade=t=in:st=0:d=0.35:color=0x101114,fade=t=out:st=${(total - 0.45).toFixed(2)}:d=0.45:color=0x101114`
      execFileSync('ffmpeg', ['-y', '-loglevel', 'error', '-f', 'concat', '-safe', '0', '-i', join(dir, 'frames.txt'),
        '-vf', `fps=30,scale=1600:-2:flags=lanczos,${fades},format=yuv420p`, '-c:v', 'libx264', '-crf', '21', '-preset', 'slow',
        '-movflags', '+faststart', '-an', join(OUT, `${name}.mp4`)])
      console.log(name, clip.length, 'cuadros')
    }
  }
}

// ---------------------------------------------------------------------------------------------------------------
// Cursor: el dibujado sigue al mouse de verdad (que Playwright mueve por eventos), así se ven los efectos de pasar
// por encima y el clic es un clic real. Se mueve por una curva, acelera y frena como una mano, y nunca salta.

/** Azar con semilla: cada grabación sale igual. */
let seed = 7
const rand = (min = 0, max = 1) => {
  seed = (seed * 16807) % 2147483647
  return min + ((seed - 1) / 2147483646) * (max - min)
}
const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

/** Dónde está el mouse (en coordenadas de la ventana). */
let pos = { x: 700, y: 560 }

async function addCursor(win: Page) {
  seed = 7
  pos = { x: 700, y: 560 }
  await win.evaluate(([x, y]) => {
    const c = document.createElement('div')
    c.id = 'demo-cursor'
    c.innerHTML =
      '<div class="tip"><svg width="26" height="26" viewBox="0 0 24 24"><path d="M4 2 L4 19 L8.6 14.8 L11.6 21.4 L14.4 20.2 L11.4 13.6 L17.6 13.6 Z" fill="#fff" stroke="#101114" stroke-width="1.4" stroke-linejoin="round"/></svg></div>'
    // left/top y no transform: cada movimiento pinta un cuadro nuevo (una animación solo de composición no siempre
    // llega a la grabación, y el cursor parecía saltar).
    Object.assign(c.style, {
      position: 'fixed', left: `${x - 4}px`, top: `${y - 2}px`, zIndex: '99999', pointerEvents: 'none',
      filter: 'drop-shadow(0 2px 4px rgba(0,0,0,.45))'
    })
    const tip = c.firstElementChild as HTMLElement
    tip.style.transformOrigin = '4px 2px'
    document.body.appendChild(c)
    document.addEventListener('mousemove', (e) => {
      c.style.left = `${e.clientX - 4}px`
      c.style.top = `${e.clientY - 2}px`
    }, true)
    document.addEventListener('mousedown', (e) => {
      tip.animate([{ transform: 'scale(1)' }, { transform: 'scale(0.82)' }], { duration: 90, fill: 'forwards' })
      // Un anillo suave donde se hizo clic.
      const ring = document.createElement('div')
      Object.assign(ring.style, {
        position: 'fixed', left: `${e.clientX}px`, top: `${e.clientY}px`, width: '0px', height: '0px', zIndex: '99998',
        pointerEvents: 'none', borderRadius: '50%', border: '2px solid rgba(255,255,255,.55)', translate: '-50% -50%'
      })
      document.body.appendChild(ring)
      ring.animate(
        [{ width: '6px', height: '6px', opacity: 0.9 }, { width: '44px', height: '44px', opacity: 0 }],
        { duration: 480, easing: 'cubic-bezier(0.22, 1, 0.36, 1)' }
      ).onfinish = () => ring.remove()
    }, true)
    document.addEventListener('mouseup', () => {
      tip.animate([{ transform: 'scale(0.82)' }, { transform: 'scale(1)' }], { duration: 160, fill: 'forwards', easing: 'cubic-bezier(0.3, 1.4, 0.5, 1)' })
    }, true)
  }, [pos.x, pos.y])
  await win.mouse.move(pos.x, pos.y)
}

/** Lleva el mouse hasta `to` por una curva, a unos 60 pasos por segundo. */
async function glide(win: Page, to: { x: number; y: number }, speed = 1) {
  const from = { ...pos }
  const dx = to.x - from.x
  const dy = to.y - from.y
  const dist = Math.hypot(dx, dy)
  if (dist < 1) return
  const duration = Math.min(1050, Math.max(380, 260 + dist * 0.55)) / speed
  // La curva: se aparta un poco de la recta, hacia un lado al azar.
  const bend = rand(-1, 1) * Math.min(90, dist * 0.16)
  const nx = -dy / dist
  const ny = dx / dist
  const c1 = { x: from.x + dx * 0.3 + nx * bend, y: from.y + dy * 0.3 + ny * bend }
  const c2 = { x: from.x + dx * 0.78 + nx * bend * 0.35, y: from.y + dy * 0.78 + ny * bend * 0.35 }
  const at = (t: number) => {
    const u = 1 - t
    return {
      x: u * u * u * from.x + 3 * u * u * t * c1.x + 3 * u * t * t * c2.x + t * t * t * to.x,
      y: u * u * u * from.y + 3 * u * u * t * c1.y + 3 * u * t * t * c2.y + t * t * t * to.y
    }
  }
  const t0 = Date.now()
  for (;;) {
    const t = Math.min(1, (Date.now() - t0) / duration)
    // Aceleración suave al principio, frenada larga al final.
    const k = t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2
    const p = at(k)
    await win.mouse.move(p.x, p.y)
    pos = p
    if (t >= 1) break
    await sleep(14)
  }
}

/** Esperar con la mano apoyada: el cursor se corre apenas, sin quedar congelado. */
async function rest(win: Page, ms: number) {
  const end = Date.now() + ms
  if (ms > 700) {
    const drift = { x: pos.x + rand(-18, 18), y: pos.y + rand(-10, 14) }
    await glide(win, drift, 0.35)
  }
  const left = end - Date.now()
  if (left > 0) await sleep(left)
}

/** Ir hasta el elemento (a un punto cerca del centro, no al centro exacto) y hacer clic. */
async function tap(win: Page, target: Locator) {
  await target.scrollIntoViewIfNeeded()
  const box = await target.boundingBox()
  if (!box) throw new Error('El elemento no está a la vista')
  await glide(win, {
    x: box.x + box.width * (0.5 + rand(-0.14, 0.14)),
    y: box.y + box.height * (0.5 + rand(-0.16, 0.16))
  })
  await sleep(rand(110, 220))
  await win.mouse.down()
  await sleep(rand(70, 110))
  await win.mouse.up()
}

/** Bajar con la rueda hasta que `target` quede a `top` px del borde de arriba, como alguien que scrollea. */
async function scrollTo(win: Page, target: Locator, top = 96) {
  for (let i = 0; i < 60; i++) {
    const box = await target.boundingBox()
    if (!box) return
    const left = box.y - top
    if (Math.abs(left) < 6) return
    await win.mouse.wheel(0, Math.sign(left) * Math.min(Math.abs(left), rand(70, 120)))
    await sleep(rand(16, 28))
  }
}

/** Una captura fija, sin el cursor dibujado. */
async function still(win: Page, file: string) {
  await win.evaluate(() => document.getElementById('demo-cursor')?.style.setProperty('opacity', '0'))
  await win.screenshot({ path: join(OUT, file) })
  await win.evaluate(() => document.getElementById('demo-cursor')?.style.setProperty('opacity', '1'))
}

async function signIn(win: Page) {
  await win.getByRole('button', { name: 'Entrar con Steam' }).click()
  // La barra lateral solo existe ya adentro (el login también dice «¿Qué jugamos hoy?»), y las recomendaciones cargadas.
  await win.getByRole('button', { name: 'Grupo' }).waitFor()
  await win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button').first().waitFor()
  await win.waitForTimeout(700)
}

test('grupo: invitar, entra el amigo, recomendar y elegir', async () => {
  const backend = await startFakeBackend(FIXTURES, 1)
  const { win, start, save } = await launch(backend, 'grupo')
  await win.getByRole('button', { name: 'Entrar con Steam' }).waitFor()
  await win.waitForTimeout(800)
  await win.screenshot({ path: join(OUT, 'login.png') })
  await signIn(win)
  await addCursor(win)
  start()
  await rest(win, 700)
  await tap(win, win.getByRole('button', { name: 'Grupo' }))
  await rest(win, 600)
  await tap(win, win.getByRole('button', { name: 'Crear sala' }))
  await rest(win, 900)
  await tap(win, win.getByRole('button', { name: 'Invitar a Juan' }))
  await rest(win, 800)
  await win.getByRole('list', { name: 'Integrantes' }).getByText('Juan').waitFor({ timeout: 15_000 })
  await rest(win, 1100)
  await still(win, 'sala.png')
  await tap(win, win.getByRole('button', { name: 'Recomendar para el grupo' }))
  const results = win.getByRole('heading', { name: 'Para ustedes' }).first()
  await results.waitFor()
  await rest(win, 500)
  await glide(win, { x: pos.x + rand(-60, 60), y: 520 })
  await scrollTo(win, results)
  await rest(win, 1800)
  await still(win, 'para-ustedes.png')
  await tap(win, win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button').first())
  await rest(win, 1700)
  await tap(win, win.getByRole('button', { name: '¡Jugamos este!' }))
  await rest(win, 2000)
  await save()
  await backend.close()
})

test('invitación: un amigo te invita y entrás', async () => {
  const backend = await startFakeBackend(FIXTURES, 10_000)
  const { win, start, save } = await launch(backend, 'invitacion')
  await signIn(win)
  await addCursor(win)
  start()
  await rest(win, 1000)
  backend.friendInvitesMe()
  // La app consulta cada 10 s; para el clip, se fuerza la consulta volviendo a la ventana.
  await win.evaluate(() => document.dispatchEvent(new Event('visibilitychange')))
  const dialog = win.getByRole('dialog', { name: 'Juan te invitó a su sala' })
  await dialog.waitFor({ timeout: 15_000 })
  await rest(win, 1300)
  await tap(win, dialog.getByRole('button', { name: 'Entrar a la sala' }))
  await win.getByRole('list', { name: 'Integrantes' }).waitFor()
  await rest(win, 1900)
  await save()
  await backend.close()
})

test('para vos: filtros', async () => {
  const backend = await startFakeBackend(FIXTURES, 10_000)
  const { win, start, save } = await launch(backend, 'para-vos')
  await signIn(win)
  await addCursor(win)
  await still(win, 'para-vos.png')
  start()
  await rest(win, 1200)
  await tap(win, win.getByRole('radio', { name: 'Cooperativo' }))
  await rest(win, 1500)
  await tap(win, win.getByRole('list', { name: 'Recomendaciones' }).getByRole('button').first())
  await rest(win, 2400)
  await tap(win, win.getByRole('button', { name: 'Cerrar', exact: true }))
  await rest(win, 900)
  await save()
  await backend.close()
})
