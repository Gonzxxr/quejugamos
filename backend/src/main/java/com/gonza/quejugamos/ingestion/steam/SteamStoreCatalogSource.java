package com.gonza.quejugamos.ingestion.steam;

import com.fasterxml.jackson.databind.JsonNode;
import com.gonza.quejugamos.catalog.CatalogEntry;
import com.gonza.quejugamos.catalog.CatalogSource;
import com.gonza.quejugamos.catalog.GameModes;
import com.gonza.quejugamos.catalog.Requirements;
import com.gonza.quejugamos.catalog.RequirementsParser;
import com.gonza.quejugamos.common.HtmlText;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.observability.ExternalCalls;
import com.gonza.quejugamos.pricing.PriceInfo;
import com.gonza.quejugamos.pricing.PriceLookup;
import com.gonza.quejugamos.pricing.PriceSource;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Fichas de juegos desde la API de la tienda de Steam ({@code /api/appdetails}).
 *
 * <p>Cosas que la API hace y hay que tolerar: devuelve {@code success:false} para juegos retirados o
 * bloqueados por region, {@code pc_requirements} llega como {@code []} cuando no hay requisitos, la fecha de
 * lanzamiento viene en formatos distintos y los generos incluyen etiquetas que no son generos
 * ("Free To Play", "Early Access").
 */
@Component
public class SteamStoreCatalogSource implements CatalogSource, PriceSource {

    /** La tienda acepta varios juegos por pedido solo con {@code filters=price_overview}. */
    static final int PRICE_BATCH = 100;

