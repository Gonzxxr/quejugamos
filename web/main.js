// Descarga: busca la última versión publicada y arma los links directos al instalador del sistema de quien entra.
// Si la consulta falla (sin red, límite de GitHub), los botones siguen llevando a la página de la versión.
;(() => {
  const RELEASES = 'https://api.github.com/repos/Gonzxxr/quejugamos-releases/releases/latest'

  function detectOs() {
    const platform = (navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || ''
    const ua = navigator.userAgent || ''
    if (/android|iphone|ipad|ipod/i.test(ua)) return 'mobile'
    if (/win/i.test(platform) || /windows/i.test(ua)) return 'windows'
    if (/mac/i.test(platform) || /mac os/i.test(ua)) return 'mac'
    if (/linux|x11/i.test(platform) || /linux/i.test(ua)) return 'linux'
    return 'other'
  }

  const os = detectOs()
  const primary = document.querySelector('[data-download="primary"]')
  const label = document.querySelector('[data-download-label]')
  const meta = document.querySelector('[data-download-meta]')
  const assetLinks = {
    windows: document.querySelector('[data-asset="windows"]'),
    linux: document.querySelector('[data-asset="linux"]')
  }

  // El botón principal: el instalador de este sistema; en otros (Mac, celular), a la sección de descargas.
  // En Windows, la Microsoft Store: sin el aviso de SmartScreen y con actualizaciones de la Store.
  const store = document.querySelector('[data-store="windows"]')
  if (os === 'windows') {
    label.textContent = 'Obtener en Microsoft Store'
    meta.textContent = 'Gratis · Windows 10 y 11'
    primary.href = store.href
    primary.target = '_blank'
    primary.rel = 'noopener'
    document.getElementById(os)?.classList.add('recommended')
  } else if (os === 'linux') {
    label.textContent = 'Descargar para Linux'
    meta.textContent = 'Gratis · AppImage'
    document.getElementById(os)?.classList.add('recommended')
  } else {
    label.textContent = 'Descargar para PC'
    primary.setAttribute('href', '#descargar')
    meta.textContent = os === 'mobile' ? 'Es para PC: Windows o Linux' : 'Gratis · Windows y Linux'
  }

  const mb = (bytes) => `${Math.round(bytes / 1048576)} MB`

  fetch(RELEASES, { headers: { Accept: 'application/vnd.github+json' } })
    .then((r) => (r.ok ? r.json() : Promise.reject(new Error(String(r.status)))))
    .then((release) => {
      const version = String(release.tag_name || '').replace(/^v/, '')
      const find = (re) => (release.assets || []).find((a) => re.test(a.name))
      const exe = find(/\.exe$/i)
      const appImage = find(/\.AppImage$/i)
      if (exe) {
        assetLinks.windows.href = exe.browser_download_url
        document.querySelector('[data-meta="windows"]').textContent = `Windows 10 y 11 · ${mb(exe.size)}`
      }
      if (appImage) {
        assetLinks.linux.href = appImage.browser_download_url
        document.querySelector('[data-meta="linux"]').textContent = `AppImage · ${mb(appImage.size)}`
      }
      const mine = os === 'linux' ? appImage : null
      if (mine) primary.href = mine.browser_download_url
      if (version) {
        document.querySelector('[data-version-line]').textContent = `Versión ${version} · se actualiza sola`
        if (mine || os === 'windows') meta.textContent += ` · v${version}`
      }
    })
    .catch(() => {
      // Sin datos: quedan los links a la página de la última versión.
    })

  // Borde de la barra de arriba recién al bajar.
  const nav = document.querySelector('.nav')
  const onScroll = () => nav.classList.toggle('scrolled', window.scrollY > 8)
  window.addEventListener('scroll', onScroll, { passive: true })
  onScroll()

  // Los videos se reproducen solo a la vista (ahorran datos y batería) y nunca si se pidió menos movimiento.
  const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  const videos = document.querySelectorAll('video')
  if (reduce) {
    videos.forEach((v) => {
      v.removeAttribute('autoplay')
      v.pause()
      v.setAttribute('controls', '')
    })
  } else if ('IntersectionObserver' in window) {
    const io = new IntersectionObserver(
      (entries) => {
        entries.forEach((e) => {
          const v = e.target
          if (e.isIntersecting) {
            if (v.preload === 'none') v.preload = 'auto'
            v.play().catch(() => {})
          } else {
            v.pause()
          }
        })
      },
      { threshold: 0.25 }
    )
    videos.forEach((v) => io.observe(v))
  }
})()
