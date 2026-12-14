package com.gonza.quejugamos.library;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param syncCooldown tiempo minimo entre dos sincronizaciones pedidas por el usuario */
@ConfigurationProperties(prefix = "quejugamos.library")
public record LibraryProperties(Duration syncCooldown) {
}
