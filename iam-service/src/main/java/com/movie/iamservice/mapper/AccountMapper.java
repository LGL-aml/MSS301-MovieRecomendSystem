package com.movie.iamservice.mapper;

import com.movie.iamservice.dto.response.RegisterResponse;
import com.movie.iamservice.entity.Account;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AccountMapper {
    
    @Mapping(target = "accountId", source = "id")
    @Mapping(target = "fullName", ignore = true) // Set from request
    @Mapping(target = "generatedPassword", ignore = true)
    @Mapping(target = "roles", ignore = true)
    RegisterResponse toRegisterResponse(Account account);
}
