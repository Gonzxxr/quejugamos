# Página de QuéJugamos

Estática (HTML, CSS y un poco de JS), sin build. Para verla: `python3 -m http.server -d web 8765` y abrir
http://127.0.0.1:8765.

- **Descarga:** `main.js` pide la última versión a la API de GitHub (`Gonzxxr/quejugamos-releases`) y arma los links
  directos al `.exe` o al AppImage según el sistema. Si falla, los botones llevan a la página de la versión.
- **Clips y capturas (`media/`):** se graban con la app real y datos de demo (`desktop/e2e/capture/`). Juegos,
  portadas y precios son reales del catálogo; los jugadores, inventados. Para regrabar, dentro de una pantalla virtual
  (así Hyprland no acomoda la ventana y no aparece nada en pantalla):

  ```
  WLR_BACKENDS=headless WLR_LIBINPUT_NO_DEVICES=1 sway -c <config con "output HEADLESS-1 resolution 2480x1640 scale 2"> &
  cd desktop && env -u DISPLAY WAYLAND_DISPLAY=<socket de ese sway> ELECTRON_OZONE_PLATFORM_HINT=wayland npm run capture
  ```

  Los videos quedan en `desktop/e2e/capture/out/` (mp4 a 1600 px) y las capturas en PNG; pasarlas a `web/media/`.
- **Diseño:** el mismo de la app (D-24): tokens, Bricolage Grotesque y Geist, lima como único color.
