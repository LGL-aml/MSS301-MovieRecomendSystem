package com.movie.userservice.mapper;

import com.movie.userservice.dto.request.CreateUserProfileRequest;
import com.movie.userservice.dto.request.UpdateUserProfileRequest;
import com.movie.userservice.dto.response.UserProfileResponse;
import com.movie.userservice.entity.UserProfile;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;

@Mapper(componentModel = "spring")
public interface UserProfileMapper {

    UserProfile toEntity(CreateUserProfileRequest request);

    UserProfileResponse toResponse(UserProfile entity);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    void updateEntityFromRequest(UpdateUserProfileRequest request, @MappingTarget UserProfile entity);
}
