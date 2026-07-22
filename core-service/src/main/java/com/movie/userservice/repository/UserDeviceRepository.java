package com.movie.userservice.repository;

import com.movie.userservice.entity.UserDevice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserDeviceRepository extends JpaRepository<UserDevice, UUID> {

    Optional<UserDevice> findByAccountIdAndDeviceId(UUID accountId, String deviceId);

    List<UserDevice> findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(UUID accountId);

    List<UserDevice> findAllByAccountIdOrderByLastActiveAtDesc(UUID accountId);

    long countByAccountIdAndRevokedFalse(UUID accountId);
}
