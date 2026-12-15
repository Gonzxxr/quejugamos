package com.gonza.quejugamos.metrics;

import com.gonza.quejugamos.common.BadRequestException;
import com.gonza.quejugamos.common.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Anota que alguien abrio o eligio un juego recomendado (D-19). Es la base de la metrica principal. */
@Service
public class AcceptanceService {

    public enum Kind {
        OPENED, CHOSEN
    }

    private final JdbcClient jdbc;

    public AcceptanceService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * "Ver en Steam": la persona abrio un juego de una recomendacion que le hicieron a ella (sola o en su grupo).
     * Para quien no participo de esa recomendacion, no existe (404).
     */
    @Transactional
    public void opened(long userId, long recommendationId, long gameId) {
        Boolean participant = jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM recommendation r
                               WHERE r.id = :rec AND (r.requested_by = :u
                                  OR EXISTS (SELECT 1 FROM recommendation_member m WHERE m.recommendation_id = r.id AND m.user_id = :u)))
                """)
                .param("rec", recommendationId).param("u", userId).query(Boolean.class).single();
        if (!participant) {
            throw new NotFoundException("Recomendación", recommendationId);
        }
        requireRecommended(recommendationId, gameId);
        record(recommendationId, gameId, userId, Kind.OPENED);
    }

    /** "¡Jugamos este!": cuenta para cada integrante de esa recomendacion. */
    @Transactional
    public void chosenByGroup(long recommendationId, long gameId) {
        requireRecommended(recommendationId, gameId);
        jdbc.sql("SELECT user_id FROM recommendation_member WHERE recommendation_id = :rec")
                .param("rec", recommendationId).query(Long.class).list()
                .forEach(member -> record(recommendationId, gameId, member, Kind.CHOSEN));
    }

    private void requireRecommended(long recommendationId, long gameId) {
        Boolean recommended = jdbc.sql("SELECT EXISTS (SELECT 1 FROM recommendation_item WHERE recommendation_id = :rec AND game_id = :g)")
                .param("rec", recommendationId).param("g", gameId).query(Boolean.class).single();
        if (!recommended) {
            throw new BadRequestException("Ese juego no está en la recomendación");
        }
    }

    /**
     * Si ya estaba, gana "elegido" sobre "abierto" y se conservan la primera fecha y las horas que tenia entonces
     * (la metrica cuenta desde ahi).
     */
    private void record(long recommendationId, long gameId, long userId, Kind kind) {
        jdbc.sql("""
                INSERT INTO game_acceptance (recommendation_id, game_id, user_id, kind, baseline_minutes)
                VALUES (:rec, :g, :u, :kind,
                        COALESCE((SELECT playtime_minutes FROM library_entry WHERE user_id = :u AND game_id = :g), 0))
                ON CONFLICT (recommendation_id, game_id, user_id) DO UPDATE SET
                    kind = CASE WHEN game_acceptance.kind = 'CHOSEN' THEN 'CHOSEN' ELSE EXCLUDED.kind END
                """)
                .param("rec", recommendationId).param("g", gameId).param("u", userId).param("kind", kind.name())
                .update();
    }
}
