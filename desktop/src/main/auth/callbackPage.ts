// Las tipografías van incrustadas (data:): la página no puede pedir nada afuera (CSP) y tiene que verse igual
// que la app (dirección Club, D-24).
import bricolage from '@fontsource-variable/bricolage-grotesque/files/bricolage-grotesque-latin-wght-normal.woff2?inline'
import geist from '@fontsource-variable/geist/files/geist-latin-wght-normal.woff2?inline'

type Outcome = 'success' | 'failed' | 'invalid'

/** Línea chica, título (la palabra importante va resaltada en lima) y bajada. */
const COPY: Record<Outcome, { kicker: string; before: string; mark: string; after: string; body: string; dot: string }> = {
  success: {
    kicker: 'Steam · conectado',
    before: 'Listo, ya ',
    mark: 'entraste',
    after: '.',
    body: 'Volvé a QuéJugamos: tus juegos te están esperando. Podés cerrar esta pestaña.',
    dot: '#d4ff3a'
  },
  failed: {
    kicker: 'Steam · sin confirmar',
    before: 'No se pudo ',
    mark: 'entrar',
    after: '.',
    body: 'Steam no confirmó el inicio de sesión. Volvé a la app e intentá de nuevo.',
    dot: '#ff7a6b'
  },
  invalid: {
    kicker: 'Enlace vencido o incompleto',
    before: 'Este enlace ',
    mark: 'no es válido',
    after: '.',
    body: 'Iniciá sesión desde la app de QuéJugamos.',
    dot: '#ffb454'
  }
}

/** Política de la página: solo sus estilos y las tipografías incrustadas. Sin scripts. */
export const CALLBACK_PAGE_CSP = "default-src 'none'; style-src 'unsafe-inline'; font-src data:; img-src data:"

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
  @font-face { font-family: 'Bricolage Grotesque'; font-weight: 200 800; src: url(${bricolage}) format('woff2'); }
  @font-face { font-family: 'Geist'; font-weight: 100 900; src: url(${geist}) format('woff2'); }
  :root { color-scheme: dark; }
  * { box-sizing: border-box; margin: 0; }
  body {
    min-height: 100vh; display: grid; align-items: center; padding: 48px 10vw;
    background: #101114; color: #f4f4f0;
    font-family: 'Geist', system-ui, sans-serif; -webkit-font-smoothing: antialiased;
  }
  main { max-width: 640px; animation: rise .7s cubic-bezier(.22,1,.36,1) both; }
  .mark {
    display: grid; place-items: center; width: 56px; height: 56px; border-radius: 16px; background: #d4ff3a; color: #101114;
    font-family: 'Bricolage Grotesque', system-ui, sans-serif; font-weight: 800; font-size: 27px; letter-spacing: -.04em;
    transform: rotate(-6deg);
  }
  .kicker { display: inline-flex; align-items: center; gap: 8px; margin-top: 48px; font-size: 13px; font-weight: 600; color: #a4a6af; }
  .kicker::before { content: ''; width: 8px; height: 8px; border-radius: 50%; background: ${c.dot}; }
  h1 {
    margin-top: 16px; font-family: 'Bricolage Grotesque', system-ui, sans-serif; font-weight: 800;
    font-size: clamp(44px, 8vw, 72px); line-height: .98; letter-spacing: -.045em;
  }
  h1 em {
    font-style: normal; display: inline-block; padding: 0 .18em; border-radius: .16em; background: #d4ff3a; color: #101114;
    transform: rotate(-1.5deg); animation: tilt .7s .1s cubic-bezier(.3,1.5,.5,1) both;
  }
  p { margin-top: 24px; max-width: 440px; font-size: 16px; line-height: 1.55; color: #a4a6af; }
  @keyframes rise { from { opacity: 0; transform: translateY(14px); } }
  @keyframes tilt { from { transform: rotate(4deg) scale(.9); } }
  @media (prefers-reduced-motion: reduce) { main, h1 em { animation: none; } }
</style>
</head>
<body>
  <main>
    <div class="mark">¿?</div>
    <span class="kicker">${c.kicker}</span>
    <h1>${c.before}<em>${c.mark}</em>${c.after}</h1>
    <p>${c.body}</p>
  </main>
</body>
</html>`
}
