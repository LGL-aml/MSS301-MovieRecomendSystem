package com.movie.userservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefundRequestCreateRequest {

    @NotNull(message = "paymentTransactionId là bắt buộc")
    private UUID paymentTransactionId;

    @NotBlank(message = "Vui lòng nhập tên ngân hàng")
    @Size(max = 120)
    private String bankName;

    @NotBlank(message = "Vui lòng nhập số tài khoản")
    @Size(max = 40)
    private String bankAccountNumber;

    @NotBlank(message = "Vui lòng nhập tên chủ tài khoản")
    @Size(max = 120)
    private String bankAccountHolder;

    @NotBlank(message = "Vui lòng nhập lý do hoàn tiền")
    @Size(max = 2000)
    private String reason;
}
