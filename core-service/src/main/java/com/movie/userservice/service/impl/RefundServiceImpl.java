package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.RefundDecisionRequest;
import com.movie.userservice.dto.request.RefundRequestCreateRequest;
import com.movie.userservice.dto.response.RefundRequestResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.entity.RefundRequest;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.RefundStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.PaymentTransactionRepository;
import com.movie.userservice.repository.RefundRequestRepository;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.AuditService;
import com.movie.userservice.service.NotificationService;
import com.movie.userservice.service.RefundService;
import com.movie.userservice.util.StatusTransition;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class RefundServiceImpl implements RefundService {

    private static final DateTimeFormatter DT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int EXPORT_ROW_CAP = 10_000;

    private final RefundRequestRepository refundRequestRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final SubscriptionPlanRepository planRepository;
    private final UserSubscriptionRepository subscriptionRepository;
    private final UserProfileRepository userProfileRepository;
    private final NotificationService notificationService;
    private final AuditService auditService;

    /** How long after a successful payment the user may still request a refund. */
    @Value("${app.refund.window-days:7}")
    private long refundWindowDays;

    @Override
    @Transactional
    public RefundRequestResponse create(UUID userId, RefundRequestCreateRequest request) {
        PaymentTransaction tx = paymentTransactionRepository.findById(request.getPaymentTransactionId())
                .filter(candidate -> candidate.getUserId().equals(userId))
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));

        if (tx.getStatus() != PaymentStatus.SUCCESS) {
            throw new AppException(ErrorCode.REFUND_NOT_ELIGIBLE,
                    "Chỉ giao dịch thanh toán thành công mới có thể yêu cầu hoàn tiền");
        }
        LocalDateTime paidAt = tx.getPaidAt() != null ? tx.getPaidAt() : tx.getCreatedAt();
        if (paidAt == null || paidAt.isBefore(LocalDateTime.now().minusDays(refundWindowDays))) {
            throw new AppException(ErrorCode.REFUND_NOT_ELIGIBLE,
                    "Đã quá thời hạn " + refundWindowDays + " ngày để yêu cầu hoàn tiền cho giao dịch này");
        }
        if (refundRequestRepository.existsByPaymentTransactionId(tx.getId())) {
            throw new AppException(ErrorCode.REFUND_ALREADY_REQUESTED);
        }

        RefundRequest refund = RefundRequest.builder()
                .paymentTransactionId(tx.getId())
                .userId(userId)
                .amount(tx.getAmount())
                .currency(tx.getCurrency())
                .bankName(request.getBankName().trim())
                .bankAccountNumber(request.getBankAccountNumber().trim())
                .bankAccountHolder(request.getBankAccountHolder().trim())
                .reason(request.getReason().trim())
                .status(RefundStatus.PENDING)
                .build();
        refund = refundRequestRepository.save(refund);

        auditService.log(userId, "REFUND_REQUEST_CREATED", "RefundRequest",
                refund.getId().toString(), "order=" + tx.getOrderCode());
        notificationService.create(userId, NotificationType.PAYMENT,
                "Đã gửi yêu cầu hoàn tiền",
                "Yêu cầu hoàn tiền cho đơn " + tx.getOrderCode()
                        + " đã được ghi nhận và đang chờ quản trị viên duyệt.",
                "/tai-khoan?tab=billing");
        return toResponse(refund);
    }

    @Override
    public List<RefundRequestResponse> listMine(UUID userId) {
        return refundRequestRepository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public Page<RefundRequestResponse> listForAdmin(
            RefundStatus status, LocalDate from, LocalDate to, Pageable pageable) {
        return refundRequestRepository.findAll(filterSpec(status, from, to), pageable)
                .map(this::toResponse);
    }

    @Override
    @Transactional
    public RefundRequestResponse approve(UUID refundId, UUID adminId, RefundDecisionRequest request) {
        RefundRequest refund = refundRequestRepository.findById(refundId)
                .orElseThrow(() -> new AppException(ErrorCode.REFUND_NOT_FOUND));
        if (refund.getStatus() != RefundStatus.PENDING) {
            throw new AppException(ErrorCode.REFUND_ALREADY_REVIEWED);
        }
        StatusTransition.assertAllowed(refund.getStatus(), RefundStatus.APPROVED);

        // Settle the payment side: SUCCESS → REFUNDED, and terminate the linked subscription.
        PaymentTransaction tx = paymentTransactionRepository.findById(refund.getPaymentTransactionId())
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        StatusTransition.assertAllowed(tx.getStatus(), PaymentStatus.REFUNDED);
        tx.setStatus(PaymentStatus.REFUNDED);
        paymentTransactionRepository.save(tx);

        subscriptionRepository.findFirstByPaymentTransactionId(tx.getId()).ifPresent(sub -> {
            if (sub.getStatus() == SubscriptionStatus.ACTIVE || sub.getStatus() == SubscriptionStatus.PENDING) {
                StatusTransition.assertAllowed(sub.getStatus(), SubscriptionStatus.CANCELLED);
                sub.setStatus(SubscriptionStatus.CANCELLED);
                sub.setAutoRenew(false);
                sub.setEndDate(LocalDateTime.now());
                subscriptionRepository.save(sub);
            }
        });

        refund.setStatus(RefundStatus.APPROVED);
        refund.setAdminNote(normalize(request == null ? null : request.getAdminNote()));
        refund.setProcessedBy(adminId);
        refund.setProcessedAt(LocalDateTime.now());
        refund = refundRequestRepository.save(refund);

        auditService.log(adminId, "REFUND_REQUEST_APPROVED", "RefundRequest",
                refundId.toString(), "order=" + tx.getOrderCode());
        notificationService.create(refund.getUserId(), NotificationType.PAYMENT,
                "Yêu cầu hoàn tiền được duyệt",
                "Yêu cầu hoàn tiền cho đơn " + tx.getOrderCode()
                        + " đã được duyệt. Tiền sẽ được chuyển về tài khoản "
                        + refund.getBankAccountNumber() + " (" + refund.getBankName() + ").",
                "/tai-khoan?tab=billing");
        return toResponse(refund);
    }

    @Override
    @Transactional
    public RefundRequestResponse reject(UUID refundId, UUID adminId, RefundDecisionRequest request) {
        RefundRequest refund = refundRequestRepository.findById(refundId)
                .orElseThrow(() -> new AppException(ErrorCode.REFUND_NOT_FOUND));
        if (refund.getStatus() != RefundStatus.PENDING) {
            throw new AppException(ErrorCode.REFUND_ALREADY_REVIEWED);
        }
        StatusTransition.assertAllowed(refund.getStatus(), RefundStatus.REJECTED);

        String note = normalize(request == null ? null : request.getAdminNote());
        if (note == null) {
            throw new IllegalArgumentException("Vui lòng nhập lý do từ chối hoàn tiền");
        }

        refund.setStatus(RefundStatus.REJECTED);
        refund.setAdminNote(note);
        refund.setProcessedBy(adminId);
        refund.setProcessedAt(LocalDateTime.now());
        refund = refundRequestRepository.save(refund);

        auditService.log(adminId, "REFUND_REQUEST_REJECTED", "RefundRequest",
                refundId.toString(), note);
        notificationService.create(refund.getUserId(), NotificationType.PAYMENT,
                "Yêu cầu hoàn tiền bị từ chối",
                "Yêu cầu hoàn tiền của bạn đã bị từ chối. Lý do: " + note,
                "/tai-khoan?tab=billing");
        return toResponse(refund);
    }

    @Override
    public byte[] exportXlsx(RefundStatus status, LocalDate from, LocalDate to) {
        List<RefundRequest> rows = refundRequestRepository.findAll(
                        filterSpec(status, from, to),
                        PageRequest.of(0, EXPORT_ROW_CAP, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Refunds");
            String[] headers = {
                    "STT", "Ngày yêu cầu", "Email", "Họ tên", "Gói", "Mã đơn hàng",
                    "Số tiền", "Tiền tệ", "Ngân hàng", "Số tài khoản", "Chủ tài khoản",
                    "Lý do", "Trạng thái", "Ghi chú admin", "Ngày xử lý"
            };

            CellStyle headerStyle = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            headerStyle.setFont(bold);

            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            int rowIndex = 1;
            for (RefundRequest refund : rows) {
                RefundRequestResponse dto = toResponse(refund);
                Row row = sheet.createRow(rowIndex);
                int col = 0;
                row.createCell(col++).setCellValue(rowIndex);
                row.createCell(col++).setCellValue(nz(dto.getCreatedAt()));
                row.createCell(col++).setCellValue(nz(dto.getUserEmail()));
                row.createCell(col++).setCellValue(nz(dto.getUserName()));
                row.createCell(col++).setCellValue(nz(dto.getPlanName()));
                row.createCell(col++).setCellValue(nz(dto.getOrderCode()));
                row.createCell(col++).setCellValue(dto.getAmount() != null ? dto.getAmount().doubleValue() : 0);
                row.createCell(col++).setCellValue(nz(dto.getCurrency()));
                row.createCell(col++).setCellValue(nz(dto.getBankName()));
                row.createCell(col++).setCellValue(nz(dto.getBankAccountNumber()));
                row.createCell(col++).setCellValue(nz(dto.getBankAccountHolder()));
                row.createCell(col++).setCellValue(nz(dto.getReason()));
                row.createCell(col++).setCellValue(nz(dto.getStatus()));
                row.createCell(col++).setCellValue(nz(dto.getAdminNote()));
                row.createCell(col).setCellValue(nz(dto.getProcessedAt()));
                rowIndex++;
            }
            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            log.error("Failed to build refund export workbook", e);
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Không tạo được file Excel");
        }
    }

    private Specification<RefundRequest> filterSpec(RefundStatus status, LocalDate from, LocalDate to) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from.atStartOfDay()));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.get("createdAt"), to.plusDays(1).atStartOfDay()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private RefundRequestResponse toResponse(RefundRequest refund) {
        PaymentTransaction tx = paymentTransactionRepository
                .findById(refund.getPaymentTransactionId()).orElse(null);
        SubscriptionPlan plan = tx != null
                ? planRepository.findById(tx.getPlanId()).orElse(null)
                : null;
        UserProfile profile = userProfileRepository.findByAccountId(refund.getUserId()).orElse(null);

        return RefundRequestResponse.builder()
                .id(refund.getId().toString())
                .paymentTransactionId(refund.getPaymentTransactionId().toString())
                .orderCode(tx != null ? tx.getOrderCode() : null)
                .planName(plan != null ? plan.getName() : null)
                .userId(refund.getUserId().toString())
                .userEmail(profile != null ? profile.getEmail() : null)
                .userName(profile != null ? profile.getFullName() : null)
                .amount(refund.getAmount())
                .currency(refund.getCurrency())
                .bankName(refund.getBankName())
                .bankAccountNumber(refund.getBankAccountNumber())
                .bankAccountHolder(refund.getBankAccountHolder())
                .reason(refund.getReason())
                .status(refund.getStatus().name())
                .adminNote(refund.getAdminNote())
                .processedAt(format(refund.getProcessedAt()))
                .createdAt(format(refund.getCreatedAt()))
                .build();
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    private static String format(LocalDateTime value) {
        return value == null ? null : value.format(DT_FORMAT);
    }
}
