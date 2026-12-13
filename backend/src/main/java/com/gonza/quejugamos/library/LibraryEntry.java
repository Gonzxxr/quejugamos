package com.gonza.quejugamos.library;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Estado actual de un juego en la biblioteca de un usuario. Solo lectura desde JPA:
 * las escrituras masivas las hace {@link LibrarySyncService} con SQL.
 */
@Entity
@Table(name = "library_entry")
@IdClass(LibraryEntryId.class)
public class LibraryEntry {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "game_id")
    private Long gameId;

    @Column(name = "playtime_minutes", nullable = false)
    private int playtimeMinutes;

    @Column(name = "playtime_2weeks_minutes", nullable = false)
    private int playtime2WeeksMinutes;

    @Column(name = "last_played_at")
    private Instant lastPlayedAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected LibraryEntry() {
    }

    public Long getUserId() {
        return userId;
    }

    public Long getGameId() {
        return gameId;
    }

    public int getPlaytimeMinutes() {
        return playtimeMinutes;
    }

    public int getPlaytime2WeeksMinutes() {
        return playtime2WeeksMinutes;
    }

    public Instant getLastPlayedAt() {
        return lastPlayedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
