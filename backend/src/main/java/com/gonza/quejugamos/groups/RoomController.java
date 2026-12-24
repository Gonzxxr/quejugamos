package com.gonza.quejugamos.groups;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.recommendation.RecommendationFilters;
import com.gonza.quejugamos.recommendation.RecommendationRequest;
import com.gonza.quejugamos.recommendation.RecommendationResult;
import com.gonza.quejugamos.recommendation.RecommendationService;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("web")
@RequestMapping("/api/v1/rooms")
public class RoomController {

    private final RoomService rooms;
    private final RecommendationService recommendations;

    public RoomController(RoomService rooms, RecommendationService recommendations) {
        this.rooms = rooms;
        this.recommendations = recommendations;
    }

    @PostMapping
    public ResponseEntity<RoomView> create(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(rooms.create(userId(jwt)));
    }

    @PostMapping("/join")
    public RoomView join(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody JoinRoom body) {
        return rooms.join(userId(jwt), body.code(), body.invitedBy());
    }

    @GetMapping("/{id}")
    public RoomView get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return rooms.view(id, userId(jwt));
    }

    @PostMapping("/{id}/leave")
    public ResponseEntity<Void> leave(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        rooms.leave(id, userId(jwt));
        return ResponseEntity.noContent().build();
    }

    /** Cambia los filtros para toda la sala (D-47). Si dos cambian a la vez, queda el ultimo. */
    @PutMapping("/{id}/filters")
    public RoomView filters(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody RoomFilters filters) {
        return rooms.changeFilters(id, userId(jwt), filters);
    }

    @PostMapping("/{id}/recommendations")
    public RecommendationResult recommend(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
            @Valid @RequestBody(required = false) RecommendationRequest filters) {
        long userId = userId(jwt);
        List<Long> members = rooms.membersForRecommendation(id, userId);
        return recommendations.forRoom(id, userId, members,
                filters == null ? RecommendationFilters.NONE : filters.toFilters(),
                filters == null ? RecommendationService.COUNT : filters.limitOrDefault());
    }

    /** El resultado completo de la ultima recomendacion de la sala, el mismo que vio quien la pidio. */
    @GetMapping("/{id}/recommendations/latest")
    public RecommendationResult latest(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        rooms.checkMember(id, userId(jwt));
        return recommendations.latestForRoom(id)
                .orElseThrow(() -> new NotFoundException("Recomendación de la sala", id));
    }

    /** "¡Jugamos este!". Devuelve la sala, con el elegido. */
    @PostMapping("/{id}/recommendations/{recommendationId}/accept")
    public RoomView accept(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long recommendationId,
            @Valid @RequestBody AcceptGame body) {
        long userId = userId(jwt);
        rooms.checkMember(id, userId);
        recommendations.accept(id, recommendationId, body.gameId(), userId);
        return rooms.view(id, userId);
    }

    public record AcceptGame(@NotNull @Positive Long gameId) {
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }

    /** invitedBy: quien compartio el link (opcional, D-27). */
    public record JoinRoom(@NotBlank @Size(max = 16) String code, @Positive Long invitedBy) {
    }
}
