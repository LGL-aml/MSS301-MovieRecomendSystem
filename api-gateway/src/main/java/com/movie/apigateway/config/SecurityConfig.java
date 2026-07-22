package com.movie.apigateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.ReactiveAuthorizationManager;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authorization.AuthorizationContext;

import java.util.Collection;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

        @Bean
        public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
                http
                                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                                .authorizeExchange(exchanges -> exchanges
                                                .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                                                // Public IAM / Identity auth endpoints
                                                .pathMatchers(HttpMethod.POST,
                                                                "/api/iam/auth/login",
                                                                "/api/iam/auth/register",
                                                                "/api/iam/auth/refresh-token",
                                                                "/api/iam/auth/validate-token",
                                                                "/api/identity/register",
                                                                "/api/identity/forgot-password")
                                                .permitAll()
                                                .pathMatchers("/api/iam/auth/**").permitAll()
                                                // Actuator & Swagger docs & error
                                                .pathMatchers("/actuator/**", "/actuator/health", "/actuator/info", "/error").permitAll()
                                                .pathMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html",
                                                                "/webjars/**", "/*/v3/api-docs")
                                                .permitAll()
                                                .pathMatchers(HttpMethod.GET, "/api/stream/token").authenticated()
                                                .pathMatchers(HttpMethod.POST, "/api/stream/token").authenticated()
                                                // Public catalog & stream content
                                                .pathMatchers(HttpMethod.GET, "/api/movies/**", "/api/categories/**",
                                                                "/api/stream/watch.m3u8", "/api/stream/**",
                                                                "/api/subscriptions/plans")
                                                .permitAll()
                                                .pathMatchers(HttpMethod.GET, "/api/interactions/movies/*/comments")
                                                .permitAll()
                                                .pathMatchers("/api/subscriptions/payment-callback")
                                                .permitAll()
                                                // Stripe authenticates this machine-to-machine request with
                                                // Stripe-Signature; the core service verifies the raw payload.
                                                .pathMatchers(HttpMethod.POST,
                                                                "/api/subscriptions/payment-webhook/stripe")
                                                .permitAll()
                                                .pathMatchers(HttpMethod.GET,
                                                                "/api/recommendations/trending",
                                                                "/api/recommendations/similar")
                                                .permitAll()
                                                // Ads: serving + tracking are public (ad-free enforced in-service)
                                                .pathMatchers("/api/ads/**", "/api/banners/**").permitAll()
                                                // WebSocket handshake: JWT is validated by core-service
                                                // via the token query param (WS API cannot set headers)
                                                .pathMatchers("/ws/**").permitAll()
                                                // Admin restrictions
                                                .pathMatchers("/api/admin/**", "/api/identity/admin/**", "/api/users/admin/**",
                                                                "/api/recommendations/ops/**")
                                                .access(adminRequired())
                                                // Everything else requires authentication
                                                .anyExchange().authenticated())
                                .oauth2ResourceServer(oauth2 -> oauth2
                                                .jwt(org.springframework.security.config.Customizer.withDefaults()));
                return http.build();
        }

    private ReactiveAuthorizationManager<AuthorizationContext> adminRequired() {
        return (authentication, context) -> authentication
                .map(auth -> new AuthorizationDecision(hasAdminRole(auth)))
                .defaultIfEmpty(new AuthorizationDecision(false));
    }

    static boolean hasAdminRole(Authentication auth) {
        if (!(auth instanceof JwtAuthenticationToken jwtAuth)) {
            return false;
        }
        Jwt jwt = jwtAuth.getToken();

        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null) {
            Object roles = realmAccess.get("roles");
            if (roles instanceof Collection<?> coll && coll.contains("ADMIN")) {
                return true;
            }
        }

        Object flatRoles = jwt.getClaim("roles");
        if (flatRoles instanceof Collection<?> coll && coll.contains("ADMIN")) {
            return true;
        }

        return false;
    }
}
