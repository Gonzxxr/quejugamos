// Las tipografías van incrustadas (data:): la página no puede pedir nada afuera (CSP) y tiene que verse igual
// que la app (dirección Cartelera, D-21).
import frauncesItalic from '@fontsource-variable/fraunces/files/fraunces-latin-opsz-italic.woff2?inline'
import fraunces from '@fontsource-variable/fraunces/files/fraunces-latin-opsz-normal.woff2?inline'
import instrumentSans from '@fontsource-variable/instrument-sans/files/instrument-sans-latin-wght-normal.woff2?inline'

type Outcome = 'success' | 'failed' | 'invalid'

/** Volanta, título en dos líneas (la segunda en itálica dorada) y bajada. */
const COPY: Record<Outcome, { kicker: string; title: string; accent: string; body: string; tone: string }> = {
  success: {
    kicker: 'Steam · conectado',
    title: 'Listo,',
    accent: 'ya entraste.',
    body: 'Volvé a QuéJugamos: tu cartelera te está esperando. Podés cerrar esta pestaña.',
    tone: '#ff5b36'
  },
  failed: {
    kicker: 'Steam · sin confirmar',
    title: 'No se pudo',
    accent: 'entrar.',
    body: 'Steam no confirmó el inicio de sesión. Volvé a la app e intentá de nuevo.',
    tone: '#ff6b5a'
  },
  invalid: {
    kicker: 'Enlace vencido o incompleto',
    title: 'Este enlace',
    accent: 'no es válido.',
    body: 'Iniciá sesión desde la app de QuéJugamos.',
    tone: '#f0a04b'
  }
}

/** Política de la página: solo sus estilos y las tipografías y la textura incrustadas. Sin scripts. */
export const CALLBACK_PAGE_CSP = "default-src 'none'; style-src 'unsafe-inline'; font-src data:; img-src data:"

const GRAIN =
  "url(\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='160' height='160'%3E%3Cfilter id='n'%3E%3CfeTurbulence baseFrequency='.8' numOctaves='2' stitchTiles='stitch'/%3E%3C/filter%3E%3Crect width='160' height='160' filter='url(%23n)' opacity='.05'/%3E%3C/svg%3E\")"

/** Página que ve el usuario en el navegador al volver de Steam. */
export function callbackPage(outcome: Outcome): string {
  const c = COPY[outcome]
  return `<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>QuéJugamos</title>
<style>
  @font-face { font-family: 'Fraunces'; font-style: normal; font-weight: 100 900; src: url(${fraunces}) format('woff2'); }
  @font-face { font-family: 'Fraunces'; font-style: italic; font-weight: 100 900; src: url(${frauncesItalic}) format('woff2'); }
  @font-face { font-family: 'Instrument Sans'; font-weight: 400 700; src: url(${instrumentSans}) format('woff2'); }
  :root { color-scheme: dark; }
  * { box-sizing: border-box; margin: 0; }
  body {
    min-height: 100vh; display: grid; align-items: center; padding: 48px 10vw;
    background: #14110e ${GRAIN}; color: #f2e9d8;
    font-family: 'Instrument Sans', system-ui, sans-serif; -webkit-font-smoothing: antialiased;
  }
  main { max-width: 560px; animation: rise .8s cubic-bezier(.22,1,.36,1) both; }
  .wordmark { font-family: 'Fraunces', Georgia, serif; font-size: 26px; font-weight: 600; letter-spacing: -.025em; }
  .wordmark i { color: #ff5b36; }
  .kicker {
    display: block; margin-top: 56px; font-size: 12px; font-weight: 600; letter-spacing: .14em;
    text-transform: uppercase; color: ${c.tone};
  }
  h1 {
    margin-top: 12px; font-family: 'Fraunces', Georgia, serif; font-weight: 400; font-size: clamp(44px, 8vw, 64px);
    line-height: 1; letter-spacing: -.035em; font-variation-settings: 'opsz' 144;
  }
  h1 em { color: #f7c873; animation: rise .8s .12s cubic-bezier(.22,1,.36,1) both; display: inline-block; }
  .rule { width: 64px; height: 1px; margin-top: 28px; background: #463c31; }
  p { margin-top: 20px; max-width: 420px; font-size: 16px; line-height: 1.55; color: #b3a693; }
  @keyframes rise { from { opacity: 0; transform: translateY(14px); } }
  @media (prefers-reduced-motion: reduce) { main, h1 em { animation: none; } }
</style>
</head>
<body>
  <main>
    <span class="wordmark">qué jugamos<i>?</i></span>
    <span class="kicker">${c.kicker}</span>
    <h1>${c.title}<br><em>${c.accent}</em></h1>
    <div class="rule"></div>
    <p>${c.body}</p>
  </main>
</body>
</html>`
}
