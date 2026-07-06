package com.movie.apigateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

        @Bean
        public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
                http
                                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                                .authorizeExchange(exchanges -> exchanges
                                                // Public auth endpoints (login, register, refresh)
                                                .pathMatchers(HttpMethod.POST,
                                                                "/api/iam/auth/login",
                                                                "/api/iam/auth/register",
                                                                "/api/iam/auth/refresh-token",
                                                                "/api/iam/auth/validate-token")
                                                .permitAll()
                                                // Keycloak OIDC passthrough (certs, userinfo, token)
                                                .pathMatchers("/api/iam/auth/**").permitAll()
                                                // Actuator & docs — public
                                                .pathMatchers("/actuator/**").permitAll()
                                                .pathMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html",
                                                                "/webjars/**", "/*/v3/api-docs")
                                                .permitAll()
                                                // Public content
                                                .pathMatchers(HttpMethod.GET, "/api/movies/**", "/api/categories/**",
                                                                "/api/stream/**")
                                                .permitAll()
                                                .pathMatchers(HttpMethod.GET,
                                                                "/api/recommendations/trending",
                                                                "/api/recommendations/similar")
                                                .permitAll()
                                                // Everything else requires a valid Keycloak JWT
                                                .anyExchange().authenticated())
                                .oauth2ResourceServer(oauth2 -> oauth2
                                                .jwt(org.springframework.security.config.Customizer.withDefaults()));
                return http.build();
        }
}
