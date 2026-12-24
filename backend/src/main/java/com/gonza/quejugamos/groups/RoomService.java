package com.gonza.quejugamos.groups;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gonza.quejugamos.common.ConflictException;
import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.common.TooManyRequestsException;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Salas de juego. Entrar con el codigo es aceptar que el grupo vea las horas de cada uno en las razones.
 * Para quien no es integrante, una sala no existe (404): asi no se puede averiguar que salas hay.
 */
@Service
public class RoomService {

    static final Duration LIFETIME = Duration.ofHours(24);
    static final int MAX_MEMBERS = 8;
    static final int CODE_LENGTH = 6;
    /** Sin 0/O ni 1/I/L, que se confunden al dictar el codigo. */
    static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    static final int MAX_FAILED_JOINS = 10;
    static final Duration FAILED_JOIN_WINDOW = Duration.ofMinutes(10);

    private static final Logger log = LoggerFactory.getLogger(RoomService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final StringRedisTemplate redis;
    private final Clock clock;
    private final ObjectMapper json;

    public RoomService(JdbcClient jdbc, StringRedisTemplate redis, Clock clock, ObjectMapper json) {
        this.json = json;
        this.jdbc = jdbc;
        this.redis = redis;
        this.clock = clock;
    }

    @Transactional
    public RoomView create(long ownerId) {
        Instant expires = clock.instant().plus(LIFETIME);
        long roomId = insertWithUniqueCode(ownerId, expires);
        jdbc.sql("INSERT INTO room_member (room_id, user_id) VALUES (:r, :u)").param("r", roomId).param("u", ownerId).update();
        return view(roomId, ownerId);
    }

    /**
     * Entra a una sala con su codigo. Los intentos fallidos se cuentan por usuario: con codigos de 6 caracteres
     * adivinar es inviable, pero el limite evita que alguien los recorra a fuerza bruta.
     */
    @Transactional
    public RoomView join(long userId, String rawCode) {
        return join(userId, rawCode, null);
    }

    /**
     * Igual que {@link #join(long, String)}, con quien compartio el link (D-27). Ese dato solo se toma si es alguien
     * que ya esta en la sala y no es el mismo que entra: de lo contrario se ignora, sin error.
     */
    @Transactional
    public RoomView join(long userId, String rawCode, Long invitedBy) {
        String failKey = "roomjoin:fail:" + userId;
        String fails = redis.opsForValue().get(failKey);
        if (fails != null && Integer.parseInt(fails) >= MAX_FAILED_JOINS) {
            throw new TooManyRequestsException("Demasiados códigos incorrectos. Probá de nuevo en unos minutos.");
        }
        String code = rawCode == null ? "" : rawCode.strip().toUpperCase(Locale.ROOT);
        var room = jdbc.sql("""
                SELECT id FROM room WHERE code = :code AND status = 'OPEN' AND expires_at > :now FOR UPDATE
                """)
                .param("code", code).param("now", Timestamp.from(clock.instant()))
                .query(Long.class).optional();
        if (room.isEmpty()) {
            Long count = redis.opsForValue().increment(failKey);
            if (count != null && count == 1) {
                redis.expire(failKey, FAILED_JOIN_WINDOW);
            }
            throw new NotFoundException("Sala con código", code);
        }
        long roomId = room.get();
        enter(roomId, userId, invitedBy);
        return view(roomId, userId);
    }

    /**
     * Entra a una sala abierta y vigente por su id: para aceptar una invitacion (D-27). Las mismas reglas que con el
     * codigo; la sala tiene que estar bloqueada por el que llama ({@link #lockOpen}).
     */
    void enter(long roomId, long userId, Long invitedBy) {
        if (!isMember(roomId, userId)) {
            int members = jdbc.sql("SELECT count(*) FROM room_member WHERE room_id = :r").param("r", roomId)
                    .query(Integer.class).single();
            if (members >= MAX_MEMBERS) {
                throw new ConflictException("La sala está llena (máximo " + MAX_MEMBERS + ")");
            }
            boolean firstRoom = !jdbc.sql("SELECT EXISTS (SELECT 1 FROM room_member WHERE user_id = :u)")
                    .param("u", userId).query(Boolean.class).single();
            Long inviter = invitedBy != null && invitedBy != userId && isMember(roomId, invitedBy) ? invitedBy : null;
            jdbc.sql("INSERT INTO room_member (room_id, user_id, invited_by) VALUES (:r, :u, :i)")
                    .param("r", roomId).param("u", userId).param("i", inviter).update();
            if (inviter != null && firstRoom) {
                markReferred(userId, inviter);
            }
        }
    }

    /** Bloquea la sala si esta abierta y vigente; vacio si no (vencio, se cerro o no existe). */
    java.util.Optional<Long> lockOpen(long roomId) {
        return jdbc.sql("SELECT id FROM room WHERE id = :r AND status = 'OPEN' AND expires_at > :now FOR UPDATE")
                .param("r", roomId).param("now", Timestamp.from(clock.instant()))
                .query(Long.class).optional();
    }

    /** Anota quien trajo a una cuenta nueva: solo la primera vez y solo si la cuenta es de la ultima semana. */
    private void markReferred(long userId, long inviter) {
        jdbc.sql("""
                UPDATE app_user SET referred_by = :i, referred_at = now()
                WHERE id = :u AND referred_by IS NULL AND created_at > now() - interval '7 days'
                """).param("u", userId).param("i", inviter).update();
    }

    @Transactional(readOnly = true)
    public RoomView view(long roomId, long userId) {
        requireMember(roomId, userId);
        RoomRow room = jdbc.sql("""
                SELECT r.code, r.owner_id, r.expires_at, r.filters, r.filters_version, r.filters_changed_by, c.display_name
                FROM room r LEFT JOIN app_user c ON c.id = r.filters_changed_by
                WHERE r.id = :r
                """)
                .param("r", roomId)
                .query((rs, i) -> new RoomRow(rs.getString("code"), rs.getLong("owner_id"), rs.getTimestamp("expires_at").toInstant(),
                        sharedFilters(rs)))
                .single();
        List<RoomView.Member> members = jdbc.sql("""
                SELECT m.user_id, u.display_name, u.avatar_url FROM room_member m JOIN app_user u ON u.id = m.user_id
                WHERE m.room_id = :r ORDER BY m.joined_at, m.user_id
                """)
                .param("r", roomId)
                .query((rs, i) -> new RoomView.Member(rs.getLong("user_id"), rs.getString("display_name"), rs.getString("avatar_url")))
                .list();
        return new RoomView(roomId, room.code(), room.ownerId(), room.expiresAt(), members, latest(roomId), room.filters());
    }

    /** Null si nadie los toco, o si son de una version con opciones que esta ya no conoce: mejor sin filtros que sin sala. */
    private RoomView.SharedFilters sharedFilters(ResultSet rs) throws SQLException {
        String stored = rs.getString("filters");
        if (stored == null) {
            return null;
        }
        try {
            return new RoomView.SharedFilters(rs.getInt("filters_version"), rs.getObject("filters_changed_by", Long.class),
                    rs.getString("display_name"), json.readValue(stored, RoomFilters.class));
        } catch (JsonProcessingException e) {
            log.warn("Filtros de sala que no se pueden leer: {}", e.getOriginalMessage());
            return null;
        }
    }

    /** Cambia los filtros para todos (D-47). Mandar los mismos no cuenta como cambio. */
    @Transactional
    public RoomView changeFilters(long roomId, long userId, RoomFilters filters) {
        requireMember(roomId, userId);
        if (lockOpen(roomId).isEmpty()) {
            throw new ConflictException("La sala está cerrada o venció. Creá una nueva.");
        }
        try {
            jdbc.sql("""
                    UPDATE room SET filters = CAST(:f AS jsonb), filters_version = filters_version + 1, filters_changed_by = :u
                    WHERE id = :r AND filters IS DISTINCT FROM CAST(:f AS jsonb)
                    """).param("f", json.writeValueAsString(filters)).param("u", userId).param("r", roomId).update();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        return view(roomId, userId);
    }

    /** Las salas abiertas y vigentes donde esta el usuario, la mas nueva primero. */
    @Transactional(readOnly = true)
    public List<RoomView> mine(long userId) {
        return jdbc.sql("""
                SELECT r.id FROM room r JOIN room_member m ON m.room_id = r.id
                WHERE m.user_id = :u AND r.status = 'OPEN' AND r.expires_at > :now
                ORDER BY r.created_at DESC, r.id DESC
                """)
                .param("u", userId).param("now", Timestamp.from(clock.instant()))
                .query(Long.class).list()
                .stream().map(id -> view(id, userId)).toList();
    }

    private RoomView.Latest latest(long roomId) {
        return jdbc.sql("""
                SELECT r.id, u.display_name AS requested_by, r.created_at,
                       c.game_id, g.name AS game_name, cu.display_name AS chosen_by, c.accepted_at
                FROM recommendation r
                JOIN app_user u ON u.id = r.requested_by
                LEFT JOIN recommendation_item c ON c.recommendation_id = r.id AND c.accepted_at IS NOT NULL
                LEFT JOIN game g ON g.id = c.game_id
                LEFT JOIN app_user cu ON cu.id = c.accepted_by
                WHERE r.room_id = :r
                ORDER BY r.id DESC, c.accepted_at DESC NULLS LAST
                LIMIT 1
                """)
                .param("r", roomId)
                .query((rs, i) -> {
                    long gameId = rs.getLong("game_id");
                    RoomView.Chosen chosen = rs.wasNull() ? null : new RoomView.Chosen(
                            gameId, rs.getString("game_name"), rs.getString("chosen_by"), rs.getTimestamp("accepted_at").toInstant());
                    return new RoomView.Latest(rs.getLong("id"), rs.getString("requested_by"),
                            rs.getTimestamp("created_at").toInstant(), chosen);
                })
                .optional().orElse(null);
    }

    /** Que el usuario este en la sala; si no, para el la sala no existe (404). */
    public void checkMember(long roomId, long userId) {
        requireMember(roomId, userId);
    }

    /** Sale de la sala. Si no queda nadie, la sala se cierra. */
    @Transactional
    public void leave(long roomId, long userId) {
        requireMember(roomId, userId);
        jdbc.sql("DELETE FROM room_member WHERE room_id = :r AND user_id = :u").param("r", roomId).param("u", userId).update();
        jdbc.sql("""
                UPDATE room SET status = 'CLOSED'
                WHERE id = :r AND NOT EXISTS (SELECT 1 FROM room_member WHERE room_id = :r)
                """).param("r", roomId).update();
    }

    /** Integrantes de una sala abierta y vigente, para pedir la recomendacion. */
    @Transactional(readOnly = true)
    public List<Long> membersForRecommendation(long roomId, long userId) {
        RoomView room = view(roomId, userId);
        Boolean open = jdbc.sql("SELECT status = 'OPEN' AND expires_at > :now FROM room WHERE id = :r")
                .param("r", roomId).param("now", Timestamp.from(clock.instant()))
                .query(Boolean.class).single();
        if (!open) {
            throw new ConflictException("La sala está cerrada o venció. Creá una nueva.");
        }
        return room.members().stream().map(RoomView.Member::userId).toList();
    }

    private record RoomRow(String code, long ownerId, Instant expiresAt, RoomView.SharedFilters filters) {
    }

    private long insertWithUniqueCode(long ownerId, Instant expires) {
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                return jdbc.sql("""
                        INSERT INTO room (owner_id, code, expires_at) VALUES (:o, :c, :e) RETURNING id
                        """)
                        .param("o", ownerId).param("c", newCode()).param("e", Timestamp.from(expires))
                        .query(Long.class).single();
            } catch (DuplicateKeyException e) {
                // Choque de codigo (muy improbable): se prueba otro.
            }
        }
        throw new IllegalStateException("No se pudo generar un código de sala único");
    }

    static String newCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    boolean isMember(long roomId, long userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM room_member WHERE room_id = :r AND user_id = :u)")
                .param("r", roomId).param("u", userId).query(Boolean.class).single();
    }

    private void requireMember(long roomId, long userId) {
        if (!isMember(roomId, userId)) {
            throw new NotFoundException("Sala", roomId);
        }
    }
}
