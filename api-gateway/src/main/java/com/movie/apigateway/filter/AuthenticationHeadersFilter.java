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
            "X-User-Roles"
    );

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

                        return exchange.mutate().request(requestBuilder.build()).build();
                    }
                    return exchange.mutate().request(strippedRequest).build();
                })
                .defaultIfEmpty(exchange.mutate().request(strippedRequest).build())
                .flatMap(chain::filter);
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
