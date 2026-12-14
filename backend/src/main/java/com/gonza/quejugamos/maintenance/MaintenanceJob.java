package com.gonza.quejugamos.maintenance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Corre el mantenimiento en el worker: al arrancar (con un pequeno retraso) y despues cada tanto. */
@Component
@Profile("worker")
public class MaintenanceJob {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceJob.class);

    private final MaintenanceService maintenance;

    public MaintenanceJob(MaintenanceService maintenance) {
        this.maintenance = maintenance;
    }

    @Scheduled(
            initialDelayString = "${quejugamos.worker.maintenance-initial-delay}",
            fixedDelayString = "${quejugamos.worker.maintenance-interval}")
    public void run() {
        // Cada tarea por separado: si una falla, la otra igual corre.
        try {
            maintenance.ensureUpcomingPartitions();
        } catch (RuntimeException e) {
            log.error("Fallo la creacion de particiones", e);
        }
        try {
            maintenance.refreshPopularity();
        } catch (RuntimeException e) {
            log.error("Fallo el refresco de la popularidad de los juegos", e);
        }
        try {
            int deleted = maintenance.cleanUpOldJobs();
            if (deleted > 0) {
                log.info("Mantenimiento: {} trabajos viejos borrados de la cola", deleted);
            }
        } catch (RuntimeException e) {
            log.error("Fallo la limpieza de la cola", e);
        }
    }
}
