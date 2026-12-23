package com.gonza.quejugamos.alerting;

/** Algo que anda mal ahora. {@code key} lo identifica entre una revision y la siguiente. */
public record Problem(String key, String title, String detail) {
}
