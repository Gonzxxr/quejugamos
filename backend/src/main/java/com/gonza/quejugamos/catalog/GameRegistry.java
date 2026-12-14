package com.gonza.quejugamos.catalog;

import com.gonza.quejugamos.identity.Provider;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Busca o crea un juego por su id en una plataforma. Lo usan el sync de bibliotecas y la carga del catalogo,
 * que pueden crear el mismo juego a la vez: si otro lo creo primero, se descarta la fila propia y se usa la suya.
 */
@Component
public class GameRegistry {

    private final JdbcClient jdbc;

    public GameRegistry(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return el id del juego y si lo creo esta llamada */
    public Resolved findOrCreate(Provider provider, String externalId, String name) {
        Optional<Long> existing = find(provider, externalId);
        if (existing.isPresent()) {
            return new Resolved(existing.get(), false);
        }
        long gameId = jdbc.sql("INSERT INTO game (name) VALUES (:name) RETURNING id")
                .param("name", cleanName(name)).query(Long.class).single();
        Optional<Long> inserted = jdbc.sql("""
                INSERT INTO game_external_id (game_id, provider, external_id) VALUES (:g, :p, :e)
                ON CONFLICT (provider, external_id) DO NOTHING
                RETURNING game_id
                """)
                .param("g", gameId).param("p", provider.name()).param("e", externalId)
                .query(Long.class).optional();
        if (inserted.isPresent()) {
            return new Resolved(gameId, true);
        }
        jdbc.sql("DELETE FROM game WHERE id = :id").param("id", gameId).update();
        return new Resolved(find(provider, externalId).orElseThrow(), false);
    }

    public Optional<Long> find(Provider provider, String externalId) {
        return jdbc.sql("SELECT game_id FROM game_external_id WHERE provider = :p AND external_id = :e")
                .param("p", provider.name()).param("e", externalId).query(Long.class).optional();
    }

    public record Resolved(long gameId, boolean created) {
    }

    static String cleanName(String name) {
        if (name == null || name.isBlank()) {
            return "(sin nombre)";
        }
        return name.length() <= 300 ? name : name.substring(0, 300);
    }
}
