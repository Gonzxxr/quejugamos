package com.gonza.quejugamos.auth;

import com.gonza.quejugamos.common.AuthException;
import com.gonza.quejugamos.common.BadRequestException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@Profile("web")
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final SteamOpenIdVerifier verifier;
    private final RedirectUriPolicy redirectPolicy;
    private final AuthService authService;
    private final AuthCodeStore codes;
    private final TokenService tokens;

    public AuthController(
            SteamOpenIdVerifier verifier,
            RedirectUriPolicy redirectPolicy,
            AuthService authService,
            AuthCodeStore codes,
            TokenService tokens) {
        this.verifier = verifier;
        this.redirectPolicy = redirectPolicy;
        this.authService = authService;
        this.codes = codes;
        this.tokens = tokens;
    }

    /** La app abre esta URL en el navegador del sistema; redirige a Steam. */
    @GetMapping("/steam/login")
    public ResponseEntity<Void> login(
            @RequestParam String state, @RequestParam("redirect_uri") String redirectUri) {
        validate(state, redirectUri);
        return ResponseEntity.status(HttpStatus.FOUND).location(verifier.loginUrl(state, redirectUri)).build();
    }

    /** Steam vuelve aca. Se verifica la identidad y se devuelve al usuario a la app con un codigo de un solo uso. */
    @GetMapping("/steam/callback")
    public ResponseEntity<Void> callback(@RequestParam Map<String, String> params) {
        String state = params.get("state");
        String redirectUri = params.get("redirect_uri");
        // Si el destino no es confiable no se redirige a ningun lado: seria un open redirect.
        validate(state, redirectUri);
        try {
            String steamId = verifier.verify(params, state, redirectUri);
            long userId = authService.loginWithSteam(steamId);
            return redirect(redirectUri, "code", codes.issue(userId, state), state);
        } catch (AuthException e) {
            return redirect(redirectUri, "error", "login_failed", state);
        }
    }

    /** La app canjea el codigo (y prueba que es quien inicio el login con el state) por los tokens. */
    @PostMapping("/token")
    public TokenResponse token(@Valid @RequestBody TokenRequest request) {
        long userId = codes.redeem(request.code(), request.state());
        return tokens.issue(userId);
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return tokens.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
        tokens.logout(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    private void validate(String state, String redirectUri) {
        if (!RedirectUriPolicy.isValidState(state)) {
            throw new BadRequestException("state invalido");
        }
        if (!redirectPolicy.isAllowed(redirectUri)) {
            throw new BadRequestException("redirect_uri no permitido");
        }
    }

    private static ResponseEntity<Void> redirect(String redirectUri, String key, String value, String state) {
        URI target = UriComponentsBuilder.fromUriString(redirectUri)
                .queryParam(key, value)
                .queryParam("state", state)
                .build()
                .toUri();
        return ResponseEntity.status(HttpStatus.FOUND).location(target).build();
    }

    public record TokenRequest(@NotBlank String code, @NotBlank String state) {
    }

    public record RefreshRequest(@NotBlank String refreshToken) {
    }
}
