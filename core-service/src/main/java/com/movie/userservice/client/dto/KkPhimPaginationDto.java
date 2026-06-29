package com.movie.userservice.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class KkPhimPaginationDto {
    private int totalItems;
    private int totalItemsPerPage;
    private int currentPage;
    private int totalPages;
}
