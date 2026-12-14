package com.gonza.quejugamos.identity;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Copia el nombre y el avatar de la plataforma al usuario dueño de la cuenta. */
@Service
public class ProfileUpdater {

    private final JdbcClient jdbc;

    public ProfileUpdater(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void apply(long linkedAccountId, PlayerProfile profile) {
        jdbc.sql("""
                UPDATE app_user u SET display_name = :name, avatar_url = :avatar
                FROM linked_account a
                WHERE a.id = :account AND u.id = a.user_id
                """)
                .param("name", profile.displayName())
                .param("avatar", profile.avatarUrl())
                .param("account", linkedAccountId)
                .update();
    }
}
