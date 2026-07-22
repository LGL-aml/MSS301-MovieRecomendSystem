package com.movie.userservice.service;

import com.movie.userservice.dto.response.CloudinarySignatureResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CloudinaryMediaServiceTest {

    private CloudinaryMediaService service;

    @BeforeEach
    void setUp() {
        service = new CloudinaryMediaService();
        ReflectionTestUtils.setField(service, "cloudName", "movie-cloud");
        ReflectionTestUtils.setField(service, "apiKey", "public-key");
        ReflectionTestUtils.setField(service, "apiSecret", "server-only-secret");
        ReflectionTestUtils.setField(service, "folderPrefix", "lauphim/catalog");
    }

    @Test
    void createsShortLivedSignedVideoUploadWithoutReturningSecret() {
        CloudinarySignatureResponse response = service.createUploadSignature("EPISODE");

        assertEquals("movie-cloud", response.cloudName());
        assertEquals("public-key", response.apiKey());
        assertEquals("lauphim/catalog/episodes", response.folder());
        assertEquals("https://api.cloudinary.com/v1_1/movie-cloud/video/upload", response.uploadUrl());
        assertEquals("authenticated", response.deliveryType());
        assertEquals("sp_full_hd/f_m3u8", response.eagerTransformation());
        assertTrue(response.eagerAsync());
        assertEquals("EPISODE", response.purpose());
        assertTrue(response.allowedFormats().contains("mkv"));
        assertTrue(response.signature().matches("[0-9a-f]{40}"));
        assertEquals(sha1("eager=sp_full_hd/f_m3u8&eager_async=true&folder=lauphim/catalog/episodes&timestamp="
                + response.timestamp() + "&type=authenticatedserver-only-secret"), response.signature());
        assertFalse(response.toString().contains("server-only-secret"));
    }

    @Test
    void rejectsUnsupportedResourceTypes() {
        assertThrows(IllegalArgumentException.class, () -> service.createUploadSignature("raw"));
    }

    @Test
    void separatesPublicTrailerAndArtworkFolders() {
        CloudinarySignatureResponse trailer = service.createUploadSignature("TRAILER");
        CloudinarySignatureResponse poster = service.createUploadSignature("POSTER");

        assertEquals("lauphim/catalog/trailers", trailer.folder());
        assertEquals("video", trailer.resourceType());
        assertEquals(900L, trailer.maxDurationSeconds());
        assertEquals("lauphim/catalog/artwork/posters", poster.folder());
        assertEquals("image", poster.resourceType());
        assertEquals("upload", poster.deliveryType());
        assertFalse(trailer.eagerAsync());
        assertFalse(poster.eagerAsync());
    }

    @Test
    void signsOnlyAuthenticatedEpisodeAssetsInsideManagedFolder() {
        String publicId = "lauphim/catalog/episodes/episode_01";
        long version = 1784721600L;
        String responseSignature = sha1("public_id=" + publicId + "&version=" + version + "server-only-secret");

        service.verifyUploadResponse(publicId, version, responseSignature);
        String deliveryUrl = service.createSignedEpisodeHlsUrl(publicId, version, 720);

        assertTrue(deliveryUrl.startsWith("https://res.cloudinary.com/movie-cloud/video/authenticated/s--"));
        assertTrue(deliveryUrl.endsWith("/sp_hd/f_m3u8/v" + version + "/" + publicId + ".m3u8"));
        assertThrows(IllegalArgumentException.class,
                () -> service.createSignedEpisodeHlsUrl("other/folder/video", version, 720));
        assertThrows(IllegalArgumentException.class,
                () -> service.verifyUploadResponse(publicId, version, "forged"));
    }

    @Test
    void rejectsUnsupportedEpisodeDeliveryHeight() {
        assertThrows(IllegalArgumentException.class,
                () -> service.createUploadSignature("EPISODE", 1440));
    }

    @Test
    void signsHlsDeliveryPathWithoutVersionForCloudinaryAuthenticatedAssets() {
        String firstUrl = service.createSignedEpisodeHlsUrl(
                "lauphim/catalog/episodes/yuqdxgysch7haxnonmok",
                1784728338L,
                1080
        );
        String secondUrl = service.createSignedEpisodeHlsUrl(
                "lauphim/catalog/episodes/yuqdxgysch7haxnonmok",
                1784728339L,
                1080
        );

        assertEquals(extractSignature(firstUrl), extractSignature(secondUrl));
        assertTrue(firstUrl.contains("/sp_full_hd/f_m3u8/v1784728338/"));
        assertTrue(secondUrl.contains("/sp_full_hd/f_m3u8/v1784728339/"));
    }

    private String sha1(String value) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-1");
            return java.util.HexFormat.of().formatHex(
                    digest.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private String extractSignature(String deliveryUrl) {
        int start = deliveryUrl.indexOf("/s--") + 4;
        int end = deliveryUrl.indexOf("--/", start);
        return deliveryUrl.substring(start, end);
    }
}
