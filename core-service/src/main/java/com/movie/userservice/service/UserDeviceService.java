package com.movie.userservice.service;

import com.movie.userservice.dto.request.DeviceRegisterRequest;
import com.movie.userservice.dto.response.DeviceListResponse;
import com.movie.userservice.dto.response.UserDeviceResponse;

import java.util.UUID;


public interface UserDeviceService {

    UserDeviceResponse register(DeviceRegisterRequest request, String userAgent, String ipAddress);

    UserDeviceResponse replaceOldest(DeviceRegisterRequest request, String userAgent, String ipAddress);

    boolean touch(String deviceId);

    void assertActiveDevice(String deviceId);

    DeviceListResponse list(String currentDeviceId);

    void revoke(UUID id);

    long revokeOthers(String currentDeviceId);

    void unregister(String deviceId);

    int resolveMaxDevices(UUID accountId);

    String resolvePlanTier(UUID accountId);
}
