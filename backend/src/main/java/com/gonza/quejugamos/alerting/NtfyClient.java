package com.gonza.quejugamos.alerting;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Manda una notificacion al celular con ntfy. */
@Component
public class NtfyClient {

    private final RestClient client;
    private final String topic;

    public NtfyClient(AlertProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().baseUrl(properties.ntfyUrl()).requestFactory(factory).build();
        this.topic = properties.ntfyTopic();
    }

    public boolean enabled() {
        return !topic.isBlank();
    }

    /** @throws org.springframework.web.client.RestClientException si no se pudo entregar */
    public void send(String title, String message, String tag) {
        client.post().contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("topic", topic, "title", title, "message", message, "tags", List.of(tag)))
                .retrieve().toBodilessEntity();
    }
}
