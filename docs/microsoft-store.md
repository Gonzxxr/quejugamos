# QuéJugamos en la Microsoft Store

Por qué: desde la Store, Windows instala la app sin el aviso «Windows protegió tu PC», porque Microsoft firma el
paquete. La cuenta de desarrollador individual es gratis. Las actualizaciones las maneja la Store (la app no usa su
actualizador propio cuando viene de ahí). El `.exe` de la página sigue existiendo, con el aviso.

## 1. Lo que hace Gonza (una sola vez)

1. **Crear la cuenta:** https://storedeveloper.microsoft.com → «Get started» → cuenta **individual** con tu cuenta
   Microsoft. Es gratis; puede pedir verificar identidad.
2. **Reservar el nombre:** Partner Center → Apps y juegos → «Nueva aplicación» → nombre **QuéJugamos** (con tilde,
   igual que en la app). Si está tomado, avisar: el nombre del paquete tiene que coincidir.
3. **Copiar la identidad:** en la app → «Administración del producto» → «Identidad del producto». Son tres valores:
   - `Package/Identity/Name` (algo como `12345Gonzxxr.QueJugamos`)
   - `Package/Identity/Publisher` (algo como `CN=ABCD1234-...`)
   - `Package/Properties/PublisherDisplayName`
4. **Pasárselos al CI** (no son secretos, pero tienen que ser exactos):

   ```
   gh variable set APPX_IDENTITY_NAME -R Gonzxxr/quejugamos -b '<Name>'
   gh variable set APPX_PUBLISHER -R Gonzxxr/quejugamos -b '<Publisher>'
   gh variable set APPX_PUBLISHER_DISPLAY_NAME -R Gonzxxr/quejugamos -b '<PublisherDisplayName>'
   ```

## 2. El paquete

Cada `./scripts/publicar-version.sh` arma también el paquete de la Store, **lo sube solo y lo manda a certificación**
(job `store-publish`, D-34) y deja una copia en `desktop/dist/store/` (no va al release público) por si hay que subirlo a mano. Sin las variables de arriba, el CI arma un paquete de **PRUEBA** que la Store rechazaría.

Las imágenes del paquete están en `desktop/build/appx/` y se regeneran con `desktop/scripts/appx-assets.sh` si cambia
el ícono.

## 3. La presentación (Partner Center → la app → «Iniciar la presentación»)

- **Precios y disponibilidad:** gratis. Mercados: **Argentina** para empezar (los precios se muestran en pesos con los
  impuestos de acá; en otros países confundiría). Se pueden sumar más después.
- **Propiedades:** categoría **Entretenimiento**. Política de privacidad:
  https://gonzxxr.github.io/quejugamos-releases/privacidad.html. Sitio web: https://gonzxxr.github.io/quejugamos-releases/.
  Contacto de soporte: quejugamos.off@gmail.com
- **Clasificación por edad (cuestionario IARC):** no tiene chat ni texto libre entre usuarios; muestra nombres,
  avatares y horas de juego de la gente de la misma sala; no tiene compras, publicidad ni ubicación. Responder eso.
- **Paquetes:** subir el `.appx` de `desktop/dist/store/`.
- **Capacidad restringida `runFullTrust`:** la Store pide justificarla. Texto: «QuéJugamos es una app de escritorio
  Win32 (Electron) empaquetada como MSIX; runFullTrust es necesaria para que se ejecute como aplicación de escritorio
  y para el inicio de sesión con Steam, que vuelve a la app por una dirección local (127.0.0.1).»
- **Ficha de la Store (español, Argentina):** los textos de abajo y las capturas de `docs/store/capturas/`
  (2480×1640, en ese orden).

### Descripción

> ¿Qué jugamos hoy? Armás una sala con tus amigos y QuéJugamos cruza las bibliotecas de Steam de todos: qué juegan,
> cuántas horas, qué corre en cada PC y cuánto sale en pesos. Te devuelve juegos, con el porqué de cada uno.
>
> Cómo funciona:
> 1. Entrás con tu cuenta de Steam (con el inicio de sesión oficial de Steam; tu perfil tiene que ser público).
> 2. Armás una sala e invitás a tus amigos desde la app, o les pasás el link. La sala dura 24 horas y entran hasta 8.
> 3. QuéJugamos les recomienda juegos que encajan con todos, con cuánto le va a gustar a cada uno, si corre en
>    sus PCs y cuánto sale. Eligen uno y se abre en Steam.
>
> También te recomienda a vos solo, según lo que más jugás.
>
> Es gratis, y va a seguir siéndolo. QuéJugamos no está afiliado a Valve ni a Steam.

### Características (una por renglón)

- Recomendaciones para todo el grupo, cruzando las bibliotecas de Steam de cada uno
- «Lo tenemos todos» y «Alguno lo tiene»: jugar lo que el grupo ya compró
- Precio en pesos, con impuestos, y tope de presupuesto
- Avisa qué juegos no corren en tu PC
- Solo gratis, para cuando nadie quiere gastar
- Invitaciones dentro de la app y por link
- El porqué de cada recomendación

### Palabras de búsqueda (hasta 7)

`steam`, `juegos con amigos`, `qué jugar`, `recomendaciones de juegos`, `cooperativo`, `multijugador`, `juegos gratis`

### Copyright

© 2026 QuéJugamos

## 4. Después de la aprobación

La Store revisa en unos días. Cuando aparezca, sumar el botón «Obtener en Microsoft Store» a la página
(`web/index.html`, tarjeta de Windows) como opción principal, y dejar el `.exe` como alternativa.
