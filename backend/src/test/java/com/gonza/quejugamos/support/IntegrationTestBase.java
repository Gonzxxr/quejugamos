package com.gonza.quejugamos.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base de los tests de integracion: un Postgres y un Redis reales (Testcontainers) compartidos por
 * toda la corrida, y la base limpia antes de cada test.
 */
@SpringBootTest(properties = {
    // Que el worker no consulte la cola por su cuenta mientras el test la usa a mano.
    "quejugamos.worker.poll-interval=PT24H",
    "quejugamos.worker.catalog-sweep-interval=PT24H",
    "quejugamos.worker.maintenance-initial-delay=PT24H",
    "quejugamos.worker.catalog-seed-initial-delay=PT24H",
    "quejugamos.worker.price-refresh-initial-delay=PT24H",
    "quejugamos.worker.fx-refresh-initial-delay=PT24H",
    "quejugamos.alerts.check-initial-delay=PT24H",
    "quejugamos.metrics.queue-interval=PT24H",
    // Los tests cambian el catalogo entre pedido y pedido: sin memoria, cada pedido lee la base.
    "quejugamos.recommendation.catalog-cache-ttl=PT0S",
    "quejugamos.steam.api-key=clave-de-prueba",
    "quejugamos.auth.jwt-secret=" + IntegrationTestBase.JWT_SECRET,
    // Red de seguridad: los tests nunca llaman a sitios reales. Si alguno se olvida de simular una API,
    // falla enseguida contra esta direccion en vez de salir a internet.
    "quejugamos.alerts.ntfy-url=" + IntegrationTestBase.NOWHERE,
    "quejugamos.steam.base-url=" + IntegrationTestBase.NOWHERE,
    "quejugamos.steam-store.base-url=" + IntegrationTestBase.NOWHERE,
    "quejugamos.steamspy.base-url=" + IntegrationTestBase.NOWHERE,
    "quejugamos.pricing.dolar-api-url=" + IntegrationTestBase.NOWHERE,
    "quejugamos.auth.steam-openid-url=" + IntegrationTestBase.NOWHERE + "/openid/login"
})
public abstract class IntegrationTestBase {

    public static final String JWT_SECRET = "secreto-de-prueba-secreto-de-prueba-0123456789";
    public static final String NOWHERE = "http://127.0.0.1:1";

    // Spring guarda un contexto (con sus 10 conexiones) por cada configuracion distinta de test: con 100 no alcanza.
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16")
            .withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=300");
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7")).withExposedPorts(6379);

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected StringRedisTemplate redis;

    @BeforeEach
    void cleanState() {
        jdbc.execute("TRUNCATE sync_job, library_entry, playtime_snapshot, game_external_id, game, genre, tag, fx_rate, "
                + "linked_account, app_user RESTART IDENTITY CASCADE");
        // La vista no se vacia con TRUNCATE; sin esto los ids reciclados heredarian popularidad de otro test.
        jdbc.execute("REFRESH MATERIALIZED VIEW game_popularity");
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();
    }

    protected long createUser(String name) {
        return jdbc.queryForObject("INSERT INTO app_user (display_name) VALUES (?) RETURNING id", Long.class, name);
    }

    protected long createSteamAccount(long userId, String steamId) {
        return jdbc.queryForObject("""
                INSERT INTO linked_account (user_id, provider, external_id) VALUES (?, 'STEAM', ?) RETURNING id
                """, Long.class, userId, steamId);
    }
}
