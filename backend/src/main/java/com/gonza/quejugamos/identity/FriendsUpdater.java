package com.gonza.quejugamos.identity;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reemplaza los amigos guardados de una cuenta. Una lista privada no borra lo que ya habia: igual que con la
 * biblioteca (D-12), que alguien cierre su perfil no deberia hacer desaparecer de golpe a sus amigos.
 */
@Service
public class FriendsUpdater {

    /** Steam permite unos 2000 amigos (mas con niveles altos); mas que esto no tiene sentido guardar. */
    static final int MAX_FRIENDS = 3000;

    private final JdbcClient jdbc;

    public FriendsUpdater(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void apply(long linkedAccountId, Optional<List<String>> friends) {
        jdbc.sql("UPDATE linked_account SET friends_private = :p WHERE id = :a")
                .param("p", friends.isEmpty()).param("a", linkedAccountId).update();
        if (friends.isEmpty()) {
            return;
        }
        jdbc.sql("DELETE FROM account_friend WHERE linked_account_id = :a").param("a", linkedAccountId).update();
        List<String> ids = friends.get().stream().distinct().limit(MAX_FRIENDS).toList();
        if (ids.isEmpty()) {
            return;
        }
        jdbc.sql("""
                INSERT INTO account_friend (linked_account_id, friend_external_id)
                SELECT :a, unnest(:ids::varchar[]) ON CONFLICT DO NOTHING
                """)
                .param("a", linkedAccountId).param("ids", ids.toArray(String[]::new)).update();
    }
}
