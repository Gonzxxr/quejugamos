package com.gonza.quejugamos.hardware;

import java.util.List;
import java.util.OptionalInt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Guarda el nivel minimo de placa y procesador de cada juego, calculado desde el texto de sus requisitos (D-17).
 * Se calcula al cargar la ficha y, si cambia la tabla, el mantenimiento recalcula los que quedaron con otra version.
 */
@Service
public class RequirementTiers {

    private static final Logger log = LoggerFactory.getLogger(RequirementTiers.class);
    static final int BATCH = 500;

    private final JdbcClient jdbc;
    private final GpuMatcher gpus = GpuMatcher.standard();

    public RequirementTiers(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Calcula y guarda los niveles de un juego que ya tiene fila en game_requirements. */
    public void update(long gameId, String gpuText, String cpuText) {
        var gpu = gpus.requirement(gpuText);
        OptionalInt cpu = CpuRating.requirement(cpuText);
        jdbc.sql("""
                UPDATE game_requirements SET min_gpu_tier = :gpuTier, min_gpu_name = :gpuName,
                    min_gpu_estimated = :estimated, min_cpu_tier = :cpuTier, tiers_version = :version
                WHERE game_id = :id
                """)
                .param("gpuTier", gpu.map(GpuModel::tier).orElse(null))
                .param("gpuName", gpu.map(GpuModel::label).orElse(null))
                .param("estimated", gpu.map(m -> GpuMatcher.GENERIC.equals(m.vendor())).orElse(false))
                .param("cpuTier", cpu.isPresent() ? cpu.getAsInt() : null)
                .param("version", gpus.version())
                .param("id", gameId)
                .update();
    }

    private void markWithoutTiers(long gameId) {
        jdbc.sql("""
                UPDATE game_requirements SET min_gpu_tier = NULL, min_gpu_name = NULL, min_gpu_estimated = FALSE,
                    min_cpu_tier = NULL, tiers_version = :version WHERE game_id = :id
                """).param("version", gpus.version()).param("id", gameId).update();
    }

    /** Recalcula los juegos calculados con otra version de la tabla (o nunca calculados). @return cuantos */
    public int refreshOutdated() {
        int total = 0;
        while (true) {
            record Row(long gameId, String gpu, String cpu) {
            }
            List<Row> rows = jdbc.sql("""
                    SELECT game_id, min_gpu_text, min_cpu_text FROM game_requirements
                    WHERE tiers_version IS DISTINCT FROM :version ORDER BY game_id LIMIT :batch
                    """)
                    .param("version", gpus.version()).param("batch", BATCH)
                    .query((rs, i) -> new Row(rs.getLong(1), rs.getString(2), rs.getString(3)))
                    .list();
            for (Row r : rows) {
                try {
                    update(r.gameId(), r.gpu(), r.cpu());
                } catch (RuntimeException e) {
                    // Un texto raro no puede frenar al resto. Queda sin niveles y marcado con esta version, para no
                    // reintentarlo en cada vuelta (si no, este bucle no terminaria).
                    log.warn("No se pudieron calcular los niveles del juego {}: {}", r.gameId(), e.getMessage());
                    markWithoutTiers(r.gameId());
                }
            }
            total += rows.size();
            if (rows.size() < BATCH) {
                break;
            }
        }
        if (total > 0) {
            log.info("Niveles de hardware recalculados para {} juegos (tabla version {})", total, gpus.version());
        }
        return total;
    }
}
