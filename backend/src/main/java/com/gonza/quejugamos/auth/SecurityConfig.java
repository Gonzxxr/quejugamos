package com.gonza.quejugamos.auth;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

/** Seguridad de la API: sin sesiones de servidor, todo exige un JWT salvo el login y la salud. */
@Configuration
@EnableWebSecurity
@Profile("web")
public class SecurityConfig {

    private static final int MIN_SECRET_BYTES = 32;

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Sin cookies de sesion no hay CSRF que prevenir: el token va en el header Authorization.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        // La pagina del link de invitacion (D-27): se abre desde el navegador, sin sesion.
                        .requestMatchers("/unirme/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()));
        return http.build();
    }

    @Bean
    SecretKey jwtSigningKey(AuthProperties properties) {
        byte[] bytes = properties.jwtSecret() == null ? new byte[0] : properties.jwtSecret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET falta o es demasiado corto: necesita al menos " + MIN_SECRET_BYTES + " caracteres");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSigningKey, JdbcClient jdbc) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(TokenService.ISSUER), accountExists(jdbc)));
        return decoder;
    }

    /**
     * El token de acceso vale 15 minutos aunque la cuenta se haya borrado (D-46): sin esto, otra PC con la sesion
     * abierta recibiria errores raros en vez de "sesion vencida". Es una busqueda por clave primaria por pedido.
     */
    private static OAuth2TokenValidator<Jwt> accountExists(JdbcClient jdbc) {
        var gone = OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "La cuenta ya no existe", null));
        return token -> {
            String subject = token.getSubject();
            if (subject == null || !subject.matches("\\d{1,18}")) {
                return gone;
            }
            return jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_user WHERE id = :u)").param("u", Long.parseLong(subject))
                    .query(Boolean.class).single() ? OAuth2TokenValidatorResult.success() : gone;
        };
    }
}
