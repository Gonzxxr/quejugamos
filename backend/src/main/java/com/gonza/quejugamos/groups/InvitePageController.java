package com.gonza.quejugamos.groups;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * La pagina publica del link de invitacion: {@code /unirme/ABC234?de=7} (D-27). Es la que se abre al tocar el link en
 * WhatsApp: si la app esta instalada, el boton la abre en la sala; si no, lleva al instalador.
 *
 * No consulta la base ni dice nada de la sala (ni siquiera si existe): con el codigo solo se arma el link a la app, y
 * la sala se valida recien cuando la app intenta entrar. Lo unico que se pone en la pagina es lo que paso un filtro
 * estricto (seis caracteres del alfabeto de los codigos y un numero), asi no hay nada que inyectar.
 */
@RestController
@Profile("web")
public class InvitePageController {

    private static final Pattern CODE = Pattern.compile("[" + RoomService.ALPHABET + "]{" + RoomService.CODE_LENGTH + "}");
    private static final Pattern INVITER = Pattern.compile("[1-9][0-9]{0,11}");

    private final String downloadUrl;

    public InvitePageController(
            @Value("${quejugamos.invites.download-url:https://github.com/Gonzxxr/quejugamos-releases/releases/latest}")
            String downloadUrl) {
        this.downloadUrl = downloadUrl;
    }

    @GetMapping(value = "/unirme/{code}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> page(@PathVariable String code, @RequestParam(name = "de", required = false) String inviter) {
        String normalized = code.strip().toUpperCase(Locale.ROOT);
        boolean valid = CODE.matcher(normalized).matches();
        String appLink = null;
        if (valid) {
            boolean withInviter = inviter != null && INVITER.matcher(inviter).matches();
            appLink = "quejugamos://join/" + normalized + (withInviter ? "?de=" + inviter : "");
        }
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'")
                .header("X-Content-Type-Options", "nosniff")
                .header("Referrer-Policy", "no-referrer")
                .body(render(valid ? normalized : null, appLink).getBytes(StandardCharsets.UTF_8));
    }

    /** code y appLink ya pasaron el filtro (o son null): no llevan nada que haya que escapar. */
    private String render(String code, String appLink) {
        String body = code == null
                ? """
                  <h1>Este link no sirve</h1>
                  <p>Pedile a tu amigo que te lo mande de nuevo desde la sala de QuéJugamos.</p>
                  """
                : """
                  <p class="kicker">Te invitaron a jugar</p>
                  <h1>Entrá a la sala <span class="code">%s</span></h1>
                  <p>QuéJugamos mira las bibliotecas de Steam de todos y les dice a qué jugar juntos.</p>
                  <a class="btn" href="%s">Abrir en QuéJugamos</a>
                  <p class="small">¿Todavía no la tenés? <a href="%s">Descargala acá</a>, iniciá sesión con Steam
                  y volvé a tocar el botón de arriba. Si preferís, abrí la app, elegí «Unirme con un código» y escribí
                  <b>%s</b>.</p>
                  <p class="small">Al entrar, el grupo ve las horas que jugaste a cada juego.</p>
                  """.formatted(code, appLink, downloadUrl, code);
        return """
                <!doctype html>
                <html lang="es">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="robots" content="noindex">
                <title>QuéJugamos · Invitación</title>
                <style>
                  body { margin: 0; min-height: 100vh; display: grid; place-items: center; background: #101114; color: #f3f4f6;
                         font-family: system-ui, sans-serif; }
                  main { max-width: 30rem; padding: 2rem; }
                  h1 { font-size: 2rem; line-height: 1.15; margin: .4rem 0 1rem; }
                  .kicker { color: #d4ff3a; font-weight: 600; letter-spacing: .04em; text-transform: uppercase; font-size: .8rem; margin: 0; }
                  .code { color: #d4ff3a; letter-spacing: .12em; }
                  p { color: #b4b8c2; line-height: 1.5; }
                  .small { font-size: .9rem; }
                  a { color: #d4ff3a; }
                  .btn { display: inline-block; margin: 1rem 0 1.5rem; padding: .85rem 1.4rem; border-radius: 999px;
                         background: #d4ff3a; color: #101114; font-weight: 700; text-decoration: none; }
                </style>
                </head>
                <body><main>%s</main></body>
                </html>
                """.formatted(body);
    }
}
