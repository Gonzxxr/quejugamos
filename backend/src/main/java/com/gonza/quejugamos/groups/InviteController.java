package com.gonza.quejugamos.groups;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Invitaciones dentro de la app (D-27, paso 2). */
@RestController
@Profile("web")
public class InviteController {

    private final InviteService invites;

    public InviteController(InviteService invites) {
        this.invites = invites;
    }

    @GetMapping("/api/v1/rooms/{id}/invitables")
    public Invitables invitables(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return invites.invitables(id, userId(jwt));
    }

    @PostMapping("/api/v1/rooms/{id}/invites")
    public ResponseEntity<Void> invite(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody InviteBody body) {
        invites.invite(id, userId(jwt), body.userId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/me/invites")
    public List<IncomingInvite> mine(@AuthenticationPrincipal Jwt jwt) {
        return invites.pending(userId(jwt));
    }

    @PostMapping("/api/v1/me/invites/{id}/accept")
    public RoomView accept(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return invites.accept(id, userId(jwt));
    }

    @PostMapping("/api/v1/me/invites/{id}/decline")
    public ResponseEntity<Void> decline(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        invites.decline(id, userId(jwt));
        return ResponseEntity.noContent().build();
    }

    public record InviteBody(@NotNull @Positive Long userId) {
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
