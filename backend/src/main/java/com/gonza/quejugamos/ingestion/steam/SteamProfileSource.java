package com.gonza.quejugamos.ingestion.steam;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.gonza.quejugamos.identity.PlayerProfile;
import com.gonza.quejugamos.identity.ProfileSource;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.observability.ExternalCalls;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Nombre y avatar de Steam via ISteamUser/GetPlayerSummaries (publicos aunque el perfil sea privado). */
@Component
public class SteamProfileSource implements ProfileSource {

    static final int MAX_NAME = 100;

    private final RestClient client;
    private final SteamProperties properties;

    public SteamProfileSource(SteamProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) properties.connectTimeout().toMillis());
        factory.setReadTimeout((int) properties.readTimeout().toMillis());
        this.client = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(factory)
                .defaultHeader("User-Agent", "quejugamos/0.1")
                .build();
    }

    @Override
    public Provider provider() {
        return Provider.STEAM;
    }

    @Override
    public Optional<PlayerProfile> fetch(String steamId) {
        return ExternalCalls.timed("steam", "profile", () -> fetchProfile(steamId));
    }

    private Optional<PlayerProfile> fetchProfile(String steamId) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new ExternalApiException("Falta configurar STEAM_API_KEY", false);
        }
        Envelope body;
        try {
            body = client.get()
                    .uri(u -> u.path("/ISteamUser/GetPlayerSummaries/v2/")
                            .queryParam("key", properties.apiKey())
                            .queryParam("steamids", steamId)
                            .queryParam("format", "json")
                            .build())
                    .retrieve()
                    .body(Envelope.class);
        } catch (RestClientResponseException e) {
            // No se incluye el mensaje original: podria traer la URL con la key.
            int status = e.getStatusCode().value();
            throw new ExternalApiException("Steam respondio HTTP " + status, status == 429 || status >= 500);
        } catch (ResourceAccessException e) {
            throw new ExternalApiException("No se pudo conectar con Steam", true);
        }
        if (body == null || body.response() == null || body.response().players() == null) {
            return Optional.empty();
        }
        return body.response().players().stream()
                .filter(p -> steamId.equals(p.steamid()))
                .findFirst()
                .flatMap(SteamProfileSource::toProfile);
    }

    private static Optional<PlayerProfile> toProfile(Player p) {
        String name = p.personaname() == null ? "" : p.personaname().strip();
        if (name.isEmpty()) {
            return Optional.empty();
        }
        if (name.length() > MAX_NAME) {
            name = name.substring(0, MAX_NAME);
        }
        return Optional.of(new PlayerProfile(name, trustedAvatar(p.avatarfull())));
    }

    /** Solo https y de los dominios de Steam: la app solo carga imagenes de ahi (CSP). */
    static String trustedAvatar(String url) {
        if (url == null) {
            return null;
        }
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null
                    && (host.equals("steamstatic.com") || host.endsWith(".steamstatic.com"))
                    ? url : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Envelope(Response response) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(List<Player> players) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Player(String steamid, String personaname, String avatarfull) {
    }
}
