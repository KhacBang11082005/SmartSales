package com.smartsales.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

// =====================================================
// EMAIL THÔNG BÁO THANH TOÁN
//
// Gửi ở luồng riêng để không làm chậm IPN / API.
// Lỗi gửi mail chỉ ghi log, không ảnh hưởng thanh toán.
// =====================================================
@Service
public class PaymentNotificationService {

    private static final Logger log =
            LoggerFactory.getLogger(PaymentNotificationService.class);

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:}")
    private String fromAddress;

    @Value("${payment.email-enabled:true}")
    private boolean emailEnabled;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    public PaymentNotificationService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    // Dữ liệu đã lấy sẵn (không truyền entity sang luồng khác)
    public record OrderMailInfo(
            String email,
            String customerName,
            Long orderId,
            BigDecimal amount,
            String methodLabel
    ) {
    }

    public void sendPaymentSuccess(OrderMailInfo info) {

        send(
                info,
                "SmartSales - Thanh toán thành công đơn hàng #" + info.orderId(),
                "Xin chào " + info.customerName() + ",\n\n"
                        + "SmartSales đã nhận được thanh toán cho đơn hàng của bạn.\n\n"
                        + "Mã đơn hàng: #" + info.orderId() + "\n"
                        + "Số tiền: " + formatVnd(info.amount()) + "\n"
                        + "Phương thức: " + info.methodLabel() + "\n\n"
                        + "Đơn hàng đang chờ cửa hàng xác nhận và giao hàng.\n"
                        + "Xem chi tiết: " + frontendUrl + "/orders/" + info.orderId() + "\n\n"
                        + "Cảm ơn bạn đã mua sắm tại SmartSales!"
        );
    }

    public void sendOrderExpired(OrderMailInfo info, long timeoutMinutes) {

        send(
                info,
                "SmartSales - Đơn hàng #" + info.orderId() + " đã bị hủy do quá hạn thanh toán",
                "Xin chào " + info.customerName() + ",\n\n"
                        + "Đơn hàng #" + info.orderId() + " (" + formatVnd(info.amount()) + ") "
                        + "chưa được thanh toán trong " + timeoutMinutes + " phút "
                        + "nên đã được hệ thống tự động hủy.\n\n"
                        + "Nếu vẫn muốn mua, bạn vui lòng đặt lại đơn hàng mới.\n\n"
                        + "SmartSales"
        );
    }

    private void send(OrderMailInfo info, String subject, String text) {

        if (!emailEnabled
                || info == null
                || info.email() == null
                || info.email().isBlank()) {
            return;
        }

        CompletableFuture.runAsync(() -> {
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                if (fromAddress != null && !fromAddress.isBlank()) {
                    message.setFrom(fromAddress);
                }
                message.setTo(info.email());
                message.setSubject(subject);
                message.setText(text);
                mailSender.send(message);
            } catch (Exception e) {
                log.warn("Không gửi được email thanh toán cho đơn #{}: {}",
                        info.orderId(), e.getMessage());
            }
        });
    }

    private static String formatVnd(BigDecimal amount) {
        return NumberFormat.getInstance(Locale.of("vi", "VN"))
                .format(amount == null ? BigDecimal.ZERO : amount) + " ₫";
    }
}
