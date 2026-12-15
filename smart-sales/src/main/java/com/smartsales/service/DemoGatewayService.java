package com.smartsales.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

// =====================================================
// CỔNG THANH TOÁN GIẢ LẬP ("SmartPay Sandbox")
//
// Đóng vai MÁY CHỦ CỦA CỔNG THANH TOÁN (giống VNPay), tách
// biệt với code của shop. Shop và cổng chỉ trao đổi qua:
//   1. Link thanh toán có chữ ký HMAC-SHA512
//   2. Kết quả trả về (redirect) có chữ ký
//   3. IPN: cổng gọi HTTP thật tới backend của shop
//   4. API truy vấn giao dịch (đối soát)
//
// Chỉ dùng để DEMO / kiểm thử. Không có tiền thật.
// Giao dịch lưu trong bộ nhớ, mất khi khởi động lại backend.
// =====================================================
@Service
public class DemoGatewayService {

    private static final Logger log =
            LoggerFactory.getLogger(DemoGatewayService.class);

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static final ZoneId VN_ZONE =
            ZoneId.of("Asia/Ho_Chi_Minh");

    @Value("${payment.demo-enabled:false}")
    private boolean enabled;

    // Mã merchant + secret dùng chung giữa shop và cổng giả lập
    @Value("${payment.demo-merchant:SMARTSALES}")
    private String merchantCode;

    @Value("${payment.demo-secret:SMARTSALES-DEMO-GATEWAY-SECRET}")
    private String secret;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    @Value("${app.backend-url}")
    private String backendUrl;

    private final HttpClient httpClient =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();

    // Sổ giao dịch của "cổng thanh toán"
    private final Map<String, Transaction> transactions =
            new ConcurrentHashMap<>();

    public enum TxnStatus {
        PENDING,
        SUCCESS,
        CANCELLED
    }

    public static class Transaction {
        public final String ref;
        public final long amount;
        public final String orderInfo;
        public final LocalDateTime expireAt;
        public volatile TxnStatus status = TxnStatus.PENDING;
        public volatile String transactionNo;
        public volatile String bankCode;
        public volatile LocalDateTime payDate;

        Transaction(String ref, long amount, String orderInfo, LocalDateTime expireAt) {
            this.ref = ref;
            this.amount = amount;
            this.orderInfo = orderInfo;
            this.expireAt = expireAt;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getMerchantCode() {
        return merchantCode;
    }

    public String getSecret() {
        return secret;
    }


    // =====================================================
    // 1. SHOP YÊU CẦU TẠO GIAO DỊCH -> LINK TRANG THANH TOÁN
    // =====================================================

    public String createPayUrl(
            String ref,
            long amount,
            String orderInfo,
            LocalDateTime expireAt
    ) {

        transactions.put(ref, new Transaction(ref, amount, orderInfo, expireAt));

        Map<String, String> params = new TreeMap<>();
        params.put("merchant", merchantCode);
        params.put("ref", ref);
        params.put("amount", String.valueOf(amount));
        params.put("orderInfo", orderInfo);
        params.put("expireAt", expireAt.format(DATE));
        params.put("returnUrl", frontendUrl + "/payment/demo-return");
        params.put("signature", sign(params, secret));

        return frontendUrl + "/payment/demo-gateway?" + toQuery(params);
    }


    // =====================================================
    // 2. TRANG THANH TOÁN MỞ LINK -> KIỂM TRA LINK
    // =====================================================

    public Map<String, Object> checkout(Map<String, String> params) {

        Transaction txn = verifyLink(params);

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("merchant", merchantCode);
        info.put("ref", txn.ref);
        info.put("amount", txn.amount);
        info.put("orderInfo", txn.orderInfo);
        info.put("expireAt", txn.expireAt
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli());
        info.put("status", txn.status.name());
        return info;
    }


    // =====================================================
    // 3. KHÁCH BẤM THANH TOÁN / HỦY TRÊN TRANG CỦA CỔNG
    //
    // action: SUCCESS | CANCEL
    // sendIpn=false: mô phỏng IPN bị lỗi mạng
    // Trả về URL để chuyển khách về shop (kèm kết quả có chữ ký).
    // =====================================================

    public String process(
            Map<String, String> linkParams,
            String action,
            String bankCode,
            boolean sendIpn
    ) {

        Transaction txn = verifyLink(linkParams);

        if (txn.status != TxnStatus.PENDING) {
            throw new RuntimeException("Giao dịch này đã được xử lý trước đó");
        }

        if (LocalDateTime.now().isAfter(txn.expireAt)) {
            throw new RuntimeException("Giao dịch đã hết hạn, vui lòng quay lại cửa hàng");
        }

        boolean success = "SUCCESS".equalsIgnoreCase(action);

        txn.status = success ? TxnStatus.SUCCESS : TxnStatus.CANCELLED;
        txn.bankCode = bankCode == null || bankCode.isBlank() ? "DEMOBANK" : bankCode;
        txn.payDate = LocalDateTime.now();
        txn.transactionNo = success
                ? String.valueOf(ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L))
                : "0";

        Map<String, String> result = buildResult(txn);
        String query = toQuery(result);

        // IPN: máy chủ cổng gọi thẳng tới backend shop (HTTP thật)
        if (sendIpn) {
            callIpn(query);
        } else {
            log.info("[DEMO GATEWAY] Bỏ qua IPN cho {} (mô phỏng lỗi mạng)", txn.ref);
        }

        return linkParams.getOrDefault("returnUrl", frontendUrl + "/payment/demo-return")
                + "?" + query;
    }


