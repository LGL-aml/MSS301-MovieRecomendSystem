package com.movie.userservice.mapper;

import com.movie.userservice.dto.response.WatchlistResponse;
import com.movie.userservice.entity.Watchlist;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface WatchlistMapper {

    @Mapping(target = "movieId", expression = "java(watchlist.getMovie().getId())")
    @Mapping(target = "slug", expression = "java(watchlist.getMovie().getSlug())")
    @Mapping(target = "name", expression = "java(watchlist.getMovie().getName())")
    @Mapping(target = "originName", expression = "java(watchlist.getMovie().getOriginName())")
    @Mapping(target = "posterUrl", expression = "java(watchlist.getMovie().getDisplayPoster())")
    @Mapping(target = "thumbUrl", expression = "java(watchlist.getMovie().getThumbUrl())")
    @Mapping(target = "year", expression = "java(watchlist.getMovie().getReleaseYear())")
    @Mapping(target = "quality", expression = "java(watchlist.getMovie().getQuality())")
    WatchlistResponse toResponse(Watchlist watchlist);
}
