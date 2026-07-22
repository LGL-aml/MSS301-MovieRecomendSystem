package com.movie.apigateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Component
public class AuthenticationHeadersFilter implements GlobalFilter, Ordered {

    private static final List<String> STRIP_HEADERS = List.of(
            "X-User-Id",
            "X-User-Email",
            "X-User-Name",
            "X-User-Roles",
            "X-Authenticated-User-Id"
    );

    @Value("${RECOMMENDER_API_TOKEN:}")
    private String recommenderApiToken;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest strippedRequest = stripSpoofedHeaders(exchange.getRequest());

        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(Authentication::isAuthenticated)
                .map(auth -> {
                    if (auth instanceof JwtAuthenticationToken jwtAuth) {
                        Jwt jwt = jwtAuth.getToken();

                        String userId = jwt.getSubject();
                        String email = jwt.getClaimAsString("email");
                        String name = jwt.getClaimAsString("name");
                        if (name == null) {
                            name = jwt.getClaimAsString("preferred_username");
                        }

                        List<String> rolesList = extractRoles(jwt);
                        String roles = String.join(",", rolesList);

                        ServerHttpRequest.Builder requestBuilder = strippedRequest.mutate();
                        if (userId != null) {
                            requestBuilder.header("X-User-Id", userId);
                        }
                        if (email != null) {
                            requestBuilder.header("X-User-Email", email);
                        }
                        if (name != null) {
                            requestBuilder.header("X-User-Name", name);
                        }
                        requestBuilder.header("X-User-Roles", roles);
                        secureRecommendationRequest(requestBuilder, strippedRequest, userId);

                        return exchange.mutate().request(requestBuilder.build()).build();
                    }
                    return exchange.mutate().request(strippedRequest).build();
                })
                .defaultIfEmpty(exchange.mutate().request(
                        secureRecommendationRequest(strippedRequest.mutate(), strippedRequest, null).build()).build())
                .flatMap(chain::filter);
    }

    private ServerHttpRequest.Builder secureRecommendationRequest(
            ServerHttpRequest.Builder builder, ServerHttpRequest original, String userId) {
        if (!original.getURI().getPath().startsWith("/api/recommendations/")) {
            return builder;
        }
        if (recommenderApiToken != null && !recommenderApiToken.isBlank()) {
            builder.headers(headers -> headers.setBearerAuth(recommenderApiToken));
        }
        if (userId != null) {
            builder.header("X-Authenticated-User-Id", userId);
        }
        return builder;
    }

    private ServerHttpRequest stripSpoofedHeaders(ServerHttpRequest request) {
        ServerHttpRequest.Builder builder = request.mutate();
        STRIP_HEADERS.forEach(header -> builder.headers(httpHeaders -> httpHeaders.remove(header)));
        return builder.build();
    }

    private List<String> extractRoles(Jwt jwt) {
        List<String> rolesList = new ArrayList<>();

        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null && realmAccess.containsKey("roles")) {
            Object rolesObj = realmAccess.get("roles");
            if (rolesObj instanceof Collection<?> coll) {
                coll.stream().map(Object::toString).forEach(rolesList::add);
            }
        }

        Object flatRoles = jwt.getClaim("roles");
        if (flatRoles instanceof Collection<?> coll) {
            coll.stream().map(Object::toString).forEach(role -> {
                if (!rolesList.contains(role)) {
                    rolesList.add(role);
                }
            });
        }

        return rolesList;
    }

    @Override
    public int getOrder() {
        return 0;
    }
}
