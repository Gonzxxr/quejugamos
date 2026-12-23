package com.gonza.quejugamos.alerting;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

/**
 * Compara lo que anda mal ahora con lo ya avisado: un aviso cuando aparece un problema y otro cuando se
 * resuelve. Lo avisado se guarda en Redis, asi un reinicio del worker no repite los mensajes.
 */
@Service
public class AlertService {

    static final String OPEN_KEY = "alertas:abiertas";
    /** La mira deploy/quejugamos-latido.sh: si falta, el worker no esta revisando nada. */
    static final String ALIVE_KEY = "alertas:ultima-revision";

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final ProblemFinder finder;
    private final NtfyClient ntfy;
    private final StringRedisTemplate redis;
    private final AlertProperties properties;

    public AlertService(ProblemFinder finder, NtfyClient ntfy, StringRedisTemplate redis, AlertProperties properties) {
        this.finder = finder;
        this.ntfy = ntfy;
        this.redis = redis;
        this.properties = properties;
    }

    public void check() {
        List<Problem> problems = finder.find();
        if (ntfy.enabled()) {
            notifyChanges(problems);
        }
        redis.opsForValue().set(ALIVE_KEY, Instant.now().toString(), properties.aliveTtl());
    }

    private void notifyChanges(List<Problem> problems) {
        Map<Object, Object> solved = new HashMap<>(redis.opsForHash().entries(OPEN_KEY));
        for (Problem p : problems) {
            boolean known = solved.remove(p.key()) != null;
            if (!known && send(p.title(), p.detail(), "warning")) {
                redis.opsForHash().put(OPEN_KEY, p.key(), p.title());
            }
        }
        solved.forEach((key, title) -> {
            if (send("Resuelto: " + title, "Ya no aparece en la ultima revision", "white_check_mark")) {
                redis.opsForHash().delete(OPEN_KEY, key);
            }
        });
    }

    /** Si no se pudo entregar no se anota nada, y la proxima revision lo intenta de nuevo. */
    private boolean send(String title, String message, String tag) {
        try {
            ntfy.send(title, message, tag);
            return true;
        } catch (RestClientException e) {
            log.warn("No se pudo mandar el aviso '{}': {}", title, e.getClass().getSimpleName());
            return false;
        }
    }
}
