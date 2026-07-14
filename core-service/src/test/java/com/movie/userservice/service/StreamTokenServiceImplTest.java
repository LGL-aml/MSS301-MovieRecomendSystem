package com.movie.userservice.service;

import com.movie.userservice.dto.request.StreamTokenRequest;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.repository.EpisodeRepository;
import com.movie.userservice.service.impl.StreamTokenServiceImpl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class StreamTokenServiceImplTest {

    @Test
    void rejectsDirectM3u8UrlWithoutEpisodeIdentity() {
        StreamTokenServiceImpl service = new StreamTokenServiceImpl(mock(EpisodeRepository.class));
        StreamTokenRequest request = StreamTokenRequest.builder()
                .m3u8Url("https://untrusted.example/video.m3u8")
                .build();

        assertThrows(AppException.class, () -> service.generateToken(request));
    }
}
