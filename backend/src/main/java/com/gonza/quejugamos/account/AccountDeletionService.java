package com.gonza.quejugamos.account;

import com.gonza.quejugamos.recommendation.SharedResults;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Borra una cuenta y todo lo suyo, o nada (D-46). Casi todo cae solo por las claves foraneas al borrar
 * {@code app_user}; aca va lo que las claves no resuelven: las salas donde quedan amigos, los datos de la persona
 * copiados en recomendaciones de otros y los trabajos de la cola, que apuntan a la cuenta sin clave foranea.
 */
@Service
public class AccountDeletionService {

    private static final Logger log = LoggerFactory.getLogger(AccountDeletionService.class);

    private final JdbcClient jdbc;
    private final SharedResults sharedResults;

    public AccountDeletionService(JdbcClient jdbc, SharedResults sharedResults) {
        this.jdbc = jdbc;
        this.sharedResults = sharedResults;
    }

    /** Si la cuenta ya no existe no hace nada: dos clics seguidos no son un error. */
    @Transactional
    public void delete(long userId) {
        // Primero la persona, como hace la sincronizacion: con el mismo orden no se traban entre si.
        boolean exists = jdbc.sql("SELECT id FROM app_user WHERE id = :u FOR UPDATE").param("u", userId)
                .query(Long.class).optional().isPresent();
        if (!exists) {
            return;
        }
        // Un trabajo que quede en la cola fallaria por no encontrar la cuenta y mandaria un aviso falso (D-44).
        jdbc.sql("""
                DELETE FROM sync_job WHERE type IN ('LIBRARY_SYNC', 'PROFILE_SYNC', 'FRIENDS_SYNC')
                  AND subject_id IN (SELECT id FROM linked_account WHERE user_id = :u)
                """).param("u", userId).update();
        jdbc.sql("""
                DELETE FROM account_friend WHERE friend_external_id IN
                    (SELECT external_id FROM linked_account WHERE user_id = :u)
                """).param("u", userId).update();
        sharedResults.forgetPlayer(userId);

        List<Long> rooms = jdbc.sql("SELECT room_id FROM room_member WHERE user_id = :u").param("u", userId)
                .query(Long.class).list();
        // Sin otro integrante no cambia, y la sala se borra con la cuenta.
        jdbc.sql("""
                UPDATE room r SET owner_id = heir.user_id
                FROM (SELECT DISTINCT ON (room_id) room_id, user_id FROM room_member
                      WHERE user_id <> :u ORDER BY room_id, joined_at, user_id) heir
                WHERE r.owner_id = :u AND heir.room_id = r.id
                """).param("u", userId).update();

        jdbc.sql("DELETE FROM app_user WHERE id = :u").param("u", userId).update();

        if (!rooms.isEmpty()) {
            jdbc.sql("""
                    UPDATE room SET status = 'CLOSED'
                    WHERE id IN (:rooms) AND NOT EXISTS (SELECT 1 FROM room_member m WHERE m.room_id = room.id)
                    """).param("rooms", rooms).update();
        }
        log.info("Cuenta borrada a pedido de su dueno");
    }
}
