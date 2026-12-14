package com.gonza.quejugamos.metrics;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Quien es administrador: los Steam IDs de ADMIN_STEAM_IDS (separados por coma). Sin la variable, nadie. */
@Component
public class AdminAccess {

    private final JdbcClient jdbc;
    private final Set<String> steamIds;

    public AdminAccess(JdbcClient jdbc, @Value("${quejugamos.admin.steam-ids:}") String steamIds) {
        this.jdbc = jdbc;
        this.steamIds = Arrays.stream(steamIds.split(",")).map(String::strip).filter(s -> !s.isEmpty()).collect(Collectors.toUnmodifiableSet());
    }

    public boolean isAdmin(long userId) {
        if (steamIds.isEmpty()) {
            return false;
        }
        return jdbc.sql("SELECT external_id FROM linked_account WHERE user_id = :u AND provider = 'STEAM'")
                .param("u", userId).query(String.class).list().stream().anyMatch(steamIds::contains);
    }
}
