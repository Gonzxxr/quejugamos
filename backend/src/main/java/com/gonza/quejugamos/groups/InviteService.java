package com.gonza.quejugamos.groups;

import com.gonza.quejugamos.common.ConflictException;
import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.common.TooManyRequestsException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invitaciones dentro de la app (D-27, paso 2). Solo se puede invitar a "gente conocida": quien ya compartio una
 * sala o una recomendacion de grupo con uno, o un amigo de Steam que usa la app. Asi nadie recibe invitaciones de
 * desconocidos y no se puede usar para descubrir quien usa QuéJugamos.
 */
@Service
public class InviteService {

    static final int MAX_INVITES_PER_HOUR = 30;
    static final int MAX_LISTED = 50;

    /**
     * Gente conocida de :me, con por que se la conoce. La amistad en Steam es mutua: alcanza con que uno de los dos
     * tenga la lista publica, por eso se mira en las dos direcciones.
     */
    private static final String KNOWN_PEOPLE = """
            WITH played AS (
                SELECT m2.user_id FROM room_member m1 JOIN room_member m2 ON m2.room_id = m1.room_id
                WHERE m1.user_id = :me AND m2.user_id <> :me
                UNION
                SELECT r2.user_id FROM recommendation_member r1 JOIN recommendation_member r2
                    ON r2.recommendation_id = r1.recommendation_id
                WHERE r1.user_id = :me AND r2.user_id <> :me
            ),
            mine AS (SELECT id, external_id FROM linked_account WHERE user_id = :me AND provider = 'STEAM'),
            steam AS (
                SELECT la.user_id FROM account_friend f
                JOIN mine ON f.linked_account_id = mine.id
                JOIN linked_account la ON la.provider = 'STEAM' AND la.external_id = f.friend_external_id
                UNION
                SELECT la.user_id FROM account_friend f
                JOIN mine ON f.friend_external_id = mine.external_id
                JOIN linked_account la ON la.id = f.linked_account_id
            ),
            known AS (
                SELECT user_id, bool_or(src = 'P') AS played, bool_or(src = 'S') AS steam
                FROM (SELECT user_id, 'P' AS src FROM played UNION ALL SELECT user_id, 'S' FROM steam) k
                WHERE user_id <> :me
                GROUP BY user_id
            )
            """;

    private final JdbcClient jdbc;
    private final StringRedisTemplate redis;
    private final Clock clock;
    private final RoomService rooms;

