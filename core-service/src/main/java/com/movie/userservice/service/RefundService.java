package com.movie.userservice.service;

import com.movie.userservice.dto.request.RefundDecisionRequest;
import com.movie.userservice.dto.request.RefundRequestCreateRequest;
import com.movie.userservice.dto.response.RefundRequestResponse;
import com.movie.userservice.enums.RefundStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface RefundService {

    RefundRequestResponse create(UUID userId, RefundRequestCreateRequest request);

    List<RefundRequestResponse> listMine(UUID userId);

    Page<RefundRequestResponse> listForAdmin(RefundStatus status, LocalDate from, LocalDate to, Pageable pageable);

    RefundRequestResponse approve(UUID refundId, UUID adminId, RefundDecisionRequest request);

    RefundRequestResponse reject(UUID refundId, UUID adminId, RefundDecisionRequest request);

    /** Workbook bytes (.xlsx) of refund requests matching the same filters as the admin list. */
    byte[] exportXlsx(RefundStatus status, LocalDate from, LocalDate to);
}
