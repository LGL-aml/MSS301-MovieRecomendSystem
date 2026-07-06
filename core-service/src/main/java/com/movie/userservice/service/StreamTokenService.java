package com.movie.userservice.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Service
public class StreamTokenService {

    // Ideally, this should be in application.yml.
    @Value("${jwt.secret:404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970}")
    private String jwtSecret;

    // 10 minutes in milliseconds
    private static final long EXPIRATION_TIME = 10 * 60 * 1000;

    private SecretKey getSigningKey() {
        byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateToken(String movieId, String episodeId) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + EXPIRATION_TIME);

        return Jwts.builder()
                .setSubject("stream-access")
                .claim("movieId", movieId)
                .claim("episodeId", episodeId)
                .setIssuedAt(now)
                .setExpiration(expiryDate)
                .signWith(getSigningKey())
                .compact();
    }

    public boolean validateToken(String token, String movieId, String episodeId) {
        try {
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(getSigningKey())
                    .build()
                    .parseClaimsJws(token)
                    .getBody();

            String tokenMovieId = claims.get("movieId", String.class);
            String tokenEpisodeId = claims.get("episodeId", String.class);

            return movieId.equals(tokenMovieId) && episodeId.equals(tokenEpisodeId);
        } catch (Exception ex) {
            // Token expired, tampered, or invalid
            return false;
        }
    }
}
