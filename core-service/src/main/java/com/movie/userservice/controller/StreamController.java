package com.movie.userservice.controller;

import com.movie.userservice.entity.Episode;
import com.movie.userservice.repository.EpisodeRepository;
import com.movie.userservice.service.StreamTokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.util.UUID;

@RestController
@RequestMapping("/api/stream")
@RequiredArgsConstructor
@Tag(name = "Stream Proxy", description = "Secure video streaming proxy endpoints")
@Slf4j
@CrossOrigin("*")
public class StreamController {

    private final StreamTokenService streamTokenService;
    private final EpisodeRepository episodeRepository;
    private final RestTemplate restTemplate = new RestTemplate();

    @GetMapping
    @Operation(summary = "Get m3u8 playlist securely")
    public ResponseEntity<String> getStream(
            @RequestParam String movieId,
            @RequestParam String episodeId,
            @RequestParam String token
    ) {
        // 1. Validate Token
        if (!streamTokenService.validateToken(token, movieId, episodeId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Invalid or expired stream token");
        }

        // 2. Fetch Episode
        Episode episode;
        try {
            episode = episodeRepository.findById(UUID.fromString(episodeId)).orElse(null);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Invalid UUID format");
        }

        if (episode == null || !episode.isActive()) {
            return ResponseEntity.notFound().build();
        }

        String sourceM3u8 = episode.getSourceM3u8Link();
        if (sourceM3u8 == null || sourceM3u8.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        // 3. Fetch original m3u8 content
        try {
            ResponseEntity<String> response = restTemplate.getForEntity(sourceM3u8, String.class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body("Could not fetch upstream video");
            }

            // 4. Rewrite relative URLs to absolute URLs
            String m3u8Content = response.getBody();
            String baseUrl = getBaseUrl(sourceM3u8);

            StringBuilder modifiedM3u8 = new StringBuilder();
            String[] lines = m3u8Content.split("\\r?\\n");
            
            for (String line : lines) {
                if (line.isEmpty()) {
                    continue;
                }
                // If it's a URI line (not a comment/tag and not already absolute)
                if (!line.startsWith("#") && !line.startsWith("http://") && !line.startsWith("https://")) {
                    modifiedM3u8.append(baseUrl).append(line).append("\n");
                } else {
                    modifiedM3u8.append(line).append("\n");
                }
            }

            return ResponseEntity.ok()
                    .header("Content-Type", "application/vnd.apple.mpegurl")
                    // Adding CORS headers if necessary, Spring usually handles it via config
                    .body(modifiedM3u8.toString());

        } catch (Exception e) {
            log.error("Error proxying m3u8", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Proxy error");
        }
    }

    private String getBaseUrl(String fullUrl) {
        int lastSlashIndex = fullUrl.lastIndexOf('/');
        if (lastSlashIndex != -1) {
            return fullUrl.substring(0, lastSlashIndex + 1);
        }
        return fullUrl;
    }
}
