package com.gonza.quejugamos.ingestion.steamspy;

import com.fasterxml.jackson.databind.JsonNode;
import com.gonza.quejugamos.catalog.GameTags;
import com.gonza.quejugamos.catalog.PopularGame;
import com.gonza.quejugamos.catalog.PopularitySource;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.observability.ExternalCalls;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.UnknownContentTypeException;
import org.springframework.web.util.UriBuilder;

/**
 * Popularidad, resenas y tags de la comunidad desde SteamSpy.
 *
 * <p>Formas que hay que tolerar: un juego que no conoce viene con {@code name: null} y {@code tags: []}
 * (lista vacia en vez de objeto); los duenos son un rango de texto ("5,000,000 .. 10,000,000"); y con su
 * base saturada contesta 200 con un texto ("Connection failed: Too many connections") en vez de JSON.
 */
@Component
public class SteamSpySource implements PopularitySource {

    /** Tags que se guardan por juego: los mas votados, los de abajo son ruido. */
    static final int MAX_TAGS = 20;

    /** Lo que se guarda de una respuesta que no es JSON: alcanza para saber que paso. */
    private static final int MAX_ERROR_CHARS = 200;

    private final RestClient client;

    public SteamSpySource(SteamSpyProperties properties) {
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
    public List<PopularGame> topByOwners(int page) {
        return ExternalCalls.timed("steamspy", "popular", () -> fetchTop(page));
    }

    private List<PopularGame> fetchTop(int page) {
        JsonNode body = get(u -> u.path("/api.php").queryParam("request", "all").queryParam("page", page).build());
        if (body == null || !body.isObject()) {
            throw new ExternalApiException("Respuesta inesperada de SteamSpy", true);
        }
        List<PopularGame> games = new ArrayList<>();
        body.fields().forEachRemaining(e -> {
            JsonNode g = e.getValue();
            String name = text(g, "name");
            if (name != null && !name.isBlank()) {
                games.add(new PopularGame(e.getKey(), name, parseOwners(text(g, "owners")),
                        g.path("positive").asInt(0), g.path("negative").asInt(0)));
            }
        });
        return games;
    }

    @Override
    public Optional<GameTags> details(String appId) {
        return ExternalCalls.timed("steamspy", "tags", () -> fetchDetails(appId));
    }

    private Optional<GameTags> fetchDetails(String appId) {
        JsonNode g = get(u -> u.path("/api.php").queryParam("request", "appdetails").queryParam("appid", appId).build());
        if (g == null || !g.isObject()) {
            throw new ExternalApiException("Respuesta inesperada de SteamSpy", true);
        }
        String name = text(g, "name");
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        Map<String, Integer> tags = new LinkedHashMap<>();
        JsonNode tagNode = g.path("tags");
        if (tagNode.isObject()) {
            tagNode.fields().forEachRemaining(t -> {
                if (tags.size() < MAX_TAGS && t.getValue().canConvertToInt() && !t.getKey().isBlank()) {
                    tags.put(t.getKey().strip(), Math.max(0, t.getValue().asInt()));
                }
            });
        }
        return Optional.of(new GameTags(tags, g.path("positive").asInt(0), g.path("negative").asInt(0),
                parseOwners(text(g, "owners"))));
    }

    private JsonNode get(Function<UriBuilder, java.net.URI> uri) {
        try {
            return client.get().uri(uri).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            throw new ExternalApiException("SteamSpy respondio HTTP " + status, status == 429 || status >= 500);
        } catch (ResourceAccessException e) {
            throw new ExternalApiException("No se pudo conectar con SteamSpy", true);
        } catch (UnknownContentTypeException e) {
            throw new ExternalApiException("SteamSpy no respondio JSON: " + shorten(e.getResponseBodyAsString()), true);
        } catch (RestClientException e) {
            throw new ExternalApiException("No se pudo leer la respuesta de SteamSpy", true, e);
        }
    }

    private static String shorten(String body) {
        String text = body.strip();
        return text.length() <= MAX_ERROR_CHARS ? text : text.substring(0, MAX_ERROR_CHARS);
    }

    /** "5,000,000 .. 10,000,000" a 5000000; algo irreconocible, 0. */
    static long parseOwners(String range) {
        if (range == null) {
            return 0;
        }
        String low = range.split("\\.\\.")[0].replace(",", "").strip();
        try {
            return Math.max(0, Long.parseLong(low));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }
}
