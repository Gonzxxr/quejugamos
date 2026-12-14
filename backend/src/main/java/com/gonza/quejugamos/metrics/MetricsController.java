package com.gonza.quejugamos.metrics;

import com.gonza.quejugamos.common.NotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("web")
public class MetricsController {

    private final AcceptanceService acceptances;
    private final MetricsService metrics;
    private final AdminAccess admin;

    public MetricsController(AcceptanceService acceptances, MetricsService metrics, AdminAccess admin) {
        this.acceptances = acceptances;
        this.metrics = metrics;
        this.admin = admin;
    }

    public record OpenGame(@NotNull @Positive Long gameId) {
    }

    /** "Ver en Steam": la app lo avisa al abrir un juego recomendado; cuenta como elegido para la metrica. */
    @PostMapping("/api/v1/me/recommendations/{recommendationId}/open")
    public ResponseEntity<Void> opened(@AuthenticationPrincipal Jwt jwt, @PathVariable long recommendationId,
            @Valid @RequestBody OpenGame body) {
        acceptances.opened(userId(jwt), recommendationId, body.gameId());
        return ResponseEntity.noContent().build();
    }

    /** La metrica principal. Solo administradores; para el resto no existe (404). */
    @GetMapping("/api/v1/admin/metrics")
    public MetricsReport report(@AuthenticationPrincipal Jwt jwt) {
        if (!admin.isAdmin(userId(jwt))) {
            throw new NotFoundException("Recurso", "metrics");
        }
        return metrics.report();
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
