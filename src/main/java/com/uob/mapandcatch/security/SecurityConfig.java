package com.uob.mapandcatch.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.uob.mapandcatch.config.CorsProperties;
import com.uob.mapandcatch.config.RateLimitProperties;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.service.SessionService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.crypto.spec.SecretKeySpec;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, RateLimitProperties limits, ObjectMapper json, BearerTokenResolver bearerTokens) throws Exception {
        return http.cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.POST, "/auth/register", "/auth/login", "/auth/logout").permitAll()
                        .requestMatchers(HttpMethod.GET, "/health").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.bearerTokenResolver(bearerTokens).jwt(Customizer.withDefaults()))
                .addFilterAfter(new RateLimitFilter(limits, json), BearerTokenAuthenticationFilter.class)
                .build();
    }

    /**
     * The token comes from the Authorization header, or else from the cookie. The sign in and sign out calls ignore the
     * cookie, so an old cookie never blocks signing in again.
     */
    @Bean
    BearerTokenResolver bearerTokenResolver(SessionCookie cookie) {
        DefaultBearerTokenResolver header = new DefaultBearerTokenResolver();

        return request -> {
            String fromHeader = header.resolve(request);

            if (fromHeader != null || request.getRequestURI().startsWith("/auth/")) {
                return fromHeader;
            }

            return cookie.read(request);
        };
    }

    @Bean
    SecretKeySpec jwtKey(@Value("${mapandcatch.jwt.secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);

        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET must contain at least 32 bytes");
        }

        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKeySpec key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKeySpec key, PlayerRepository players, SessionService sessions) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer("map-and-catch"),
                currentSession(players, sessions)));
        return decoder;
    }

    /**
     * A token stops working after a password change, because its version no longer matches the player's,
     * and after its session is signed out.
     */
    private OAuth2TokenValidator<Jwt> currentSession(PlayerRepository players, SessionService sessions) {
        return jwt -> {
            Number version = jwt.getClaim("ver");
            int tokenVersion = version == null ? 0 : version.intValue();

            try {
                long playerId = Long.parseLong(jwt.getSubject());
                boolean current = players.findById(playerId)
                        .map(player -> player.getTokenVersion() == tokenVersion)
                        .orElse(false);

                // The token also needs a session that was not signed out.
                current = current && sessions.isActive(jwt.getId(), playerId);

                if (current) {
                    return OAuth2TokenValidatorResult.success();
                }
            }
            catch (NumberFormatException error) {
                // A subject that is not a player id is never valid.
            }

            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Session is no longer valid", null));
        };
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(CorsProperties cors) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(cors.allowedOrigins());
        config.setAllowCredentials(true);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Demo-IP"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
