package com.gonza.quejugamos.groups;

import com.gonza.quejugamos.recommendation.RecommendationResult;
import com.gonza.quejugamos.recommendation.RecommendationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
    public ResponseEntity<RoomView> create(@AuthenticationPrincipal Jwt jwt, @RequestBody(required = false) CreateRoom body) {
        boolean freeOnly = body != null && Boolean.TRUE.equals(body.freeOnly());
        return ResponseEntity.status(HttpStatus.CREATED).body(rooms.create(userId(jwt), freeOnly));
    }

    @PostMapping("/join")
    public RoomView join(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody JoinRoom body) {
        return rooms.join(userId(jwt), body.code());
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

    @PostMapping("/{id}/recommendations")
    public RecommendationResult recommend(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        long userId = userId(jwt);
        RoomService.RoomContext room = rooms.forRecommendation(id, userId);
        return recommendations.forRoom(id, userId, room.memberIds(), room.freeOnly());
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }

    public record CreateRoom(Boolean freeOnly) {
    }

    public record JoinRoom(@NotBlank @Size(max = 16) String code) {
    }
}
