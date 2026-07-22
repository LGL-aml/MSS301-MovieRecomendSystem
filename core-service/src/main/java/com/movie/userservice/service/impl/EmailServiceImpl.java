package com.movie.userservice.service.impl;

import com.movie.userservice.service.EmailService;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailServiceImpl implements EmailService {

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.username:noreply@lauphim.com}")
    private String fromEmail;

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Override
    public void sendSubscriptionExpiringEmail(String toEmail, String fullName, String planName, LocalDate endDate, long daysLeft) {
        if (toEmail == null || toEmail.isBlank()) {
            log.warn("Cannot send subscription expiring email: target email is missing");
            return;
        }

        String displayName = (fullName != null && !fullName.isBlank()) ? fullName : "Quý khách";
        String formattedDate = endDate != null ? endDate.format(DATE_FORMATTER) : "N/A";
        String subject = "⚡ [LauPhim] Gói " + planName + " của bạn sẽ hết hạn sau " + daysLeft + " ngày";

        String htmlContent = buildExpiringEmailHtml(displayName, planName, formattedDate, daysLeft);

        log.info("[EMAIL SIMULATION] Sending subscription expiring email to: {}, plan: {}, daysLeft: {}",
                toEmail, planName, daysLeft);

        if (mailSender == null) {
            log.info("[EMAIL] JavaMailSender is not configured. Email logged successfully to console for: {}", toEmail);
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail.isBlank() ? "noreply@lauphim.com" : fromEmail);
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(htmlContent, true);

            mailSender.send(message);
            log.info("[EMAIL] Successfully sent subscription expiring email to: {}", toEmail);
        } catch (Exception e) {
            log.error("[EMAIL] Failed to send email to {}: {}", toEmail, e.getMessage());
        }
    }

    private String buildExpiringEmailHtml(String displayName, String planName, String formattedDate, long daysLeft) {
        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>Thông Báo Gia Hạn Gói VIP LauPhim</title>
                </head>
                <body style="margin: 0; padding: 0; background-color: #0b0c10; font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; color: #ffffff;">
                    <!-- Main Container -->
                    <table border="0" cellpadding="0" cellspacing="0" width="100%%" style="background-color: #0b0c10; padding: 40px 10px;">
                        <tr>
                            <td align="center">
                                <table border="0" cellpadding="0" cellspacing="0" width="100%%" style="max-width: 600px; background-color: #13141c; border-radius: 16px; overflow: hidden; border: 1px solid #232636; box-shadow: 0 10px 30px rgba(0,0,0,0.5);">
                                    <!-- Top Gradient Line -->
                                    <tr>
                                        <td style="height: 5px; background: linear-gradient(90deg, #e50914 0%%, #ff416c 100%%);"></td>
                                    </tr>
                                    
                                    <!-- Header / Logo -->
                                    <tr>
                                        <td align="center" style="padding: 30px 40px 10px 40px;">
                                            <table border="0" cellpadding="0" cellspacing="0">
                                                <tr>
                                                    <td align="center">
                                                        <span style="font-size: 28px; font-weight: 900; letter-spacing: 2px; color: #e50914; text-transform: uppercase;">LAUPHIM</span>
                                                        <span style="background-color: #e50914; color: #ffffff; font-size: 10px; font-weight: 700; padding: 3px 8px; border-radius: 20px; margin-left: 8px; vertical-align: super; text-transform: uppercase; letter-spacing: 1px;">VIP PREMIUM</span>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>

                                    <!-- Hero Section -->
                                    <tr>
                                        <td style="padding: 20px 40px 10px 40px; text-align: center;">
                                            <!-- Alert Badge -->
                                            <div style="display: inline-block; background: rgba(229, 9, 20, 0.15); border: 1px solid rgba(229, 9, 20, 0.4); border-radius: 30px; padding: 6px 18px; margin-bottom: 20px;">
                                                <span style="color: #ff4d5a; font-size: 13px; font-weight: 700; letter-spacing: 0.5px;">⏳ THỜI HẠN GÓI CÒN %d NGÀY</span>
                                            </div>

                                            <h1 style="margin: 0 0 12px 0; font-size: 22px; font-weight: 700; color: #ffffff;">Xin chào %s 👋</h1>
                                            <p style="margin: 0; font-size: 15px; color: #a0a5b8; line-height: 1.6;">
                                                Gói dịch vụ VIP của bạn sắp hết hạn. Gia hạn ngay hôm nay để không bỏ lỡ những bộ phim bom tấn đỉnh cao chất lượng 4K không quảng cáo!
                                            </p>
                                        </td>
                                    </tr>

                                    <!-- Subscription Details Card -->
                                    <tr>
                                        <td style="padding: 25px 40px;">
                                            <table border="0" cellpadding="0" cellspacing="0" width="100%%" style="background-color: #1a1c29; border-radius: 12px; border: 1px solid #2d3148; padding: 20px;">
                                                <tr>
                                                    <td style="padding: 10px 0; border-bottom: 1px solid #2d3148;">
                                                        <span style="color: #8c92a4; font-size: 13px; font-weight: 600;">GÓI ĐANG SỬ DỤNG</span>
                                                        <div style="color: #ffffff; font-size: 16px; font-weight: 700; margin-top: 4px;">%s</div>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td style="padding: 10px 0; border-bottom: 1px solid #2d3148;">
                                                        <span style="color: #8c92a4; font-size: 13px; font-weight: 600;">NGÀY HẾT HẠN</span>
                                                        <div style="color: #ff4d5a; font-size: 16px; font-weight: 700; margin-top: 4px;">%s</div>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td style="padding: 10px 0 0 0;">
                                                        <span style="color: #8c92a4; font-size: 13px; font-weight: 600;">QUYỀN LỢI ĐANG SỞ HỮU</span>
                                                        <div style="color: #4cd964; font-size: 13px; font-weight: 600; margin-top: 6px; line-height: 1.5;">
                                                            ✔ Xem phim Full HD / 4K sắc nét<br>
                                                            ✔ 100%% Không quảng cáo ngắt đoạn<br>
                                                            ✔ Thuyết minh & Vietsub chuẩn chỉnh
                                                        </div>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>

                                    <!-- Action CTA Button -->
                                    <tr>
                                        <td align="center" style="padding: 0 40px 35px 40px;">
                                            <a href="http://localhost:3000/subcription" target="_blank" style="display: inline-block; background: linear-gradient(135deg, #e50914 0%%, #ff2a54 100%%); color: #ffffff; font-size: 15px; font-weight: 700; text-decoration: none; padding: 14px 36px; border-radius: 30px; box-shadow: 0 6px 20px rgba(229, 9, 20, 0.4); text-transform: uppercase; letter-spacing: 0.5px;">
                                                🚀 Gia Hạn Ngay Đẩy Nhanh Ưu Đãi
                                            </a>
                                        </td>
                                    </tr>

                                    <!-- Footer -->
                                    <tr>
                                        <td style="background-color: #0e0f17; padding: 25px 40px; text-align: center; border-top: 1px solid #1f2233;">
                                            <p style="margin: 0 0 8px 0; font-size: 12px; color: #6c728a;">
                                                Cần trợ giúp? Liên hệ trung tâm hỗ trợ LauPhim 24/7.
                                            </p>
                                            <p style="margin: 0; font-size: 11px; color: #4a4f63;">
                                                © 2026 LauPhim Movie Platform. Tất cả các quyền được bảo lưu.
                                            </p>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </body>
                </html>
                """.formatted(daysLeft, displayName, planName, formattedDate);
    }
}
