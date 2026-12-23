package com.gonza.quejugamos.ingestion.steam;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.library.LibraryFetchResult;
import com.gonza.quejugamos.library.LibrarySource;
import com.gonza.quejugamos.library.OwnedGame;
import com.gonza.quejugamos.observability.ExternalCalls;
import java.time.Instant;
import java.util.List;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Biblioteca de Steam via IPlayerService/GetOwnedGames.
 *
 * <p>Un perfil privado no da error: Steam responde {@code {"response":{}}}, sin {@code game_count}.
 * Una biblioteca publica pero vacia si trae {@code game_count: 0}. Por eso la ausencia de
 * {@code game_count} se interpreta como perfil privado.
 */
@Component
public class SteamLibrarySource implements LibrarySource {

    private final RestClient client;
    private final SteamProperties properties;

    public SteamLibrarySource(SteamProperties properties) {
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
    public LibraryFetchResult fetch(String steamId) {
        return ExternalCalls.timed("steam", "library", () -> fetchLibrary(steamId));
    }

    private LibraryFetchResult fetchLibrary(String steamId) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new ExternalApiException("Falta configurar STEAM_API_KEY", false);
        }
        OwnedGamesEnvelope body;
        try {
            body = client.get()
                    .uri(u -> u.path("/IPlayerService/GetOwnedGames/v1/")
                            .queryParam("key", properties.apiKey())
                            .queryParam("steamid", steamId)
                            .queryParam("include_appinfo", "true")
                            .queryParam("include_played_free_games", "true")
                            .queryParam("format", "json")
                            .build())
                    .retrieve()
                    .body(OwnedGamesEnvelope.class);
        } catch (RestClientResponseException e) {
            // No se incluye el mensaje original: podria traer la URL con la key.
            int status = e.getStatusCode().value();
            boolean retryable = status == 429 || status >= 500;
            throw new ExternalApiException("Steam respondio HTTP " + status, retryable);
        } catch (ResourceAccessException e) {
            throw new ExternalApiException("No se pudo conectar con Steam", true);
        }

        if (body == null || body.response() == null || body.response().gameCount() == null) {
            return LibraryFetchResult.privateProfile();
        }
        List<SteamGame> games = body.response().games() == null ? List.of() : body.response().games();
        return LibraryFetchResult.publicProfile(games.stream().map(SteamLibrarySource::toOwnedGame).toList());
    }

    private static OwnedGame toOwnedGame(SteamGame g) {
        Instant lastPlayed = g.lastPlayedEpoch() != null && g.lastPlayedEpoch() > 0
                ? Instant.ofEpochSecond(g.lastPlayedEpoch())
                : null;
        return new OwnedGame(
                String.valueOf(g.appId()),
                g.name(),
                g.playtimeForever() == null ? 0 : g.playtimeForever(),
                g.playtime2Weeks() == null ? 0 : g.playtime2Weeks(),
                lastPlayed);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OwnedGamesEnvelope(Response response) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(@JsonProperty("game_count") Integer gameCount, List<SteamGame> games) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SteamGame(
            @JsonProperty("appid") long appId,
            String name,
            @JsonProperty("playtime_forever") Integer playtimeForever,
            @JsonProperty("playtime_2weeks") Integer playtime2Weeks,
            @JsonProperty("rtime_last_played") Long lastPlayedEpoch) {
    }
}
