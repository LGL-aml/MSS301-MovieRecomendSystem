package com.movie.userservice.service;

import com.movie.userservice.dto.response.AdminDeviceActionResponse;
import com.movie.userservice.dto.response.AdminDeviceListResponse;
import com.movie.userservice.dto.response.AdminDeviceSummaryResponse;

import java.util.List;
import java.util.UUID;

public interface AdminDeviceService {

    AdminDeviceListResponse list(UUID accountId);

    List<AdminDeviceSummaryResponse> summaries(List<UUID> accountIds);

    AdminDeviceActionResponse revoke(UUID accountId, UUID deviceRecordId, String reason);

    AdminDeviceActionResponse revokeAll(UUID accountId, String reason);
}
