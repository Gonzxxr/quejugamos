package com.gonza.quejugamos.library;

import java.time.Instant;

public record LibraryItem(
        long gameId, String name, String coverUrl, int playtimeMinutes, int playtime2WeeksMinutes, Instant lastPlayedAt) {
}
