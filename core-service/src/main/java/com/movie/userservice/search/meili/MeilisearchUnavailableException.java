package com.movie.userservice.search.meili;

public class MeilisearchUnavailableException extends RuntimeException {
    public MeilisearchUnavailableException(String message) {
        super(message);
    }

    public MeilisearchUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
