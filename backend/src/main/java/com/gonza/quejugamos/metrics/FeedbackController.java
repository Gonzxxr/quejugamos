package com.gonza.quejugamos.metrics;

import com.gonza.quejugamos.metrics.Feedback.Answer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** "¿Les gustó?" (D-26). */
@RestController
@Profile("web")
public class FeedbackController {

    private final FeedbackService feedback;

    public FeedbackController(FeedbackService feedback) {
        this.feedback = feedback;
    }

    public record AnswerBody(@NotNull @Positive Long gameId, @NotNull Answer answer) {
    }

    public record GameBody(@NotNull @Positive Long gameId) {
    }

    /** La pregunta para mostrar, o 204 si no hay ninguna. */
    @GetMapping("/api/v1/me/feedback/pending")
    public ResponseEntity<Feedback.Pending> pending(@AuthenticationPrincipal Jwt jwt) {
        return feedback.pending(userId(jwt)).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/api/v1/me/feedback")
    public ResponseEntity<Void> answer(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AnswerBody body) {
        feedback.answer(userId(jwt), body.gameId(), body.answer());
        return ResponseEntity.noContent().build();
    }

    /** "Ahora no". */
    @PostMapping("/api/v1/me/feedback/snooze")
    public ResponseEntity<Void> snooze(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody GameBody body) {
        feedback.snooze(userId(jwt), body.gameId());
        return ResponseEntity.noContent().build();
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
