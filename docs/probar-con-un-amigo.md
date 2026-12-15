# Probar QuéJugamos con un amigo

## Antes (Gonza)

1. Pasale a tu amigo el link de la última versión: **https://github.com/Gonzxxr/quejugamos-releases/releases/latest**.
   De ahí en adelante la app se actualiza sola; para publicar una versión nueva: `./scripts/publicar-version.sh X.Y.Z "notas"`.
2. El backend ya está prendido como servicio (D-25): no hay que correr nada. Solo la PC tiene que estar prendida.
   Para ver que todo ande: `./scripts/servidor.sh estado` (las dos "salud" en `UP`).
3. Si subiste cambios del backend: `./scripts/desplegar.sh`. Para cortar el acceso desde afuera: `./scripts/servidor.sh apagar`.

## Lo que tiene que hacer tu amigo

1. **Perfil de Steam con los juegos públicos.** En Steam: tu perfil → *Editar perfil* → *Configuración de
   privacidad* → *Detalles de los juegos*: **Público**. Si no, la app no ve su biblioteca.
2. **Instalar:**
   - **Windows:** abrir `QueJugamos-Setup-<versión>.exe`. Como la app no está firmada, Windows muestra
     *"Windows protegió tu PC"*: tocar **Más información → Ejecutar de todas formas**.
   - **Linux:** `chmod +x QueJugamos-<versión>.AppImage` y abrirlo. Si dice *"AppImages require FUSE to run"*, hay que
     instalar FUSE 2: `sudo apt install libfuse2t64` (Ubuntu 24.04), `sudo apt install libfuse2` (Ubuntu 22.04/Debian),
     `sudo pacman -S fuse2` (Arch/CachyOS) o `sudo dnf install fuse-libs` (Fedora).
3. Abrir la app → **Entrar con Steam** → iniciar sesión en el navegador → volver a la app.
4. Esperar un minuto a que se cargue su biblioteca (se ve en *Biblioteca*).
5. Ir a **Grupo → Unirme con un código** y escribir el código que le pases.

## Qué mirar juntos

- ¿Las recomendaciones de "Para ustedes" tienen sentido para los dos? ¿Y lo de "Para cada uno"?
- ¿Algún motivo raro? (sacar captura)
- Elegir uno con **¡Jugamos este!** y, si lo juegan, mejor: es lo que mide si la app sirve.
