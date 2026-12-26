package com.gonza.quejugamos.ingestion.steam;

import com.fasterxml.jackson.databind.JsonNode;
import com.gonza.quejugamos.catalog.ListedGame;
import com.gonza.quejugamos.catalog.TopSellersSource;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.observability.ExternalCalls;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Los mas vendidos de la tienda de Steam, del buscador que usa la propia pagina ({@code /search/results}).
 *
 * <p>No esta documentado: contesta un JSON con las filas en HTML. Si Steam cambia ese HTML no habria ninguna fila
 * reconocible; eso se trata como falla (y termina en un aviso, D-44) y no como una pagina vacia.
 */
@Component
public class SteamTopSellersSource implements TopSellersSource {

    /** Lo maximo que entrega el buscador por pedido. */
    static final int PAGE_SIZE = 100;
    /** Categoria "Juegos" de la tienda: deja afuera DLC, bandas sonoras y programas. */
    private static final String GAMES_CATEGORY = "998";

    private final RestClient client;
    private final SteamStoreProperties properties;

    public SteamTopSellersSource(SteamStoreProperties properties) {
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
    public List<ListedGame> topSellers(int page) {
        return ExternalCalls.timed("steam-store", "top-sellers", () -> fetch(page));
    }

    private List<ListedGame> fetch(int page) {
        int start = page * PAGE_SIZE;
        JsonNode body = get(start);
        if (body == null || body.path("success").asInt() != 1 || !body.path("results_html").isTextual()) {
            throw new ExternalApiException("Respuesta inesperada del listado de Steam", true);
        }
        List<ListedGame> games = new ArrayList<>();
        for (Element row : Jsoup.parseBodyFragment(body.get("results_html").asText()).select("a[data-ds-appid]")) {
            String appId = row.attr("data-ds-appid");
            Element title = row.selectFirst(".title");
            // Un paquete trae varios ids separados por coma: no es un juego.
            if (title != null && !title.text().isBlank() && appId.matches("\\d+")) {
                games.add(new ListedGame(appId, title.text()));
            }
        }
        int total = body.path("total_count").asInt();
        if (games.isEmpty() && (total == 0 || start < total)) {
            throw new ExternalApiException("El listado de Steam vino sin juegos reconocibles", true);
        }
        return games;
    }

    private JsonNode get(int start) {
        try {
            return client.get()
                    .uri(u -> u.path("/search/results/")
                            .queryParam("query", "")
                            .queryParam("start", start)
                            .queryParam("count", PAGE_SIZE)
                            .queryParam("filter", "topsellers")
                            .queryParam("category1", GAMES_CATEGORY)
                            .queryParam("infinite", 1)
                            .queryParam("cc", properties.country())
                            .queryParam("l", properties.language())
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            // Igual que las fichas: Steam limita con 429 y, a veces, 403.
            throw new ExternalApiException("El listado de Steam respondio HTTP " + status,
                    status == 429 || status == 403 || status >= 500);
        } catch (ResourceAccessException e) {
            throw new ExternalApiException("No se pudo conectar con la tienda de Steam", true);
        } catch (RestClientException e) {
            throw new ExternalApiException("No se pudo leer el listado de Steam", true, e);
        }
    }
}
