package com.movie.userservice.service;

import com.movie.userservice.dto.request.ReviewAppealRequest;
import com.movie.userservice.dto.request.SubmitAppealRequest;
import com.movie.userservice.dto.response.AppealResponse;
import com.movie.userservice.enums.AppealStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface AppealService {

    /** Khiếu nại gần nhất của user hiện tại (null nếu chưa có). */
    AppealResponse getMyLatestAppeal();

    /** User bị khoá gửi khiếu nại. */
    AppealResponse submitAppeal(SubmitAppealRequest request);

    /** Admin: danh sách khiếu nại (lọc theo trạng thái nếu có). */
    Page<AppealResponse> listAppeals(AppealStatus status, Pageable pageable);

    /** Admin duyệt: mở khoá tài khoản. */
    AppealResponse approve(UUID appealId, ReviewAppealRequest request);

    /** Admin từ chối: vô hiệu hoá tài khoản, không cho khiếu nại nữa. */
    AppealResponse reject(UUID appealId, ReviewAppealRequest request);

    long pendingCount();
}
