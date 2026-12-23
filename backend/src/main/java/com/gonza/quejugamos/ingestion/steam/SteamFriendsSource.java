package com.gonza.quejugamos.ingestion.steam;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.gonza.quejugamos.identity.FriendsSource;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.observability.ExternalCalls;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Amigos de Steam via ISteamUser/GetFriendList. Con la lista de amigos privada, Steam responde 401: eso no es un
 * error, es "no se puede ver".
 */
@Component
public class SteamFriendsSource implements FriendsSource {

    private static final Pattern STEAM_ID = Pattern.compile("[0-9]{17}");

    private final RestClient client;
    private final SteamProperties properties;

    public SteamFriendsSource(SteamProperties properties) {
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
    public Optional<List<String>> fetch(String steamId) {
        return ExternalCalls.timed("steam", "friends", () -> fetchFriends(steamId));
    }

    private Optional<List<String>> fetchFriends(String steamId) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new ExternalApiException("Falta configurar STEAM_API_KEY", false);
        }
        Envelope body;
        try {
            body = client.get()
                    .uri(u -> u.path("/ISteamUser/GetFriendList/v1/")
                            .queryParam("key", properties.apiKey())
                            .queryParam("steamid", steamId)
                            .queryParam("relationship", "friend")
                            .queryParam("format", "json")
                            .build())
                    .retrieve()
                    .body(Envelope.class);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 401 || status == 403) {
                return Optional.empty();
            }
            // No se incluye el mensaje original: podria traer la URL con la key.
            throw new ExternalApiException("Steam respondio HTTP " + status, status == 429 || status >= 500);
        } catch (ResourceAccessException e) {
            throw new ExternalApiException("No se pudo conectar con Steam", true);
        }
        if (body == null || body.friendslist() == null || body.friendslist().friends() == null) {
            // Respuesta sin lista: una cuenta sin amigos.
            return Optional.of(List.of());
        }
        return Optional.of(body.friendslist().friends().stream()
                .map(Friend::steamid)
                .filter(id -> id != null && STEAM_ID.matcher(id).matches())
                .distinct()
                .toList());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Envelope(FriendsList friendslist) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FriendsList(List<Friend> friends) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Friend(String steamid) {
    }
}
