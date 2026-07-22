package com.movie.userservice.service;

import com.movie.userservice.dto.response.CloudinarySignatureResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

@Service
public class CloudinaryMediaService {

    @Value("${app.media.cloudinary.cloud-name:}")
    private String cloudName;

    @Value("${app.media.cloudinary.api-key:}")
    private String apiKey;

    @Value("${app.media.cloudinary.api-secret:}")
    private String apiSecret;

    @Value("${app.media.cloudinary.folder-prefix:lauphim/catalog}")
    private String folderPrefix;

    private static final long MEBIBYTE = 1024L * 1024L;

    public CloudinarySignatureResponse createUploadSignature(String requestedPurpose) {
        return createUploadSignature(requestedPurpose, null);
    }

    public CloudinarySignatureResponse createUploadSignature(String requestedPurpose, Integer requestedMaxHeight) {
        ensureConfigured();
        MediaPolicy policy = resolvePolicy(requestedPurpose, requestedMaxHeight);

        long timestamp = Instant.now().getEpochSecond();
        String folder = normalizeFolder(folderPrefix) + "/" + policy.folder();
        List<String> signedParameters = new ArrayList<>();
        if (policy.eagerTransformation() != null) {
            signedParameters.add("eager=" + policy.eagerTransformation());
        }
        if (policy.eagerAsync()) {
            signedParameters.add("eager_async=true");
        }
        signedParameters.add("folder=" + folder);
        signedParameters.add("timestamp=" + timestamp);
        if (!policy.deliveryType().equals("upload")) {
            signedParameters.add("type=" + policy.deliveryType());
        }
        signedParameters.sort(String::compareTo);
        String signature = sha1(String.join("&", signedParameters) + apiSecret);
        String uploadUrl = "https://api.cloudinary.com/v1_1/" + cloudName + "/"
                + policy.resourceType() + "/upload";
        return new CloudinarySignatureResponse(
                cloudName, apiKey, timestamp, signature, folder, policy.resourceType(), policy.deliveryType(),
                uploadUrl, policy.eagerTransformation(), policy.eagerAsync(),
                policy.purpose(), policy.maxBytes(), policy.maxDurationSeconds(), policy.allowedFormats()
        );
    }

    public String createSignedEpisodeHlsUrl(String publicId, Long version, Integer maxHeight) {
        ensureConfigured();
        String episodeFolder = normalizeFolder(folderPrefix) + "/episodes/";
        if (isBlank(publicId) || !publicId.startsWith(episodeFolder)
                || !publicId.matches("[A-Za-z0-9/_-]+")) {
            throw new IllegalArgumentException("Cloudinary episode public ID is invalid");
        }
        if (version == null || version < 1) {
            throw new IllegalArgumentException("Cloudinary episode version is invalid");
        }

        String transformation = hlsTransformation(maxHeight);
        String deliveryPath = transformation + "/v" + version + "/" + publicId + ".m3u8";
        String signaturePath = transformation + "/" + publicId + ".m3u8";
        String signature = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(sha1Bytes(signaturePath + apiSecret))
                .substring(0, 8);
        return "https://res.cloudinary.com/" + cloudName + "/video/authenticated/s--"
                + signature + "--/" + deliveryPath;
    }

    public void verifyUploadResponse(String publicId, Long version, String responseSignature) {
        if (isBlank(publicId) || version == null || version < 1 || isBlank(responseSignature)) {
            throw new IllegalArgumentException("Cloudinary upload response is incomplete");
        }
        String expected = sha1("public_id=" + publicId + "&version=" + version + apiSecret);
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                responseSignature.trim().getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Cloudinary upload response signature is invalid");
        }
    }

    private MediaPolicy resolvePolicy(String requestedPurpose, Integer requestedMaxHeight) {
        if (isBlank(requestedPurpose)) {
            throw new IllegalArgumentException("Media purpose is required");
        }

        String purpose = requestedPurpose.trim().toUpperCase(Locale.ROOT);
        // Backward compatibility for clients deployed before purpose-based upload policies.
        if (purpose.equals("IMAGE")) purpose = "POSTER";
        if (purpose.equals("VIDEO")) purpose = "EPISODE";

        return switch (purpose) {
            case "POSTER" -> new MediaPolicy("POSTER", "image", "upload", "artwork/posters", null, false,
                    10 * MEBIBYTE, null, List.of("jpg", "jpeg", "png", "webp"));
            case "BACKDROP" -> new MediaPolicy("BACKDROP", "image", "upload", "artwork/backdrops", null, false,
                    15 * MEBIBYTE, null, List.of("jpg", "jpeg", "png", "webp"));
            case "TRAILER" -> new MediaPolicy("TRAILER", "video", "upload", "trailers", null, false,
                    500 * MEBIBYTE, 15 * 60L, List.of("mp4", "mov", "webm"));
            case "EPISODE" -> new MediaPolicy("EPISODE", "video", "authenticated", "episodes",
                    hlsTransformation(requestedMaxHeight), true, 5L * 1024L * MEBIBYTE,
                    null, List.of("mp4", "mov", "mkv", "webm"));
            default -> throw new IllegalArgumentException(
                    "Media purpose must be POSTER, BACKDROP, TRAILER or EPISODE"
            );
        };
    }

    private String hlsTransformation(Integer requestedMaxHeight) {
        return hlsDeliveryTransformation(requestedMaxHeight) + "/f_m3u8";
    }

    private String hlsDeliveryTransformation(Integer requestedMaxHeight) {
        int height = requestedMaxHeight == null ? 1080 : requestedMaxHeight;
        return switch (height) {
            case 720 -> "sp_hd";
            case 1080 -> "sp_full_hd";
            case 2160 -> "sp_4k";
            default -> throw new IllegalArgumentException("Episode maxHeight must be 720, 1080 or 2160");
        };
    }

    private void ensureConfigured() {
        if (isBlank(cloudName) || isBlank(apiKey) || isBlank(apiSecret)) {
            throw new IllegalArgumentException("Cloudinary chưa được cấu hình trên Core Service");
        }
    }

    private String normalizeFolder(String value) {
        String normalized = value == null ? "lauphim/catalog" : value.trim();
        normalized = normalized.replaceAll("^/+|/+$", "");
        return normalized.isBlank() ? "lauphim/catalog" : normalized;
    }

    private String sha1(String value) {
        return HexFormat.of().formatHex(sha1Bytes(value));
    }

    private byte[] sha1Bytes(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            return digest.digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is unavailable", e);
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private record MediaPolicy(
            String purpose,
            String resourceType,
            String deliveryType,
            String folder,
            String eagerTransformation,
            boolean eagerAsync,
            long maxBytes,
            Long maxDurationSeconds,
            List<String> allowedFormats
    ) {
    }
}
