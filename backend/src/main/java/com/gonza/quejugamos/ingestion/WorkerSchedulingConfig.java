package com.gonza.quejugamos.ingestion;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Los jobs programados solo se activan en el proceso worker. */
@Configuration
@Profile("worker")
@EnableScheduling
public class WorkerSchedulingConfig {
}
