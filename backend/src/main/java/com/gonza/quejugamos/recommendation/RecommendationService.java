package com.gonza.quejugamos.recommendation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gonza.quejugamos.common.NotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Arma una recomendacion para el usuario solo o para un grupo, y la deja registrada. */
@Service
public class RecommendationService {

    static final int COUNT = 3;

    private final RecommendationData data;
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public RecommendationService(RecommendationData data, JdbcClient jdbc, ObjectMapper json) {
        this.data = data;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional
    public RecommendationResult solo(long userId, boolean freeOnly) {
        return recommend(userId, null, List.of(userId), freeOnly);
    }

    /** @param memberIds integrantes de la sala; el que pide tiene que estar entre ellos (lo valida la sala) */
    @Transactional
    public RecommendationResult forRoom(long roomId, long requestedBy, List<Long> memberIds, boolean freeOnly) {
        return recommend(requestedBy, roomId, memberIds, freeOnly);
    }

    private RecommendationResult recommend(long requestedBy, Long roomId, List<Long> memberIds, boolean freeOnly) {
        List<Player> players = data.loadPlayers(memberIds);
        if (players.size() != memberIds.size()) {
            throw new NotFoundException("Usuario", memberIds);
        }
        List<ScoredGame> picks = RecommendationEngine.recommend(players, data.loadCandidates(memberIds, freeOnly), COUNT);
        boolean group = players.size() > 1;
        long id = save(requestedBy, roomId, group, memberIds, picks);

        Map<Long, String> names = players.stream().collect(Collectors.toMap(Player::userId, Player::displayName));
        List<RecommendationResult.Item> items = picks.stream().map(p -> new RecommendationResult.Item(
                p.game().gameId(),
                p.game().name(),
                p.game().coverUrl(),
                p.game().free(),
                p.game().genres().stream().sorted().toList(),
                round(p.score()),
                p.reasons(),
                p.playerScores().entrySet().stream()
                        .map(e -> new RecommendationResult.PlayerScore(e.getKey(), names.get(e.getKey()), round(e.getValue())))
                        .toList()))
                .toList();
        return new RecommendationResult(id, group ? "GROUP" : "SOLO", items, message(group, items.size(), freeOnly));
    }

    private static String message(boolean group, int found, boolean freeOnly) {
        if (found == 0) {
            if (group) {
                return freeOnly
                        ? "No encontramos juegos gratis para jugar todos juntos online."
                        : "No encontramos juegos que tengan todos (o sean gratis) para jugar juntos online.";
            }
            return "Todavía no hay juegos para recomendarte: sincronizá tu biblioteca y esperá a que se carguen las fichas.";
        }
        if (found < COUNT) {
            return group
                    ? "Solo encontramos " + found + " para jugar todos juntos."
                    : "Solo encontramos " + found + " para recomendarte por ahora.";
        }
        return null;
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