    private static final int SHORT_MAX = 1000;
    private static final int DESCRIPTION_MAX = 10_000;
    /** Etiquetas que Steam mezcla con los generos pero que son otra cosa: se guardan en su propia columna. */
    private static final Set<String> NOT_REAL_GENRES = Set.of("free to play", "early access");
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("d MMM, yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d MMMM, yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH));

    private final RestClient client;
    private final SteamStoreProperties properties;

    public SteamStoreCatalogSource(SteamStoreProperties properties) {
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
    public Optional<CatalogEntry> fetch(String appId) {
        return ExternalCalls.timed("steam-store", "details", () -> fetchEntry(appId));
    }

    private Optional<CatalogEntry> fetchEntry(String appId) {
        JsonNode body;
        try {
            body = client.get()
                    .uri(u -> u.path("/api/appdetails")
                            .queryParam("appids", appId)
                            .queryParam("l", properties.language())
                            .queryParam("cc", properties.country())
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            // Steam limita esta API devolviendo 429 y, a veces, 403: ambos se reintentan mas tarde.
            boolean retryable = status == 429 || status == 403 || status >= 500;
            throw new ExternalApiException("La tienda de Steam respondio HTTP " + status, retryable);
        } catch (ResourceAccessException e) {
            throw new ExternalApiException("No se pudo conectar con la tienda de Steam", true);
        }

        JsonNode node = body == null ? null : body.get(appId);
        if (node == null || !node.isObject()) {
            // Ni siquiera dice si el juego existe: no se puede distinguir de un limite de uso, se reintenta.
            throw new ExternalApiException("Respuesta inesperada de la tienda de Steam", true);
        }
        if (!node.path("success").asBoolean(false) || !node.path("data").isObject()) {
            return Optional.empty();
        }
        return Optional.of(toEntry(appId, node.get("data")));
    }

    private static CatalogEntry toEntry(String appId, JsonNode d) {
        List<String> categories = descriptions(d.path("categories"));
        List<String> genres = descriptions(d.path("genres")).stream()
                .filter(g -> !NOT_REAL_GENRES.contains(g.toLowerCase()))
                .distinct()
                .toList();
        boolean earlyAccess = descriptions(d.path("genres")).stream().anyMatch(g -> g.equalsIgnoreCase("Early Access"));
        JsonNode pc = d.path("pc_requirements");
        Requirements requirements = pc.isObject()
                ? RequirementsParser.parse(text(pc, "minimum"), text(pc, "recommended"))
                : null;
        JsonNode metacritic = d.path("metacritic").path("score");

        return new CatalogEntry(
                appId,
                text(d, "name"),
                kindOf(text(d, "type")),
                d.path("is_free").asBoolean(false),
                earlyAccess,
                releaseDate(d.path("release_date")),
                HtmlText.toPlainText(text(d, "short_description"), SHORT_MAX),
                HtmlText.toPlainText(firstNonBlank(text(d, "about_the_game"), text(d, "detailed_description")), DESCRIPTION_MAX),
                text(d, "header_image"),
                metacritic.isInt() ? metacritic.asInt() : null,
                genres,
                GameModes.fromCategories(categories),
                requirements,
                d.path("is_free").asBoolean(false) ? null : price(d.path("price_overview")));
    }

    @Override
    public int maxBatch() {
        return PRICE_BATCH;
    }

    @Override
    public Map<String, PriceLookup> prices(List<String> appIds) {
        return ExternalCalls.timed("steam-store", "prices", () -> fetchPrices(appIds));
    }

    private Map<String, PriceLookup> fetchPrices(List<String> appIds) {
        if (appIds.isEmpty()) {
            return Map.of();
        }
        if (appIds.size() > PRICE_BATCH) {
            throw new IllegalArgumentException("Como maximo " + PRICE_BATCH + " juegos por pedido");
        }
        JsonNode body;
        try {
            body = client.get()
                    .uri(u -> u.path("/api/appdetails")
                            .queryParam("appids", String.join(",", appIds))
                            .queryParam("filters", "price_overview")
                            .queryParam("cc", properties.country())
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            throw new ExternalApiException("La tienda de Steam respondio HTTP " + status, status == 429 || status == 403 || status >= 500);
        } catch (ResourceAccessException e) {
            throw new ExternalApiException("No se pudo conectar con la tienda de Steam", true);
        }
        if (body == null || !body.isObject()) {
            throw new ExternalApiException("Respuesta inesperada de la tienda de Steam", true);
        }
        Map<String, PriceLookup> out = new HashMap<>();
        for (String id : appIds) {
            JsonNode node = body.get(id);
            if (node == null || !node.isObject()) {
                continue;
            }
            if (!node.path("success").asBoolean(false)) {
                out.put(id, PriceLookup.unavailable());
                continue;
            }
            // Un juego gratis (o que no se vende) viene con "data": [] en vez de un objeto.
            PriceInfo info = price(node.path("data").path("price_overview"));
            out.put(id, info == null ? PriceLookup.noPrice() : PriceLookup.priced(info));
        }
        return out;
    }

    /** null si no hay precio o viene en otra moneda (no deberia pasar en Argentina: Steam cobra en USD). */
    private static PriceInfo price(JsonNode overview) {
        if (!overview.isObject() || !"USD".equals(overview.path("currency").asText())) {
            return null;
        }
        int finalCents = overview.path("final").asInt(-1);
        int initialCents = overview.path("initial").asInt(finalCents);
        int discount = overview.path("discount_percent").asInt(0);
        if (finalCents < 0 || initialCents < 0 || discount < 0 || discount > 100) {
            return null;
        }
        return new PriceInfo(finalCents, initialCents, discount);
    }

    private static List<String> descriptions(JsonNode array) {
        List<String> out = new ArrayList<>();
        if (array.isArray()) {
            array.forEach(n -> {
                String description = text(n, "description");
                if (description != null && !description.isBlank()) {
                    out.add(description.strip());
                }
            });
        }
        return out;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String firstNonBlank(String a, String b) {
        return a != null && !a.isBlank() ? a : b;
    }

    private static String kindOf(String type) {
        if (type == null) {
            return "OTHER";
        }
        return switch (type.toLowerCase()) {
            case "game" -> "GAME";
            case "dlc" -> "DLC";
            case "demo" -> "DEMO";
            case "software" -> "SOFTWARE";
            case "music" -> "MUSIC";
            case "video" -> "VIDEO";
            case "advertising" -> "ADVERTISING";
            case "mod" -> "MOD";
            default -> "OTHER";
        };
    }

    /** Solo fechas completas; "Coming soon", "2026" o "Sep 2026" devuelven null en vez de inventar un dia. */
    private static LocalDate releaseDate(JsonNode releaseDate) {
        if (releaseDate.path("coming_soon").asBoolean(false)) {
            return null;
        }
        String raw = text(releaseDate, "date");
        if (raw == null) {
            return null;
        }
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                return LocalDate.parse(raw.strip(), format);
            } catch (DateTimeParseException ignored) {
                // se prueba el siguiente formato
            }
        }
        return null;
    }
}
