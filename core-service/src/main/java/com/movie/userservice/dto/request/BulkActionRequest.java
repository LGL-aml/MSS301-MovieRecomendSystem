package com.movie.userservice.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
public class BulkActionRequest {

    @NotEmpty(message = "Movie IDs cannot be empty")
    private List<String> movieIds;

    @NotNull(message = "Action cannot be null")
    private BulkAction action;

    public enum BulkAction {
        SHOW,
        HIDE,
        FEATURE,
        UNFEATURE,
        MARK_HOT,
        REMOVE_HOT,
        SYNC
    }
}
