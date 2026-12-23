package com.gonza.quejugamos.recommendation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gonza.quejugamos.common.BadRequestException;
import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.metrics.AcceptanceService;
import com.gonza.quejugamos.metrics.MetricsService;
import com.gonza.quejugamos.pricing.ArsConverter;
import com.gonza.quejugamos.pricing.ArsPrice;
import com.gonza.quejugamos.pricing.PriceService;
import com.gonza.quejugamos.pricing.PricingProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Arma una recomendacion para el usuario solo o para un grupo, y la deja registrada. */
@Service
public class RecommendationService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(RecommendationService.class);

    /** Los principales: lo que se muestra destacado y lo que se recomienda en una sala. */
    public static final int COUNT = 3;
    /** Tope de la lista larga del modo solo. */
    public static final int MAX_COUNT = 48;

    private final RecommendationData data;
    private final PriceService prices;
    private final PricingProperties pricing;
    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final AcceptanceService acceptances;
    private final MetricsService metrics;
    private final SocialProofProperties socialProof;
    private final TasteCache tastes;
    private final MeterRegistry meters;

    public RecommendationService(RecommendationData data, PriceService prices, PricingProperties pricing,
            JdbcClient jdbc, ObjectMapper json, AcceptanceService acceptances, MetricsService metrics,
            SocialProofProperties socialProof, TasteCache tastes, MeterRegistry meters) {
        this.data = data;
        this.prices = prices;
        this.pricing = pricing;
        this.jdbc = jdbc;
        this.json = json;
        this.acceptances = acceptances;
        this.metrics = metrics;
        this.socialProof = socialProof;
        this.tastes = tastes;
        this.meters = meters;
    }

    @Transactional
    public RecommendationResult solo(long userId, RecommendationFilters filters) {
        return solo(userId, filters, COUNT);
    }

    /** @param count cuantos juegos, de {@value #COUNT} a {@value #MAX_COUNT}: los principales y despues la lista larga */
    @Transactional
    public RecommendationResult solo(long userId, RecommendationFilters filters, int count) {
        checkCount(count);
        return recommend(userId, null, List.of(userId), filters, count);
    }

    /** @param memberIds integrantes de la sala; que el que pide sea integrante lo valida la sala */
    @Transactional
    public RecommendationResult forRoom(long roomId, long requestedBy, List<Long> memberIds, RecommendationFilters filters) {
        return forRoom(roomId, requestedBy, memberIds, filters, COUNT);
    }

    /** @param count como en el modo solo: los {@value #COUNT} principales y, si se piden mas, la lista larga */
    @Transactional
    public RecommendationResult forRoom(
            long roomId, long requestedBy, List<Long> memberIds, RecommendationFilters filters, int count) {
        checkCount(count);
        return recommend(requestedBy, roomId, memberIds, filters, count);
    }

    private static void checkCount(int count) {
        if (count < COUNT || count > MAX_COUNT) {
            throw new IllegalArgumentException("count fuera de rango: " + count);
        }
    }

    private RecommendationResult recommend(
            long requestedBy, Long roomId, List<Long> memberIds, RecommendationFilters filters, int count) {
        StageTimer timer = new StageTimer();
        List<Player> players = data.loadPlayers(memberIds);
        if (players.size() != memberIds.size()) {
            throw new NotFoundException("Usuario", memberIds);
        }
        timer.lap("jugadores");
        ArsConverter converter = prices.converter();
        boolean fromLibraries = filters.ownership() != RecommendationFilters.Ownership.NEW;
        List<Candidate> candidates = data.loadCandidates(memberIds, pricing.region(), fromLibraries).stream()
                .map(c -> c.priceUsdCents() == null ? c
                        : c.withPriceArs(converter.toArs(c.priceUsdCents()).map(ArsPrice::pesos).orElse(null)))
                .toList();
        timer.lap("candidatos");
        SocialProof proof = socialProof();
        timer.lap("empuje");
        GameEmbeddings embeddings = data.loadEmbeddings();
        timer.lap("vectores");
        List<ScoredGame> picks = RecommendationEngine.recommend(players, candidates, filters, count, proof, embeddings,
                tastes::get, data.rarity());
        timer.lap("motor");
        boolean group = players.size() > 1;
        long id = save(requestedBy, roomId, group, memberIds, picks);
        timer.lap("guardar");

        Map<Long, String> names = players.stream().collect(Collectors.toMap(Player::userId, Player::displayName));
        Map<Long, String> steamIds = steamAppIds(picks.stream().map(p -> p.game().gameId()).toList());
        List<RecommendationResult.Item> items = picks.stream().map(p -> {
            Candidate c = p.game();
            return new RecommendationResult.Item(
                    c.gameId(),
                    steamIds.get(c.gameId()),
                    c.name(),
                    c.coverUrl(),
                    c.genres().stream().sorted().toList(),
                    c.tags().weights().keySet().stream().limit(5).toList(),
                    new RecommendationResult.Price(c.free(), c.free() ? null : c.priceUsdCents(),
                            c.free() ? null : c.discountPercent(), c.free() ? null : c.priceArs()),
                    players.stream().filter(pl -> pl.owns(c.gameId())).map(Player::displayName).toList(),
                    round(p.score()),
                    p.reasons(),
                    p.playerScores().entrySet().stream()
                            .map(e -> new RecommendationResult.PlayerScore(e.getKey(), names.get(e.getKey()), round(e.getValue())))
                            .toList(),
                    p.fits().entrySet().stream()
                            .filter(e -> e.getValue().fit() != HardwareFit.Fit.UNKNOWN)
                            .map(e -> new RecommendationResult.PlayerFit(e.getKey(), e.getValue().fit().name()))
                            .toList());
        }).toList();
        RecommendationResult result = new RecommendationResult(id, group ? "GROUP" : "SOLO", items,
                message(group, items.size(), filters, converter.available()));
        if (roomId != null) {
            // Se guarda completo para que el resto de la sala vea exactamente lo mismo (D-15).
            jdbc.sql("UPDATE recommendation SET result = CAST(:result AS jsonb) WHERE id = :id")
                    .param("result", writeJson(result)).param("id", id).update();
        }
        timer.lap("respuesta");
        log.info("Recomendacion {} ({} integrantes, {} candidatos): {}", id, memberIds.size(), candidates.size(), timer);
        recordStages(timer, group);
        return result;
    }

    /** Las mismas etapas del log, para verlas en el tiempo (D-45). */
    private void recordStages(StageTimer timer, boolean group) {
        timer.nanos().forEach((stage, nanos) -> meters
                .timer("quejugamos.recommendation.stage", "stage", stage, "mode", group ? "group" : "solo")
                .record(nanos, TimeUnit.NANOSECONDS));
    }

    /** La ultima recomendacion de la sala, tal como la vio quien la pidio. Que el usuario sea integrante lo valida la sala. */
    @Transactional(readOnly = true)
    public Optional<RecommendationResult> latestForRoom(long roomId) {
        return jdbc.sql("SELECT result::text FROM recommendation WHERE room_id = :r AND result IS NOT NULL ORDER BY id DESC LIMIT 1")
                .param("r", roomId)
                .query(String.class).optional()
                .map(text -> {
                    try {
                        return json.readValue(text, RecommendationResult.class);
                    } catch (JsonProcessingException e) {
                        throw new IllegalStateException(e);
                    }
                });
    }

    /**
     * "¡Jugamos este!": marca el juego elegido de una recomendacion de la sala. Si eligen otro, la sala muestra el
     * ultimo y para la metrica cuentan todos (D-19).
     */
    @Transactional
    public void accept(long roomId, long recommendationId, long gameId, long userId) {
        Boolean ofRoom = jdbc.sql("SELECT EXISTS (SELECT 1 FROM recommendation WHERE id = :id AND room_id = :r)")
                .param("id", recommendationId).param("r", roomId).query(Boolean.class).single();
        if (!ofRoom) {
            throw new NotFoundException("Recomendación", recommendationId);
        }
        Boolean recommended = jdbc.sql("SELECT EXISTS (SELECT 1 FROM recommendation_item WHERE recommendation_id = :id AND game_id = :g)")
                .param("id", recommendationId).param("g", gameId).query(Boolean.class).single();
        if (!recommended) {
            throw new BadRequestException("Ese juego no está en la recomendación");
        }
        // Varias elecciones se miden todas (D-19); la sala muestra la ultima.
        jdbc.sql("""
                UPDATE recommendation_item SET accepted_at = now(), accepted_by = :u
                WHERE recommendation_id = :id AND game_id = :g
                """)
                .param("u", userId).param("id", recommendationId).param("g", gameId).update();
        acceptances.chosenByGroup(recommendationId, gameId);
    }

    /**
     * Evidencia para el empuje colaborativo (D-20): los exitos recientes con el perfil de gustos de cada persona.
     * Sin exitos (al principio) no carga nada.
     */
    private SocialProof socialProof() {
        List<MetricsService.Success> successes = metrics.recentSuccesses(socialProof.successesLimit());
        if (successes.isEmpty()) {
            return SocialProof.NONE;
        }
        Map<Long, TasteProfile> tastes = data.loadPlayers(successes.stream().map(MetricsService.Success::userId).distinct().toList())
                .stream().collect(Collectors.toMap(Player::userId, Player::taste));
        Map<Long, List<SocialProof.Success>> byGame = new java.util.HashMap<>();
        for (MetricsService.Success s : successes) {
            TasteProfile taste = tastes.get(s.userId());
            if (taste != null) {
                byGame.computeIfAbsent(s.gameId(), k -> new java.util.ArrayList<>()).add(new SocialProof.Success(s.userId(), taste));
            }
        }
        return new SocialProof(byGame, socialProof.settings());
    }

    /** El numero de cada juego en Steam, para el boton "Ver en Steam". */
    private Map<Long, String> steamAppIds(List<Long> gameIds) {
        if (gameIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> out = new java.util.HashMap<>();
        jdbc.sql("SELECT game_id, external_id FROM game_external_id WHERE provider = 'STEAM' AND game_id IN (:ids)")
                .param("ids", gameIds)
                .query(rs -> {
                    out.put(rs.getLong("game_id"), rs.getString("external_id"));
                });
        return out;
    }

    private static String message(boolean group, int found, RecommendationFilters f, boolean haveRate) {
        String missingRate = f.maxPriceArs() != null && !haveRate
                ? " Todavía no tenemos la cotización del dólar, así que no podemos filtrar por presupuesto en pesos."
                : "";
        if (found == 0) {
            return switch (f.ownership()) {
                case ALL_OWN -> group
                        ? "No hay juegos que tengan todos y sirvan con esos filtros. Probá con \"Alguno lo tiene\" o cambiá el modo."
                        : "No hay juegos en tu biblioteca que sirvan con esos filtros. Probá cambiar el modo o los estilos.";
                case SOME_OWN -> (group
                        ? "No hay juegos de sus bibliotecas que sirvan con esos filtros."
                        : "No hay juegos en tu biblioteca que sirvan con esos filtros.")
                        + " Probá subir el presupuesto o cambiar el modo." + missingRate;
                case NEW -> (group
                        ? "No encontramos juegos nuevos que puedan jugar todos juntos con esos filtros."
                        : "No encontramos juegos nuevos para vos con esos filtros.")
                        + " Probá subir el presupuesto o cambiar el modo." + missingRate;
            };
        }
        if (found < COUNT) {
            return (group ? "Solo encontramos " + found + " para jugar todos juntos." : "Solo encontramos " + found + " con esos filtros.")
                    + missingRate;
        }
        return missingRate.isEmpty() ? null : missingRate.strip();
    }

    private long save(long requestedBy, Long roomId, boolean group, List<Long> memberIds, List<ScoredGame> picks) {
        long id = jdbc.sql("INSERT INTO recommendation (requested_by, room_id, mode) VALUES (:u, :r, :m) RETURNING id")
                .param("u", requestedBy).param("r", roomId).param("m", group ? "GROUP" : "SOLO")
                .query(Long.class).single();
        for (Long member : memberIds) {
            jdbc.sql("INSERT INTO recommendation_member (recommendation_id, user_id) VALUES (:id, :u)")
                    .param("id", id).param("u", member).update();
        }
        for (int rank = 0; rank < picks.size(); rank++) {
            ScoredGame p = picks.get(rank);
            jdbc.sql("""
                    INSERT INTO recommendation_item (recommendation_id, rank, game_id, score, reasons)
                    VALUES (:id, :rank, :game, :score, CAST(:reasons AS jsonb))
                    """)
                    .param("id", id).param("rank", rank + 1).param("game", p.game().gameId())
                    .param("score", BigDecimal.valueOf(p.score()).setScale(4, RoundingMode.HALF_UP))
                    .param("reasons", toJson(p.reasons()))
                    .update();
        }
        return id;
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private String toJson(List<String> reasons) {
        try {
            return json.writeValueAsString(reasons);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
