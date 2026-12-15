package com.smartsales.controller;

import com.smartsales.entity.Payment;
import com.smartsales.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }


    // =====================================================
    // DANH SÁCH PHƯƠNG THỨC THANH TOÁN
    //
    // GET /api/payments/methods
    // =====================================================

    @GetMapping("/methods")
    public ResponseEntity<?> getMethods() {
        return ResponseEntity.ok(paymentService.getAvailableMethods());
    }


    // =====================================================
    // CẤU HÌNH THANH TOÁN (phương thức + thời hạn thanh toán)
    //
    // GET /api/payments/config
    // =====================================================

    @GetMapping("/config")
    public ResponseEntity<?> getConfig() {
        return ResponseEntity.ok(paymentService.getPaymentConfig());
    }


    // =====================================================
    // ĐỐI SOÁT: HỎI LẠI CỔNG THANH TOÁN TRẠNG THÁI ĐƠN
    //
    // POST /api/payments/orders/{orderId}/sync
    // =====================================================

    @PostMapping("/orders/{orderId}/sync")
    public ResponseEntity<?> syncPayment(
            @PathVariable Long orderId,
            Authentication authentication
    ) {

        try {

            Payment payment =
                    paymentService.syncOrderPayment(orderId, authentication);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("orderId", orderId);
            result.put("provider", payment == null ? "COD" : payment.getProvider().name());
            result.put("paymentStatus", payment == null ? null : payment.getStatus().name());

            return ResponseEntity.ok(result);

        } catch (RuntimeException e) {
            return badRequest(e.getMessage());
        }
    }


    // =====================================================
    // TẠO LINK THANH TOÁN CHO ĐƠN HÀNG
    //
    // POST /api/payments/orders/{orderId}/pay
    // Body (không bắt buộc): { "provider": "MOMO" | "MOMO_ATM" | "VNPAY" }
    // =====================================================

    @PostMapping("/orders/{orderId}/pay")
    public ResponseEntity<?> createPayment(
            @PathVariable Long orderId,
            @RequestBody(required = false) Map<String, String> body,
            Authentication authentication,
            HttpServletRequest request
    ) {

        try {

            Payment.Provider provider = null;

            if (body != null && body.get("provider") != null
                    && !body.get("provider").isBlank()) {
                provider = Payment.Provider.valueOf(
                        body.get("provider").trim().toUpperCase()
                );
            }

            String clientIp = request.getHeader("X-Forwarded-For");
            if (clientIp == null || clientIp.isBlank()) {
                clientIp = request.getRemoteAddr();
            }

            String payUrl = paymentService.createPaymentUrl(
                    orderId,
                    provider,
                    authentication,
                    clientIp
            );

            return ResponseEntity.ok(Map.of("payUrl", payUrl));

        } catch (IllegalArgumentException e) {
            return badRequest("Phương thức thanh toán không hợp lệ");
        } catch (RuntimeException e) {
            return badRequest(e.getMessage());
        }
    }


    // =====================================================
    // MOMO - KHÁCH QUAY VỀ TỪ MOMO
    //
    // Frontend chuyển nguyên query string MoMo trả về.
    // GET /api/payments/momo/return?...
    // =====================================================

    @GetMapping("/momo/return")
    public ResponseEntity<?> momoReturn(
            @RequestParam Map<String, String> params
    ) {

        try {
            return ResponseEntity.ok(
                    paymentService.handleMomoResult(params)
            );
        } catch (RuntimeException e) {
            return badRequest(e.getMessage());
        }
    }


    // =====================================================
    // MOMO - IPN (MoMo server gọi về backend)
    //
    // POST /api/payments/momo/ipn
    // MoMo yêu cầu phản hồi HTTP 204.
    // =====================================================

    @PostMapping("/momo/ipn")
    public ResponseEntity<Void> momoIpn(
            @RequestBody Map<String, Object> body
    ) {

        Map<String, String> params = new HashMap<>();
        body.forEach((key, value) ->
                params.put(key, value == null ? "" : String.valueOf(value))
        );

        try {
            paymentService.handleMomoResult(params);
        } catch (RuntimeException ignored) {
            // Chữ ký sai / không tìm thấy giao dịch: bỏ qua
        }

        return ResponseEntity.noContent().build();
    }


    // =====================================================
    // VNPAY - KHÁCH QUAY VỀ TỪ VNPAY
    //
    // GET /api/payments/vnpay/return?...
    // =====================================================

    @GetMapping("/vnpay/return")
    public ResponseEntity<?> vnpayReturn(
            @RequestParam Map<String, String> params
    ) {

        try {
            return ResponseEntity.ok(
                    paymentService.handleVnpayResult(params)
            );
        } catch (RuntimeException e) {
            return badRequest(e.getMessage());
        }
    }


    // =====================================================
    // VNPAY - IPN
    //
    // GET /api/payments/vnpay/ipn?...
    // VNPay yêu cầu trả JSON { RspCode, Message }.
    // =====================================================

    @GetMapping("/vnpay/ipn")
    public ResponseEntity<?> vnpayIpn(
            @RequestParam Map<String, String> params
    ) {

        String code;
        String message;

        try {
            PaymentService.PaymentResult result =
                    paymentService.handleVnpayResult(params);

            if (result.alreadyProcessed()) {
                code = "02";
                message = "Order already confirmed";
            } else {
                code = "00";
                message = "Confirm Success";
            }

        } catch (PaymentService.InvalidSignatureException e) {
            code = "97";
            message = "Invalid Checksum";
        } catch (PaymentService.PaymentNotFoundException e) {
            code = "01";
            message = "Order not found";
        } catch (PaymentService.AmountMismatchException e) {
            code = "04";
            message = "Invalid amount";
        } catch (RuntimeException e) {
            code = "99";
            message = "Unknown error";
        }

        Map<String, String> response = new LinkedHashMap<>();
        response.put("RspCode", code);
        response.put("Message", message);

        return ResponseEntity.ok(response);
    }


    // =====================================================
    // CỔNG GIẢ LẬP - KHÁCH QUAY VỀ / IPN
    //
    // GET /api/payments/demo/return?...
    // GET /api/payments/demo/ipn?...
    // =====================================================

    @GetMapping("/demo/return")
    public ResponseEntity<?> demoReturn(
            @RequestParam Map<String, String> params
    ) {

        try {
            return ResponseEntity.ok(
                    paymentService.handleDemoResult(params)
            );
        } catch (RuntimeException e) {
            return badRequest(e.getMessage());
        }
    }

    @GetMapping("/demo/ipn")
    public ResponseEntity<?> demoIpn(
            @RequestParam Map<String, String> params
    ) {

        String code;

        try {
            code = paymentService.handleDemoResult(params).alreadyProcessed()
                    ? "02"
                    : "00";
        } catch (PaymentService.InvalidSignatureException e) {
            code = "97";
        } catch (PaymentService.PaymentNotFoundException e) {
            code = "01";
        } catch (PaymentService.AmountMismatchException e) {
            code = "04";
        } catch (RuntimeException e) {
            code = "99";
        }

        return ResponseEntity.ok(Map.of("RspCode", code));
    }


    // =====================================================
    // CHUYỂN KHOẢN VIETQR - THÔNG TIN TRANG CHUYỂN KHOẢN
    //
    // GET /api/payments/orders/{orderId}/bank-transfer
    // Frontend gọi định kỳ để biết tiền đã về chưa.
    // =====================================================

    @GetMapping("/orders/{orderId}/bank-transfer")
    public ResponseEntity<?> bankTransferInfo(
            @PathVariable Long orderId,
            Authentication authentication
    ) {

        try {
            return ResponseEntity.ok(
                    paymentService.getBankTransferInfo(orderId, authentication)
            );
        } catch (RuntimeException e) {
            return badRequest(e.getMessage());
        }
    }


    // =====================================================
    // WEBHOOK SEPAY (có tiền vào tài khoản ngân hàng)
    //
    // POST /api/payments/sepay/webhook
    // Header: Authorization: Apikey <sepay.webhook-api-key>
    // SePay cần phản hồi HTTP 200 + {"success": true}
    // =====================================================

    @PostMapping("/sepay/webhook")
    public ResponseEntity<?> sepayWebhook(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body
    ) {

        try {
            return ResponseEntity.ok(
                    paymentService.handleSepayWebhook(authorization, body)
            );
        } catch (PaymentService.InvalidSignatureException e) {
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("success", false, "message", "Sai API key"));
        } catch (RuntimeException e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("success", false, "message", String.valueOf(e.getMessage())));
        }
    }


    // =====================================================
    // NHÂN VIÊN XÁC NHẬN ĐÃ NHẬN CHUYỂN KHOẢN
    //
    // POST /api/payments/orders/{orderId}/confirm-manual
    // =====================================================

    @PostMapping("/orders/{orderId}/confirm-manual")
    public ResponseEntity<?> confirmManual(
            @PathVariable Long orderId,
            Authentication authentication
    ) {

        try {
            Payment payment = paymentService.confirmManually(orderId, authentication);
            return ResponseEntity.ok(Map.of(
                    "orderId", orderId,
                    "paymentStatus", payment.getStatus().name()
            ));
        } catch (RuntimeException e) {
            return badRequest(e.getMessage());
        }
    }


    private ResponseEntity<?> badRequest(String message) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(Map.of(
                        "message",
                        message == null ? "Có lỗi xảy ra" : message
                ));
    }
}