    // =====================================================
    // 4. API TRUY VẤN GIAO DỊCH (đối soát)
    // =====================================================

    public Map<String, String> query(String ref) {

        Transaction txn = transactions.get(ref);

        if (txn == null) {
            Map<String, String> notFound = new TreeMap<>();
            notFound.put("ref", ref);
            notFound.put("responseCode", "91");   // không tìm thấy giao dịch
            notFound.put("signature", sign(notFound, secret));
            return notFound;
        }

        if (txn.status == TxnStatus.PENDING) {
            Map<String, String> pending = new TreeMap<>();
            pending.put("ref", ref);
            pending.put("amount", String.valueOf(txn.amount));
            pending.put("responseCode", "01");    // khách chưa thanh toán
            pending.put("signature", sign(pending, secret));
            return pending;
        }

        return buildResult(txn);
    }


    // =====================================================
    // HELPER
    // =====================================================

    private Map<String, String> buildResult(Transaction txn) {

        Map<String, String> result = new TreeMap<>();
        result.put("merchant", merchantCode);
        result.put("ref", txn.ref);
        result.put("amount", String.valueOf(txn.amount));
        result.put("bankCode", txn.bankCode);
        result.put("transactionNo", txn.transactionNo);
        result.put("payDate", txn.payDate.atZone(ZoneId.systemDefault())
                .withZoneSameInstant(VN_ZONE).format(DATE));
        // 00: thành công, 24: khách hủy giao dịch (giống mã VNPay)
        result.put("responseCode", txn.status == TxnStatus.SUCCESS ? "00" : "24");
        result.put("signature", sign(result, secret));
        return result;
    }

    private Transaction verifyLink(Map<String, String> params) {

        if (!enabled) {
            throw new RuntimeException("Cổng thanh toán giả lập đang tắt");
        }

        if (!verify(params, secret)) {
            throw new RuntimeException("Link thanh toán không hợp lệ (sai chữ ký)");
        }

        Transaction txn = transactions.get(params.get("ref"));

        if (txn == null) {
            throw new RuntimeException(
                    "Không tìm thấy giao dịch. Link đã cũ hoặc máy chủ vừa khởi động lại, "
                            + "vui lòng quay lại cửa hàng để thanh toán lại"
            );
        }

        return txn;
    }

    private void callIpn(String query) {

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(backendUrl + "/api/payments/demo/ipn?" + query))
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            log.info("[DEMO GATEWAY] IPN -> HTTP {} {}", response.statusCode(), response.body());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // Giống cổng thật: IPN lỗi thì shop phải tự đối soát
            log.warn("[DEMO GATEWAY] Gửi IPN thất bại: {}", e.getMessage());
        }
    }


    // =====================================================
    // CHỮ KÝ: sắp xếp key, nối key=value&..., HMAC-SHA512
    // (dùng chung cho cả shop và cổng)
    // =====================================================

    public static String sign(Map<String, String> params, String secret) {

        StringBuilder data = new StringBuilder();

        for (Map.Entry<String, String> entry : new TreeMap<>(params).entrySet()) {

            if ("signature".equals(entry.getKey())
                    || entry.getValue() == null
                    || entry.getValue().isEmpty()) {
                continue;
            }

            if (!data.isEmpty()) {
                data.append('&');
            }

            data.append(entry.getKey()).append('=').append(entry.getValue());
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(
                    mac.doFinal(data.toString().getBytes(StandardCharsets.UTF_8))
            );
        } catch (Exception e) {
            throw new RuntimeException("Không thể tạo chữ ký", e);
        }
    }

    public static boolean verify(Map<String, String> params, String secret) {

        String received = params.get("signature");

        if (received == null || received.isBlank()) {
            return false;
        }

        return MessageDigest.isEqual(
                sign(params, secret).getBytes(StandardCharsets.UTF_8),
                received.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String toQuery(Map<String, String> params) {

        StringBuilder query = new StringBuilder();

        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!query.isEmpty()) {
                query.append('&');
            }
            query.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
        }

        return query.toString();
    }
}
