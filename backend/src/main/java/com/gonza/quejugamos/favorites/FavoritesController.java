package com.gonza.quejugamos.favorites;

import com.gonza.quejugamos.favorites.FavoritesService.Favorites;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** "Elegí tres juegos que te gustan" (D-50). */
@RestController
@Profile("web")
public class FavoritesController {

    private final FavoritesService favorites;

    public FavoritesController(FavoritesService favorites) {
        this.favorites = favorites;
    }

    public record FavoritesBody(@NotNull @Size(max = 50) List<@NotNull @Positive Long> gameIds) {
    }

    @GetMapping("/api/v1/me/favorites")
    public Favorites mine(@AuthenticationPrincipal Jwt jwt) {
        return favorites.of(userId(jwt));
    }

    /** Reemplaza la lista entera; vacia la borra. */
    @PutMapping("/api/v1/me/favorites")
    public Favorites replace(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody FavoritesBody body) {
        return favorites.replace(userId(jwt), body.gameIds());
    }

    @GetMapping("/api/v1/games/suggestions")
    public List<GameCard> suggestions() {
        return favorites.suggestions();
    }

    @GetMapping("/api/v1/games/search")
    public List<GameCard> search(@RequestParam("q") String q) {
        return favorites.search(q);
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
