package com.movie.userservice.service;

import com.movie.userservice.dto.request.ReviewAppealRequest;
import com.movie.userservice.dto.request.SubmitAppealRequest;
import com.movie.userservice.dto.response.AppealResponse;
import com.movie.userservice.enums.AppealStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface AppealService {

    AppealResponse getMyLatestAppeal();

    AppealResponse submitAppeal(SubmitAppealRequest request);

    Page<AppealResponse> listAppeals(AppealStatus status, Pageable pageable);

    AppealResponse approve(UUID appealId, ReviewAppealRequest request);

    AppealResponse reject(UUID appealId, ReviewAppealRequest request);

    long pendingCount();
}
