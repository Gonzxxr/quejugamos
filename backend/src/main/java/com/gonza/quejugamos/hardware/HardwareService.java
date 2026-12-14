package com.gonza.quejugamos.hardware;

import com.gonza.quejugamos.common.BadRequestException;
import java.sql.Array;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** La PC de cada usuario: solo existe si dio permiso en la app (D-17). */
@Service
public class HardwareService {

    private final JdbcClient jdbc;
    private final GpuMatcher gpus = GpuMatcher.standard();

    public HardwareService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Lo que se muestra en "Mi PC".
     *
     * @param gpuName   la placa que cuenta (null si no se reconocio ninguna)
     * @param gpuManual true si la eligio el usuario a mano
     */
    public record View(List<String> detectedGpus, String gpuName, Integer gpuTier, boolean gpuManual,
                       String cpu, Integer cpuTier, Integer ramMb, Instant updatedAt) {
    }

    @Transactional
    public View save(long userId, List<String> detectedGpus, String cpu, Integer ramMb, String chosenGpu) {
        if (chosenGpu != null && gpus.byName(chosenGpu).isEmpty()) {
            throw new BadRequestException("Esa placa no está en la lista");
        }
        String[] raw = detectedGpus == null ? new String[0]
                : detectedGpus.stream().map(String::strip).filter(s -> !s.isEmpty()).distinct().toArray(String[]::new);
        jdbc.sql("""
                INSERT INTO user_hardware (user_id, gpu_raw, gpu_manual_name, cpu_raw, ram_mb, updated_at)
                VALUES (:u, :gpus, :manual, :cpu, :ram, now())
                ON CONFLICT (user_id) DO UPDATE SET gpu_raw = EXCLUDED.gpu_raw, gpu_manual_name = EXCLUDED.gpu_manual_name,
                    cpu_raw = EXCLUDED.cpu_raw, ram_mb = EXCLUDED.ram_mb, updated_at = now()
                """)
                .param("u", userId).param("gpus", raw).param("manual", chosenGpu)
                .param("cpu", cpu == null || cpu.isBlank() ? null : cpu.strip()).param("ram", ramMb)
                .update();
        return get(userId).orElseThrow();
    }

    @Transactional(readOnly = true)
    public Optional<View> get(long userId) {
        return jdbc.sql("SELECT gpu_raw, gpu_manual_name, cpu_raw, ram_mb, updated_at FROM user_hardware WHERE user_id = :u")
                .param("u", userId)
                .query((rs, i) -> {
                    UserHardware hw = new UserHardware(strings(rs.getArray("gpu_raw")), rs.getString("gpu_manual_name"),
                            rs.getString("cpu_raw"), rs.getObject("ram_mb", Integer.class));
                    var gpu = hw.gpu(gpus);
                    var cpuTier = hw.cpuTier();
                    return new View(hw.gpuRaw(), gpu.map(GpuModel::label).orElse(null), gpu.map(GpuModel::tier).orElse(null),
                            hw.gpuManualName() != null && gpu.isPresent(), hw.cpuRaw(),
                            cpuTier.isPresent() ? cpuTier.getAsInt() : null, hw.ramMb(), rs.getTimestamp("updated_at").toInstant());
                })
                .optional();
    }

    @Transactional
    public void delete(long userId) {
        jdbc.sql("DELETE FROM user_hardware WHERE user_id = :u").param("u", userId).update();
    }

    /** Las placas de la tabla, para elegir a mano (sin las estimaciones genericas). */
    public List<GpuModel> catalog() {
        return gpus.catalog();
    }

    static List<String> strings(Array array) throws SQLException {
        return array == null ? List.of() : List.of((String[]) array.getArray());
    }
}
