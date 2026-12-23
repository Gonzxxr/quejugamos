package com.gonza.quejugamos.alerting;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Revisa cada tanto si algo anda mal. Solo en el worker. */
@Component
@Profile("worker")
public class AlertJob {

    private static final Logger log = LoggerFactory.getLogger(AlertJob.class);

    private final AlertService alerts;

    public AlertJob(AlertService alerts) {
        this.alerts = alerts;
    }

    @Scheduled(
            initialDelayString = "${quejugamos.alerts.check-initial-delay}",
            fixedDelayString = "${quejugamos.alerts.check-interval}")
    public void run() {
        try {
            alerts.check();
        } catch (RuntimeException e) {
            log.error("Fallo la revision de alertas", e);
        }
    }
}
