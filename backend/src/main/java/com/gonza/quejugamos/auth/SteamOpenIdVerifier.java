package com.gonza.quejugamos.auth;

import com.gonza.quejugamos.common.AuthException;
import com.gonza.quejugamos.observability.ExternalCalls;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * Login con Steam por OpenID 2.0. Steam no entrega el Steam ID por una API: devuelve al usuario
 * a nuestro callback con parametros firmados. Para no confiar en parametros que cualquiera
 * puede escribir en una URL, se le pregunta a Steam directamente si esa respuesta es autentica
 * ({@code check_authentication}); Steam ademas invalida el nonce, lo que impide reusar la misma respuesta.
 */
@Component
@Profile("web")
public class SteamOpenIdVerifier {

    static final String OPENID_NS = "http://specs.openid.net/auth/2.0";
    static final String CALLBACK_PATH = "/api/v1/auth/steam/callback";
    private static final Pattern CLAIMED_ID = Pattern.compile("^https://steamcommunity\\.com/openid/id/(\\d{17})$");

    private final AuthProperties properties;
    private final RestClient client = RestClient.builder()
            .defaultHeader("User-Agent", "quejugamos/0.1")
            .build();

    public SteamOpenIdVerifier(AuthProperties properties) {
        this.properties = properties;
    }

    /** URL de Steam a la que se manda al usuario para que inicie sesion. */
    public URI loginUrl(String state, String redirectUri) {
        return UriComponentsBuilder.fromUriString(properties.steamOpenidUrl())
                .queryParam("openid.ns", OPENID_NS)
                .queryParam("openid.mode", "checkid_setup")
                .queryParam("openid.return_to", returnTo(state, redirectUri))
                .queryParam("openid.realm", properties.publicBaseUrl())
                .queryParam("openid.identity", OPENID_NS + "/identifier_select")
                .queryParam("openid.claimed_id", OPENID_NS + "/identifier_select")
                .build()
                .encode()
                .toUri();
    }

    /**
     * Verifica la respuesta de Steam y devuelve el Steam ID (17 digitos).
     *
     * @param params      todos los parametros que llegaron al callback
     * @param state       el state del pedido de login
     * @param redirectUri el redirect_uri del pedido de login
     * @throws AuthException si algo no coincide o Steam no la reconoce como autentica
     */
    public String verify(Map<String, String> params, String state, String redirectUri) {
        if (!"id_res".equals(params.get("openid.mode"))) {
            throw new AuthException("Respuesta de Steam invalida: modo inesperado");
        }
        if (!properties.steamOpenidUrl().equals(params.get("openid.op_endpoint"))) {
            throw new AuthException("Respuesta de Steam invalida: endpoint inesperado");
        }
        if (!returnToMatches(params.get("openid.return_to"), state, redirectUri)) {
            throw new AuthException("Respuesta de Steam invalida: return_to no coincide");
        }
        String claimedId = params.get("openid.claimed_id");
        Matcher matcher = claimedId == null ? null : CLAIMED_ID.matcher(claimedId);
        if (matcher == null || !matcher.matches()) {
            throw new AuthException("Respuesta de Steam invalida: identidad inesperada");
        }
        if (!claimedId.equals(params.get("openid.identity"))) {
            throw new AuthException("Respuesta de Steam invalida: identidad inconsistente");
        }
        if (!ExternalCalls.timed("steam", "login", () -> isAuthenticByAskingSteam(params))) {
            throw new AuthException("Steam no reconocio la respuesta como autentica");
        }
        return matcher.group(1);
    }

    private boolean isAuthenticByAskingSteam(Map<String, String> params) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach((k, v) -> {
            if (k.startsWith("openid.") && !k.equals("openid.mode")) {
                form.add(k, v);
            }
        });
        form.add("openid.mode", "check_authentication");
        try {
            String body = client.post()
                    .uri(properties.steamOpenidUrl())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            return body != null && body.lines().anyMatch(line -> line.trim().equals("is_valid:true"));
        } catch (RestClientException e) {
            // Si Steam no responde, no se puede confirmar la identidad: se rechaza.
            throw new AuthException("No se pudo verificar la respuesta con Steam");
        }
    }

    private String callbackBase() {
        return properties.publicBaseUrl() + CALLBACK_PATH;
    }

    private String returnTo(String state, String redirectUri) {
        return UriComponentsBuilder.fromUriString(callbackBase())
                .queryParam("state", state)
                .queryParam("redirect_uri", redirectUri)
                .build()
                .encode()
                .toUriString();
    }

    private boolean returnToMatches(String returnTo, String state, String redirectUri) {
        if (returnTo == null) {
            return false;
        }
        try {
            UriComponents parsed = UriComponentsBuilder.fromUriString(returnTo).build();
            String withoutQuery = UriComponentsBuilder.fromUriString(returnTo).replaceQuery(null).build().toUriString();
            return callbackBase().equals(withoutQuery)
                    && state.equals(decode(parsed.getQueryParams().getFirst("state")))
                    && redirectUri.equals(decode(parsed.getQueryParams().getFirst("redirect_uri")));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String decode(String value) {
        return value == null ? null : UriUtils.decode(value, StandardCharsets.UTF_8);
    }
}
