package com.movie.userservice.dto.request;

import com.movie.userservice.enums.UserStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateUserStatusRequest {

    @NotNull(message = "Status is required")
    private UserStatus status;

    /**
     * Lý do thay đổi trạng thái. KHÔNG dùng @NotBlank ở đây vì mở khoá (về ACTIVE)
     * không cần lý do; việc bắt buộc lý do cho các trạng thái khoá được kiểm tra
     * có điều kiện trong {@code UserProfileService.updateStatus}.
     */
    @Size(max = 1000, message = "Lý do tối đa 1000 ký tự")
    private String reason;
}
