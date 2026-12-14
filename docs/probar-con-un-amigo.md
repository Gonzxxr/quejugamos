# Probar QuéJugamos con un amigo

## Antes (Gonza)

1. Bajar los instaladores del último run de **Actions → "Instaladores de escritorio"** (o correrlo con *Run workflow*):
   `gh run download <id> -R Gonzxxr/quejugamos -D desktop/dist/ci`. Pasarle a tu amigo el de su sistema:
   `QueJugamos-Setup-0.1.0.exe` (Windows) o `QueJugamos-0.1.0.AppImage` (Linux).
2. El día de la prueba: `./scripts/probar-con-amigos.sh`. Levanta todo y abre el backend a internet con Tailscale
   Funnel (`https://cachyos-x8664.tail322502.ts.net:10000`). **Ctrl+C lo cierra.** La PC tiene que quedar prendida
   mientras prueban.
3. Si el backend ya estaba corriendo, cortarlo antes: el script usa el puerto 8080 (el mismo que el agente del taller).
4. No hace falta tocar el `.env`: el script pone la URL pública solo mientras corre.

## Lo que tiene que hacer tu amigo

1. **Perfil de Steam con los juegos públicos.** En Steam: tu perfil → *Editar perfil* → *Configuración de
   privacidad* → *Detalles de los juegos*: **Público**. Si no, la app no ve su biblioteca.
2. **Instalar:**
   - **Windows:** abrir `QueJugamos-Setup-0.1.0.exe`. Como la app no está firmada, Windows muestra
     *"Windows protegió tu PC"*: tocar **Más información → Ejecutar de todas formas**.
   - **Linux:** `chmod +x QueJugamos-0.1.0.AppImage` y abrirlo. En algunas distros hace falta `libfuse2`.
3. Abrir la app → **Entrar con Steam** → iniciar sesión en el navegador → volver a la app.
4. Esperar un minuto a que se cargue su biblioteca (se ve en *Biblioteca*).
5. Ir a **Grupo → Unirme con un código** y escribir el código que le pases.

## Qué mirar juntos

- ¿Las recomendaciones de "Para ustedes" tienen sentido para los dos? ¿Y lo de "Para cada uno"?
- ¿Algún motivo raro? (sacar captura)
- Elegir uno con **¡Jugamos este!** y, si lo juegan, mejor: es lo que mide si la app sirve.
