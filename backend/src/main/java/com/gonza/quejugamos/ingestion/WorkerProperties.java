package com.gonza.quejugamos.ingestion;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "quejugamos.worker")
public record WorkerProperties(
        Duration pollInterval,
        Duration lockDuration,
        int maxAttempts,
        int maxJobsPerPoll,
        Duration catalogSweepInterval,
        int catalogSweepBatch,
        Duration catalogSeedInterval,
        int catalogSeedPages) {
}
