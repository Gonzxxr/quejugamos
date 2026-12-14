type Outcome = 'success' | 'failed' | 'invalid'

const COPY: Record<Outcome, { title: string; body: string; tint: string; glyph: string }> = {
  success: {
    title: 'Listo, ya entraste',
    body: 'Volvé a QuéJugamos. Podés cerrar esta pestaña.',
    tint: '#30D158',
    glyph: '<path d="M7 12.5l3.2 3.2L17 9" />'
  },
  failed: {
    title: 'No se pudo entrar',
    body: 'Steam no confirmó el inicio de sesión. Volvé a la app e intentá de nuevo.',
    tint: '#FF453A',
    glyph: '<path d="M8.5 8.5l7 7M15.5 8.5l-7 7" />'
  },
  invalid: {
    title: 'Este enlace no es válido',
    body: 'Iniciá sesión desde la app de QuéJugamos.',
    tint: '#FF9F0A',
    glyph: '<path d="M12 7.5v5.5M12 16.4v.1" />'
  }
}

/** Página que ve el usuario en el navegador al volver de Steam. Sin scripts ni recursos externos. */
export function callbackPage(outcome: Outcome): string {
  const c = COPY[outcome]
  return `<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>QuéJugamos</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; margin: 0; }
  body {
    min-height: 100vh; display: grid; place-items: center; background: #000;
    font-family: -apple-system, BlinkMacSystemFont, "SF Pro Display", "Inter", "Segoe UI", system-ui, sans-serif;
    -webkit-font-smoothing: antialiased; color: #fff;
    background-image:
      radial-gradient(60% 50% at 30% 20%, rgba(10,132,255,.22), transparent 70%),
      radial-gradient(50% 45% at 75% 80%, rgba(191,90,242,.18), transparent 70%);
  }
  .card {
    width: min(420px, calc(100vw - 48px)); padding: 44px 36px 40px; text-align: center; border-radius: 28px;
    background: rgba(28,28,30,.66); border: 1px solid rgba(255,255,255,.08);
    backdrop-filter: blur(40px) saturate(180%); -webkit-backdrop-filter: blur(40px) saturate(180%);
    box-shadow: 0 30px 80px rgba(0,0,0,.5);
    animation: rise .7s cubic-bezier(.2,.9,.25,1.05) both;
  }
  .icon {
    width: 64px; height: 64px; margin: 0 auto 22px; border-radius: 50%; display: grid; place-items: center;
    background: ${c.tint}22; animation: pop .6s .15s cubic-bezier(.3,1.6,.5,1) both;
  }
  svg { width: 32px; height: 32px; fill: none; stroke: ${c.tint}; stroke-width: 2.2; stroke-linecap: round; stroke-linejoin: round; }
  h1 { font-size: 24px; font-weight: 700; letter-spacing: -.02em; }
  p { margin-top: 10px; font-size: 15px; line-height: 1.45; color: rgba(235,235,245,.6); }
  @keyframes rise { from { opacity: 0; transform: translateY(14px) scale(.98); } }
  @keyframes pop { from { opacity: 0; transform: scale(.6); } }
  @media (prefers-reduced-motion: reduce) { .card, .icon { animation: none; } }
</style>
</head>
<body>
  <main class="card">
    <div class="icon"><svg viewBox="0 0 24 24" aria-hidden="true">${c.glyph}</svg></div>
    <h1>${c.title}</h1>
    <p>${c.body}</p>
  </main>
</body>
</html>`
}
