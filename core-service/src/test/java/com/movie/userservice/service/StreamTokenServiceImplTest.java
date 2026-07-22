package com.movie.userservice.service;

import com.movie.userservice.dto.request.StreamTokenRequest;
import com.movie.userservice.entity.Episode;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.repository.EpisodeRepository;
import com.movie.userservice.service.impl.StreamTokenServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StreamTokenServiceImplTest {

    @Test
    void rejectsDirectM3u8UrlWithoutEpisodeIdentity() {
        StreamTokenServiceImpl service = new StreamTokenServiceImpl(
                mock(EpisodeRepository.class),
                mock(CloudinaryMediaService.class)
        );
        StreamTokenRequest request = StreamTokenRequest.builder()
                .m3u8Url("https://untrusted.example/video.m3u8")
                .build();

        assertThrows(AppException.class, () -> service.generateToken(request));
    }

    @Test
    void regeneratesCloudinaryUrlFromProviderMetadata() {
        EpisodeRepository episodeRepository = mock(EpisodeRepository.class);
        CloudinaryMediaService cloudinaryMediaService = mock(CloudinaryMediaService.class);
        StreamTokenServiceImpl service = new StreamTokenServiceImpl(episodeRepository, cloudinaryMediaService);
        UUID episodeId = UUID.randomUUID();
        Episode episode = Episode.builder()
                .id(episodeId)
                .movieId(UUID.randomUUID())
                .sourceM3u8Link("https://res.cloudinary.com/movie-cloud/video/authenticated/s--old--/sp_full_hd/f_m3u8/v1/lauphim/catalog/episodes/demo.m3u8")
                .providerPublicId("lauphim/catalog/episodes/demo")
                .providerVersion(1784728338L)
                .deliveryMaxHeight(1080)
                .isActive(true)
                .build();

        when(episodeRepository.findById(episodeId)).thenReturn(Optional.of(episode));
        when(cloudinaryMediaService.createSignedEpisodeHlsUrl(
                "lauphim/catalog/episodes/demo", 1784728338L, 1080
        )).thenReturn("https://res.cloudinary.com/movie-cloud/video/authenticated/s--new--/sp_full_hd/f_m3u8/v1784728338/lauphim/catalog/episodes/demo.m3u8");

        service.generateToken(StreamTokenRequest.builder().episodeId(episodeId.toString()).build());

        verify(cloudinaryMediaService).createSignedEpisodeHlsUrl(
                "lauphim/catalog/episodes/demo", 1784728338L, 1080
        );
    }
}