    public InviteService(JdbcClient jdbc, StringRedisTemplate redis, Clock clock, RoomService rooms) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.clock = clock;
        this.rooms = rooms;
    }

    /** A quien puedo invitar a esta sala: la gente conocida que todavia no esta adentro. */
    @Transactional(readOnly = true)
    public Invitables invitables(long roomId, long me) {
        rooms.checkMember(roomId, me);
        List<Invitables.Person> people = jdbc.sql(KNOWN_PEOPLE + """
                SELECT u.id, u.display_name, u.avatar_url, k.played, k.steam,
                       EXISTS (SELECT 1 FROM room_invite i
                               WHERE i.room_id = :r AND i.to_user = u.id AND i.status = 'PENDING') AS invited
                FROM known k JOIN app_user u ON u.id = k.user_id
                WHERE NOT EXISTS (SELECT 1 FROM room_member m WHERE m.room_id = :r AND m.user_id = u.id)
                ORDER BY k.played DESC, lower(u.display_name), u.id
                LIMIT :limit
                """)
                .param("me", me).param("r", roomId).param("limit", MAX_LISTED)
                .query((rs, i) -> new Invitables.Person(rs.getLong("id"), rs.getString("display_name"),
                        rs.getString("avatar_url"), rs.getBoolean("played"), rs.getBoolean("steam"), rs.getBoolean("invited")))
                .list();
        Boolean friendsPrivate = jdbc.sql("""
                SELECT friends_private FROM linked_account WHERE user_id = :me AND provider = 'STEAM' LIMIT 1
                """).param("me", me).query(Boolean.class).optional().orElse(null);
        return new Invitables(people, Boolean.TRUE.equals(friendsPrivate));
    }

    /**
     * Invita a una persona conocida. Invitar dos veces no duplica nada; si esa persona ya rechazo una invitacion a
     * esta sala, no se le vuelve a mandar (pero tampoco se le avisa a quien invita: no es asunto suyo).
     */
    @Transactional
    public void invite(long roomId, long me, long to) {
        rooms.checkMember(roomId, me);
        if (rooms.lockOpen(roomId).isEmpty()) {
            throw new ConflictException("La sala está cerrada o venció. Creá una nueva.");
        }
        boolean known = to != me && jdbc.sql(KNOWN_PEOPLE + "SELECT EXISTS (SELECT 1 FROM known WHERE user_id = :to)")
                .param("me", me).param("to", to).query(Boolean.class).single();
        if (!known) {
            // Lo mismo que si no existiera: no sirve para averiguar quien usa la app.
            throw new NotFoundException("Persona", to);
        }
        if (rooms.isMember(roomId, to)) {
            return;
        }
        String key = "roominvite:sent:" + me;
        Long sent = redis.opsForValue().increment(key);
        if (sent != null && sent == 1) {
            redis.expire(key, Duration.ofHours(1));
        }
        if (sent != null && sent > MAX_INVITES_PER_HOUR) {
            throw new TooManyRequestsException("Mandaste muchas invitaciones. Probá de nuevo en un rato.");
        }
        jdbc.sql("""
                INSERT INTO room_invite (room_id, from_user, to_user)
                SELECT :r, :me, :to
                WHERE NOT EXISTS (SELECT 1 FROM room_invite WHERE room_id = :r AND to_user = :to AND status = 'DECLINED')
                ON CONFLICT DO NOTHING
                """).param("r", roomId).param("me", me).param("to", to).update();
    }

    /** Mis invitaciones pendientes a salas abiertas y vigentes en las que todavia no estoy, la mas nueva primero. */
    @Transactional(readOnly = true)
    public List<IncomingInvite> pending(long me) {
        return jdbc.sql("""
                SELECT i.id, i.room_id, r.code, i.created_at, u.id AS from_id, u.display_name, u.avatar_url,
                       (SELECT count(*) FROM room_member m WHERE m.room_id = r.id) AS members
                FROM room_invite i
                JOIN room r ON r.id = i.room_id
                JOIN app_user u ON u.id = i.from_user
                WHERE i.to_user = :me AND i.status = 'PENDING' AND r.status = 'OPEN' AND r.expires_at > :now
                  AND NOT EXISTS (SELECT 1 FROM room_member m WHERE m.room_id = r.id AND m.user_id = :me)
                ORDER BY i.created_at DESC, i.id DESC
                LIMIT 10
                """)
                .param("me", me).param("now", Timestamp.from(clock.instant()))
                .query((rs, n) -> new IncomingInvite(rs.getLong("id"), rs.getLong("room_id"), rs.getString("code"),
                        new IncomingInvite.From(rs.getLong("from_id"), rs.getString("display_name"), rs.getString("avatar_url")),
                        rs.getInt("members"), rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /** Acepta: entra a la sala, anotando quien invito (D-27), y devuelve la sala. */
    @Transactional
    public RoomView accept(long inviteId, long me) {
        Pending invite = pendingFor(inviteId, me);
        if (rooms.lockOpen(invite.roomId()).isEmpty()) {
            throw new ConflictException("La sala venció o se cerró.");
        }
        rooms.enter(invite.roomId(), me, invite.fromUser());
        // Si varios me invitaron a la misma sala, ya no queda ninguna pendiente.
        jdbc.sql("""
                UPDATE room_invite SET status = 'ACCEPTED', responded_at = now()
                WHERE room_id = :r AND to_user = :me AND status = 'PENDING'
                """).param("r", invite.roomId()).param("me", me).update();
        return rooms.view(invite.roomId(), me);
    }

    @Transactional
    public void decline(long inviteId, long me) {
        Pending invite = pendingFor(inviteId, me);
        jdbc.sql("""
                UPDATE room_invite SET status = 'DECLINED', responded_at = now()
                WHERE room_id = :r AND to_user = :me AND status = 'PENDING'
                """).param("r", invite.roomId()).param("me", me).update();
    }

    /** Una invitacion pendiente para mi; las ajenas o ya respondidas no existen (404). */
    private Pending pendingFor(long inviteId, long me) {
        return jdbc.sql("""
                SELECT room_id, from_user FROM room_invite WHERE id = :id AND to_user = :me AND status = 'PENDING'
                """)
                .param("id", inviteId).param("me", me)
                .query((rs, n) -> new Pending(rs.getLong("room_id"), rs.getLong("from_user")))
                .optional()
                .orElseThrow(() -> new NotFoundException("Invitación", inviteId));
    }

    private record Pending(long roomId, long fromUser) {
    }
}
