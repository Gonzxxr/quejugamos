package com.gonza.quejugamos.library;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class LibraryQueryService {

    private final JdbcClient jdbc;

    public LibraryQueryService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** La biblioteca de un usuario, de mas a menos jugada. */
    public List<LibraryItem> forUser(long userId) {
        return jdbc.sql("""
                SELECT g.id, g.name, g.cover_url, e.playtime_minutes, e.playtime_2weeks_minutes, e.last_played_at
                FROM library_entry e JOIN game g ON g.id = e.game_id
                WHERE e.user_id = :u
                ORDER BY e.playtime_minutes DESC, g.name
                """)
                .param("u", userId)
                .query((rs, i) -> {
                    OffsetDateTime lastPlayed = rs.getObject("last_played_at", OffsetDateTime.class);
                    return new LibraryItem(
                            rs.getLong("id"),
                            rs.getString("name"),
                            rs.getString("cover_url"),
                            rs.getInt("playtime_minutes"),
                            rs.getInt("playtime_2weeks_minutes"),
                            lastPlayed == null ? null : lastPlayed.toInstant());
                })
                .list();
    }
}
