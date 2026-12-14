package com.gonza.quejugamos.auth;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Decide a donde se puede devolver al usuario despues de loguearse. Aceptar cualquier URL
 * permitiria robar el codigo de login (open redirect), asi que solo se aceptan:
 * <ul>
 *   <li>las URIs exactas de la lista configurada (el deep link de la app), y</li>
 *   <li>un loopback {@code http://127.0.0.1:<puerto>/callback}, que es lo que usa la app de escritorio.</li>
 * </ul>
 */
@Component
@Profile("web")
public class RedirectUriPolicy {

    private static final Pattern LOOPBACK = Pattern.compile("^http://127\\.0\\.0\\.1:(\\d{1,5})/callback$");
    private static final Pattern STATE = Pattern.compile("^[A-Za-z0-9_-]{16,128}$");

    private final AuthProperties properties;

    public RedirectUriPolicy(AuthProperties properties) {
        this.properties = properties;
    }

    public boolean isAllowed(String uri) {
        if (uri == null || uri.length() > 200) {
            return false;
        }
        if (properties.allowedRedirectUris().contains(uri)) {
            return true;
        }
        Matcher m = LOOPBACK.matcher(uri);
        if (!m.matches()) {
            return false;
        }
        int port = Integer.parseInt(m.group(1));
        return port >= 1 && port <= 65535;
    }

    public static boolean isValidState(String state) {
        return state != null && STATE.matcher(state).matches();
    }
}
