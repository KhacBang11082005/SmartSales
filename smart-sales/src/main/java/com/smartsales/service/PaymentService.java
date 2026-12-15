package com.smartsales.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartsales.entity.Customer;
import com.smartsales.entity.Order;
import com.smartsales.entity.Payment;
import com.smartsales.entity.User;
import com.smartsales.repository.CustomerRepository;
import com.smartsales.repository.OrderRepository;
import com.smartsales.repository.PaymentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

// =====================================================
// THANH TOÁN ONLINE: MoMo + VNPay
//
// Luồng:
// 1. Khách đặt hàng -> OrderService tạo Payment (PENDING)
// 2. Frontend gọi createPaymentUrl -> nhận payUrl, chuyển khách sang cổng
// 3. Cổng thanh toán chuyển khách về frontend (/payment/...-return)
//    -> frontend gửi toàn bộ tham số về backend để XÁC THỰC CHỮ KÝ
// 4. (Khi deploy public) cổng gọi IPN về backend -> cập nhật tương tự
// =====================================================
@Service
public class PaymentService {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(PaymentService.class);

    private static final ZoneId VN_ZONE =
            ZoneId.of("Asia/Ho_Chi_Minh");

    private static final DateTimeFormatter VNP_DATE =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    // Giới hạn số tiền của cổng thanh toán (VND)
    private static final long MOMO_WALLET_MIN = 1_000L;
    private static final long MOMO_ATM_MIN = 10_000L;
    private static final long MOMO_MAX = 50_000_000L;
    private static final long VNPAY_MIN = 5_000L;
    private static final long VNPAY_MAX = 1_000_000_000L;

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final PaymentNotificationService notificationService;
    private final DemoGatewayService demoGateway;
    private final BankTransferService bankTransfer;

    // Thời gian giữ đơn chờ thanh toán online (phút)
    @Value("${payment.timeout-minutes:15}")
    private long timeoutMinutes;

    @Value("${vnpay.api-url:https://sandbox.vnpayment.vn/merchant_webapi/api/transaction}")
    private String vnpApiUrl;

    private final HttpClient httpClient =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(15))
                    .build();

    private final ObjectMapper objectMapper =
            new ObjectMapper();

    @Value("${app.frontend-url}")
    private String frontendUrl;

    @Value("${app.backend-url}")
    private String backendUrl;

    @Value("${momo.endpoint}")
    private String momoEndpoint;

    @Value("${momo.partner-code:}")
    private String momoPartnerCode;

    @Value("${momo.access-key:}")
    private String momoAccessKey;

    @Value("${momo.secret-key:}")
    private String momoSecretKey;

    @Value("${vnpay.pay-url}")
    private String vnpPayUrl;

    @Value("${vnpay.tmn-code:}")
    private String vnpTmnCode;

    @Value("${vnpay.hash-secret:}")
    private String vnpHashSecret;

    public PaymentService(
            PaymentRepository paymentRepository,
            OrderRepository orderRepository,
            CustomerRepository customerRepository,
            PaymentNotificationService notificationService,
            DemoGatewayService demoGateway,
            BankTransferService bankTransfer
    ) {
        this.demoGateway = demoGateway;
        this.bankTransfer = bankTransfer;
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.customerRepository = customerRepository;
        this.notificationService = notificationService;
    }


    // =====================================================
    // HẠN THANH TOÁN
    // =====================================================

    public long getTimeoutMinutes() {
        return timeoutMinutes;
    }

    // Hạn chót thanh toán của đơn online
    public LocalDateTime getPaymentDeadline(Order order) {
        LocalDateTime orderDate = order.getOrderDate() != null
                ? order.getOrderDate()
                : LocalDateTime.now();
        return orderDate.plusMinutes(timeoutMinutes);
    }

    // Đơn online chưa trả tiền -> "Chờ thanh toán"
    public static boolean isAwaitingPayment(Order order, Payment payment) {
        return order != null
                && order.getStatus() == Order.Status.PENDING
                && payment != null
                && payment.getProvider() != null
                && payment.getProvider().isOnline()
                && payment.getStatus() != Payment.Status.PAID;
    }


    // =====================================================
    // CÁC PHƯƠNG THỨC ĐANG BẬT
    // =====================================================

    public boolean isProviderEnabled(Payment.Provider provider) {

        return switch (provider) {
            case COD -> true;
            case MOMO, MOMO_ATM -> notBlank(momoPartnerCode)
                    && notBlank(momoAccessKey)
                    && notBlank(momoSecretKey);
            case VNPAY -> notBlank(vnpTmnCode)
                    && notBlank(vnpHashSecret);
            case DEMO -> demoGateway.isEnabled();
            case BANK_QR -> bankTransfer.isEnabled();
        };
    }

    public Map<String, Object> getPaymentConfig() {

        Map<String, Object> config = new LinkedHashMap<>();
        config.put("timeoutMinutes", timeoutMinutes);
        config.put("methods", getAvailableMethods());
        return config;
    }

    public List<Map<String, Object>> getAvailableMethods() {

        List<Map<String, Object>> result = new ArrayList<>();

        for (Payment.Provider provider : Payment.Provider.values()) {

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("code", provider.name());
            item.put("online", provider.isOnline());
            item.put("enabled", isProviderEnabled(provider));
            result.add(item);
        }

        return result;
    }


    // =====================================================
    // TẠO PAYMENT KHI ĐẶT HÀNG (gọi từ OrderService)
    // =====================================================

    @Transactional
    public Payment createForOrder(
            Order order,
            Payment.Provider provider
    ) {

        if (provider == null) {
            provider = Payment.Provider.COD;
        }

        if (!isProviderEnabled(provider)) {
            throw new RuntimeException(
                    "Phương thức thanh toán này hiện chưa được hỗ trợ"
            );
        }

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setProvider(provider);
        payment.setAmount(order.getTotalAmount());
        payment.setStatus(Payment.Status.PENDING);

        Payment saved = paymentRepository.save(payment);
        order.setPayment(saved);

        return saved;
    }


    // =====================================================
    // TẠO LINK THANH TOÁN
    //
    // Gọi khi vừa đặt hàng xong, hoặc khi khách bấm
    // "Thanh toán lại" ở trang chi tiết đơn hàng.
    // =====================================================

    @Transactional
    public String createPaymentUrl(
            Long orderId,
            Payment.Provider requestedProvider,
            Authentication authentication,
            String clientIp
    ) {

        Order order = getOwnedOrder(orderId, authentication);

        if (order.getStatus() != Order.Status.PENDING) {
            throw new RuntimeException(
                    "Chỉ có thể thanh toán đơn hàng đang chờ xác nhận"
            );
        }

        Payment payment = paymentRepository
                .findByOrderId(order.getId())
                .orElseGet(() -> {
                    // Đơn hàng cũ chưa có payment
                    Payment p = new Payment();
                    p.setOrder(order);
                    p.setProvider(Payment.Provider.COD);
                    return p;
                });

        if (payment.getStatus() == Payment.Status.PAID) {
            throw new RuntimeException(
                    "Đơn hàng này đã được thanh toán"
            );
        }

        LocalDateTime deadline = getPaymentDeadline(order);

        // Chừa 1 phút để khách kịp thao tác trên cổng thanh toán
        if (LocalDateTime.now().plusMinutes(1).isAfter(deadline)) {
            throw new RuntimeException(
                    "Đơn hàng đã quá hạn thanh toán và sẽ bị hủy tự động. "
                            + "Vui lòng đặt lại đơn hàng mới"
            );
        }

        Payment.Provider provider =
                requestedProvider != null
                        ? requestedProvider
                        : payment.getProvider();

        if (provider == null || !provider.isOnline()) {
            throw new RuntimeException(
                    "Vui lòng chọn phương thức thanh toán online"
            );
        }

        if (!isProviderEnabled(provider)) {
            throw new RuntimeException(
                    "Phương thức thanh toán này hiện chưa được cấu hình"
            );
        }

        long amount = toVnd(order.getTotalAmount());
        validateAmount(provider, amount);

        // Mỗi lần thanh toán dùng 1 mã giao dịch mới
        String transactionRef =
                "SS" + order.getId() + "T" + System.currentTimeMillis();

        payment.setProvider(provider);
        payment.setAmount(order.getTotalAmount());
        payment.setStatus(Payment.Status.PENDING);
        payment.setTransactionRef(transactionRef);
        payment.setGatewayTransactionId(null);
        payment.setGatewayMessage(null);

        paymentRepository.save(payment);

        String orderInfo =
                "Thanh toan don hang SmartSales #" + order.getId();

        return switch (provider) {
            case MOMO, MOMO_ATM -> createMomoPayUrl(
                    transactionRef,
                    amount,
                    orderInfo,
                    provider == Payment.Provider.MOMO_ATM
                            ? "payWithATM"
                            : "captureWallet"
            );
            case VNPAY -> createVnpayPayUrl(
                    transactionRef,
                    amount,
                    orderInfo,
                    clientIp,
                    deadline
            );
            // Trang chuyển khoản của chính shop (hiện VietQR, chờ tiền về)
            case BANK_QR -> frontendUrl + "/payment/bank-transfer/" + order.getId();
            case DEMO -> demoGateway.createPayUrl(
                    transactionRef,
                    amount,
                    orderInfo,
                    deadline
            );
            default -> throw new RuntimeException(
                    "Phương thức thanh toán không hợp lệ"
            );
        };
    }


    // =====================================================
    // MOMO - TẠO GIAO DỊCH
    // =====================================================

    private String createMomoPayUrl(
            String transactionRef,
            long amount,
            String orderInfo,
            String requestType
    ) {

        String requestId = transactionRef;
        String redirectUrl = frontendUrl + "/payment/momo-return";
        String ipnUrl = backendUrl + "/api/payments/momo/ipn";
        String extraData = "";

        String rawSignature =
                "accessKey=" + momoAccessKey
                        + "&amount=" + amount
                        + "&extraData=" + extraData
                        + "&ipnUrl=" + ipnUrl
                        + "&orderId=" + transactionRef
                        + "&orderInfo=" + orderInfo
                        + "&partnerCode=" + momoPartnerCode
                        + "&redirectUrl=" + redirectUrl
                        + "&requestId=" + requestId
                        + "&requestType=" + requestType;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", momoPartnerCode);
        body.put("partnerName", "SmartSales");
        body.put("storeId", "SmartSales");
        body.put("requestId", requestId);
        body.put("amount", amount);
        body.put("orderId", transactionRef);
        body.put("orderInfo", orderInfo);
        body.put("redirectUrl", redirectUrl);
        body.put("ipnUrl", ipnUrl);
        body.put("lang", "vi");
        body.put("requestType", requestType);
        body.put("autoCapture", true);
        body.put("extraData", extraData);
        body.put("signature", hmacHex("HmacSHA256", momoSecretKey, rawSignature));

        try {

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(momoEndpoint))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(body),
                            StandardCharsets.UTF_8
                    ))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            String responseBody = response.body() == null ? "" : response.body().trim();

            // MoMo chặn ở tầng máy chủ (403/5xx) -> trả về HTML, không phải JSON
            if (!responseBody.startsWith("{")) {
                throw new RuntimeException(
                        response.statusCode() == 403
                                ? "Máy chủ MoMo từ chối kết nối (403). Key MoMo hiện tại không được phép gọi API, "
                                + "vui lòng cấu hình key merchant của bạn hoặc chọn phương thức thanh toán khác."
                                : "MoMo đang gặp sự cố (HTTP " + response.statusCode() + "), vui lòng thử lại sau."
                );
            }

            JsonNode json = objectMapper.readTree(responseBody);

            int resultCode = json.path("resultCode").asInt(-1);

            if (resultCode != 0 || json.path("payUrl").asText("").isEmpty()) {
                throw new RuntimeException(
                        "MoMo từ chối giao dịch: "
                                + json.path("message").asText("Lỗi không xác định")
                );
            }

            return json.path("payUrl").asText();

        } catch (RuntimeException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Không thể kết nối tới MoMo");
        } catch (Exception e) {
            throw new RuntimeException(
                    "Không thể kết nối tới MoMo: " + e.getMessage()
            );
        }
    }


    // =====================================================
    // MOMO - XỬ LÝ KẾT QUẢ (redirect + IPN)
    // =====================================================

    @Transactional(noRollbackFor = AmountMismatchException.class)
    public PaymentResult handleMomoResult(Map<String, String> params) {

        String rawSignature =
                "accessKey=" + momoAccessKey
                        + "&amount=" + get(params, "amount")
                        + "&extraData=" + get(params, "extraData")
                        + "&message=" + get(params, "message")
                        + "&orderId=" + get(params, "orderId")
                        + "&orderInfo=" + get(params, "orderInfo")
                        + "&orderType=" + get(params, "orderType")
                        + "&partnerCode=" + get(params, "partnerCode")
                        + "&payType=" + get(params, "payType")
                        + "&requestId=" + get(params, "requestId")
                        + "&responseTime=" + get(params, "responseTime")
                        + "&resultCode=" + get(params, "resultCode")
                        + "&transId=" + get(params, "transId");

        String expected = hmacHex("HmacSHA256", momoSecretKey, rawSignature);

        if (!safeEquals(expected, get(params, "signature"))) {
            throw new InvalidSignatureException();
        }

        boolean success = "0".equals(get(params, "resultCode"))
                || "9000".equals(get(params, "resultCode"));

        return applyResult(
                get(params, "orderId"),
                success,
                parseLong(get(params, "amount")),
                get(params, "transId"),
                get(params, "message")
        );
    }


    // =====================================================
    // VNPAY - TẠO URL THANH TOÁN
    // =====================================================

    private String createVnpayPayUrl(
            String transactionRef,
            long amount,
            String orderInfo,
            String clientIp,
            LocalDateTime deadline
    ) {

        ZonedDateTime now = ZonedDateTime.now(VN_ZONE);

        // Link hết hạn đúng lúc đơn hết hạn thanh toán
        ZonedDateTime expire = deadline
                .atZone(ZoneId.systemDefault())
                .withZoneSameInstant(VN_ZONE);

        Map<String, String> params = new TreeMap<>();
        params.put("vnp_Version", "2.1.0");
        params.put("vnp_Command", "pay");
        params.put("vnp_TmnCode", vnpTmnCode);
        params.put("vnp_Amount", String.valueOf(amount * 100));
        params.put("vnp_CurrCode", "VND");
        params.put("vnp_TxnRef", transactionRef);
        params.put("vnp_OrderInfo", orderInfo);
        params.put("vnp_OrderType", "other");
        params.put("vnp_Locale", "vn");
        params.put("vnp_ReturnUrl", frontendUrl + "/payment/vnpay-return");
        params.put("vnp_IpAddr", normalizeIp(clientIp));
        params.put("vnp_CreateDate", now.format(VNP_DATE));
        params.put("vnp_ExpireDate", expire.format(VNP_DATE));

        StringBuilder hashData = new StringBuilder();
        StringBuilder query = new StringBuilder();

        for (Map.Entry<String, String> entry : params.entrySet()) {

            if (!notBlank(entry.getValue())) {
                continue;
            }

            if (!hashData.isEmpty()) {
                hashData.append('&');
                query.append('&');
            }

            String encodedValue = vnpEncode(entry.getValue());

            hashData.append(entry.getKey()).append('=').append(encodedValue);
            query.append(vnpEncode(entry.getKey())).append('=').append(encodedValue);
        }

        String secureHash =
                hmacHex("HmacSHA512", vnpHashSecret, hashData.toString());

        return vnpPayUrl + "?" + query + "&vnp_SecureHash=" + secureHash;
    }


    // =====================================================
    // VNPAY - XỬ LÝ KẾT QUẢ (return + IPN)
    // =====================================================

    @Transactional(noRollbackFor = AmountMismatchException.class)
    public PaymentResult handleVnpayResult(Map<String, String> params) {

        if (!verifyVnpaySignature(params)) {
            throw new InvalidSignatureException();
        }

        boolean success =
                "00".equals(get(params, "vnp_ResponseCode"))
                        && "00".equals(get(params, "vnp_TransactionStatus"));

        long amount = parseLong(get(params, "vnp_Amount")) / 100;

        return applyResult(
                get(params, "vnp_TxnRef"),
                success,
                amount,
                get(params, "vnp_TransactionNo"),
                success
                        ? "Giao dịch thành công"
                        : "Giao dịch không thành công (mã "
                        + get(params, "vnp_ResponseCode") + ")"
        );
    }

    private boolean verifyVnpaySignature(Map<String, String> params) {

        String received = get(params, "vnp_SecureHash");

        Map<String, String> sorted = new TreeMap<>();

        for (Map.Entry<String, String> entry : params.entrySet()) {

            String key = entry.getKey();

            if (key == null
                    || !key.startsWith("vnp_")
                    || "vnp_SecureHash".equals(key)
                    || "vnp_SecureHashType".equals(key)
                    || !notBlank(entry.getValue())) {
                continue;
            }

            sorted.put(key, entry.getValue());
        }

        StringBuilder hashData = new StringBuilder();

        for (Map.Entry<String, String> entry : sorted.entrySet()) {

            if (!hashData.isEmpty()) {
                hashData.append('&');
            }

            hashData.append(entry.getKey())
                    .append('=')
                    .append(vnpEncode(entry.getValue()));
        }

        String expected =
                hmacHex("HmacSHA512", vnpHashSecret, hashData.toString());

        return safeEquals(expected, received);
    }


    // =====================================================
    // CỔNG GIẢ LẬP - XỬ LÝ KẾT QUẢ (return + IPN)
    // =====================================================

    @Transactional(noRollbackFor = AmountMismatchException.class)
    public PaymentResult handleDemoResult(Map<String, String> params) {

        if (!demoGateway.isEnabled()
                || !DemoGatewayService.verify(params, demoGateway.getSecret())
                || !demoGateway.getMerchantCode().equals(get(params, "merchant"))) {
            throw new InvalidSignatureException();
        }

        boolean success = "00".equals(get(params, "responseCode"));

        return applyResult(
                get(params, "ref"),
                success,
                parseLong(get(params, "amount")),
                get(params, "transactionNo"),
                success
                        ? "Giao dịch thành công (" + get(params, "bankCode") + ")"
                        : "Khách hàng đã hủy giao dịch"
        );
    }

    // Đối soát với cổng giả lập (giống querydr của VNPay)
    private void queryDemo(Payment payment) {

        Map<String, String> result =
                demoGateway.query(payment.getTransactionRef());

        if (!DemoGatewayService.verify(result, demoGateway.getSecret())) {
            return;
        }

        String code = get(result, "responseCode");

        if ("00".equals(code)) {
            applyResult(payment.getTransactionRef(), true,
                    parseLong(get(result, "amount")),
                    get(result, "transactionNo"),
                    "Giao dịch thành công (đối soát)");
        } else if ("24".equals(code)) {
            applyResult(payment.getTransactionRef(), false, 0,
                    get(result, "transactionNo"),
                    "Khách hàng đã hủy giao dịch (đối soát)");
        }
        // 01: chưa thanh toán, 91: cổng không có giao dịch -> giữ nguyên
    }


    // =====================================================
    // CẬP NHẬT TRẠNG THÁI THANH TOÁN
    // =====================================================

    private PaymentResult applyResult(
            String transactionRef,
            boolean success,
            long paidAmount,
            String gatewayTransactionId,
            String message
    ) {

        Payment payment = paymentRepository
                .findByTransactionRef(transactionRef)
                .orElseThrow(PaymentNotFoundException::new);

        return applyToPayment(
                payment,
                success,
                paidAmount,
                gatewayTransactionId,
                message
        );
    }

    private PaymentResult applyToPayment(
            Payment payment,
            boolean success,
            long paidAmount,
            String gatewayTransactionId,
            String message
    ) {

        Order order = payment.getOrder();

        // Đã xử lý rồi (redirect và IPN có thể cùng tới) -> không làm lại
        if (payment.getStatus() == Payment.Status.PAID) {
            return PaymentResult.of(order, payment, true, true);
        }

        long expectedAmount = toVnd(payment.getAmount());

        if (success && paidAmount != expectedAmount) {
            payment.setStatus(Payment.Status.FAILED);
            payment.setGatewayMessage("Số tiền thanh toán không khớp với đơn hàng");
            paymentRepository.save(payment);
            throw new AmountMismatchException();
        }

        payment.setGatewayTransactionId(gatewayTransactionId);
        payment.setGatewayMessage(truncate(message, 255));

        if (success) {
            payment.setStatus(Payment.Status.PAID);
            payment.setPaidAt(LocalDateTime.now());
        } else if (payment.getStatus() == Payment.Status.PENDING) {
            payment.setStatus(Payment.Status.FAILED);
        }

        paymentRepository.save(payment);

        // Tiền về sau khi đơn đã bị hủy (quá hạn...) -> nhân viên cần hoàn tiền
        if (success && order != null && order.getStatus() == Order.Status.CANCELLED) {
            payment.setGatewayMessage(truncate(
                    "Nhận tiền SAU KHI đơn đã hủy - cần hoàn tiền cho khách. " + message,
                    255
            ));
            paymentRepository.save(payment);
            log.warn("Đơn #{} đã hủy nhưng nhận được thanh toán -> cần hoàn tiền", order.getId());
            return PaymentResult.of(order, payment, true, false);
        }

        if (success) {
            notificationService.sendPaymentSuccess(
                    buildMailInfo(order, payment)
            );
        }

        return PaymentResult.of(order, payment, success, false);
    }


    // =====================================================
    // CHUYỂN KHOẢN VIETQR
    // =====================================================

    // Thông tin cho trang chuyển khoản (frontend gọi định kỳ để chờ tiền về)
    @Transactional(readOnly = true)
    public Map<String, Object> getBankTransferInfo(
            Long orderId,
            Authentication authentication
    ) {

        Order order = getOwnedOrder(orderId, authentication);
        Payment payment = order.getPayment();

        if (payment == null || payment.getProvider() != Payment.Provider.BANK_QR) {
            throw new RuntimeException("Đơn hàng này không thanh toán bằng chuyển khoản");
        }

        long amount = toVnd(order.getTotalAmount());
        String content = BankTransferService.transferContent(order.getId());

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("orderId", order.getId());
        info.put("orderStatus", order.getStatus().name());
        info.put("paymentStatus", payment.getStatus().name());
        info.put("amount", amount);
        info.put("content", content);
        info.put("bankId", bankTransfer.getBankId());
        info.put("bankName", bankTransfer.getBankName());
        info.put("accountNo", bankTransfer.getAccountNo());
        info.put("accountName", bankTransfer.normalizedAccountName());
        info.put("qrUrl", bankTransfer.qrImageUrl(amount, content));
        info.put("autoConfirm", bankTransfer.isAutoConfirmEnabled());
        info.put("deadline", getPaymentDeadline(order)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli());
        return info;
    }

    // SePay webhook: có tiền vào tài khoản -> tìm đơn theo nội dung CK
    @Transactional
    public Map<String, Object> handleSepayWebhook(
            String authorizationHeader,
            Map<String, Object> body
    ) {

        if (!bankTransfer.isValidWebhook(authorizationHeader)) {
            throw new InvalidSignatureException();
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);

        String transferType = String.valueOf(body.getOrDefault("transferType", ""));
        String account = body.get("accountNumber") == null ? null : String.valueOf(body.get("accountNumber"));

        if (!"in".equalsIgnoreCase(transferType) || !bankTransfer.isOwnAccount(account)) {
            result.put("message", "Bỏ qua: không phải tiền vào tài khoản cửa hàng");
            return result;
        }

        String content = String.valueOf(body.getOrDefault("content", ""))
                + " " + (body.get("code") == null ? "" : body.get("code"));

        long amount = Math.round(parseDouble(String.valueOf(body.getOrDefault("transferAmount", "0"))));
        String transactionId = "SEPAY-" + body.getOrDefault("id", "")
                + (body.get("referenceCode") == null ? "" : " / " + body.get("referenceCode"));

        String outcome = applyBankTransfer(
                BankTransferService.extractOrderId(content),
                amount,
                transactionId,
                String.valueOf(body.getOrDefault("gateway", "Ngân hàng"))
        );

        result.put("message", outcome);
        return result;
    }

    // Đối soát qua API lịch sử giao dịch SePay
    private void querySepay(Payment payment) {

        Long orderId = payment.getOrder().getId();

        for (BankTransferService.BankTransaction txn : bankTransfer.fetchRecentTransactions()) {

            if (txn.amountIn() <= 0
                    || !orderId.equals(BankTransferService.extractOrderId(txn.content()))) {
                continue;
            }

            applyBankTransfer(
                    orderId,
                    txn.amountIn(),
                    "SEPAY-" + txn.id() + " / " + txn.referenceNumber(),
                    "đối soát SePay"
            );
            return;
        }
    }

    private String applyBankTransfer(
            Long orderId,
            long amount,
            String transactionId,
            String source
    ) {

        if (orderId == null) {
            return "Bỏ qua: nội dung chuyển khoản không có mã đơn";
        }

        Payment payment = paymentRepository.findByOrderId(orderId).orElse(null);

        if (payment == null || payment.getProvider() != Payment.Provider.BANK_QR) {
            return "Bỏ qua: không tìm thấy đơn chuyển khoản #" + orderId;
        }

        if (payment.getStatus() == Payment.Status.PAID) {
            return "Đơn #" + orderId + " đã được xác nhận trước đó";
        }

        long expected = toVnd(payment.getAmount());

        // Chuyển sai số tiền: không tự xác nhận, ghi lại cho nhân viên xử lý
        if (amount != expected) {
            payment.setGatewayMessage(truncate(String.format(
                    "Nhận %,d ₫ (%s) nhưng đơn cần %,d ₫ - nhân viên kiểm tra",
                    amount, transactionId, expected).replace(',', '.'), 255));
            paymentRepository.save(payment);
            log.warn("Đơn #{} chuyển khoản sai số tiền: nhận {}, cần {}", orderId, amount, expected);
            return "Sai số tiền, chờ nhân viên xử lý";
        }

        applyToPayment(
                payment,
                true,
                amount,
                truncate(transactionId, 100),
                "Đã nhận chuyển khoản (" + source + ")"
        );

        return "Đã xác nhận thanh toán đơn #" + orderId;
    }

    // Nhân viên xác nhận đã nhận tiền (khi không dùng SePay / sai số tiền...)
    @Transactional
    public Payment confirmManually(Long orderId, Authentication authentication) {

        Payment payment = paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new RuntimeException("Đơn hàng chưa có thông tin thanh toán"));

        if (payment.getProvider() != Payment.Provider.BANK_QR) {
            throw new RuntimeException("Chỉ xác nhận tay được với đơn chuyển khoản ngân hàng");
        }

        if (payment.getStatus() == Payment.Status.PAID) {
            throw new RuntimeException("Đơn hàng đã được xác nhận thanh toán");
        }

        String staff = authentication != null && authentication.getPrincipal() instanceof User user
                ? user.getEmail()
                : "nhân viên";

        applyToPayment(
                payment,
                true,
                toVnd(payment.getAmount()),
                "MANUAL",
                "Nhân viên " + staff + " xác nhận đã nhận chuyển khoản"
        );

        return payment;
    }

    private static double parseDouble(String value) {
        try {
            return Double.parseDouble(value.trim());
        } catch (Exception e) {
            return -1;
        }
    }


    // =====================================================
    // ĐỐI SOÁT: HỎI LẠI CỔNG THANH TOÁN
    //
    // Dùng khi không nhận được IPN (khách đóng tab, server
    // không public...). Gọi từ:
    // - trang chi tiết đơn hàng (khách mở lại đơn)
    // - job tự hủy đơn quá hạn (trước khi hủy)
    // =====================================================

    @Transactional(noRollbackFor = AmountMismatchException.class)
    public Payment syncOrderPayment(Long orderId, Authentication authentication) {

        Order order = getOwnedOrder(orderId, authentication);

        return syncOrderPayment(order.getId());
    }

    @Transactional(noRollbackFor = AmountMismatchException.class)
    public Payment syncOrderPayment(Long orderId) {

        Payment payment = paymentRepository
                .findByOrderId(orderId)
                .orElse(null);

        if (payment == null
                || !payment.getProvider().isOnline()
                || payment.getStatus() == Payment.Status.PAID
                || !notBlank(payment.getTransactionRef())
                || !isProviderEnabled(payment.getProvider())) {
            return payment;
        }

        try {
            switch (payment.getProvider()) {
                case DEMO -> queryDemo(payment);
                case BANK_QR -> querySepay(payment);
                case VNPAY -> queryVnpay(payment);
                case MOMO, MOMO_ATM -> queryMomo(payment);
                default -> {
                }
            }
        } catch (AmountMismatchException e) {
            throw e;
        } catch (RuntimeException e) {
            // Lỗi mạng / cổng bảo trì: giữ nguyên trạng thái, lần sau hỏi lại
            log.warn("Đối soát thanh toán đơn #{} thất bại: {}", orderId, e.getMessage());
        }

        return payment;
    }

    // VNPay querydr: https://sandbox.vnpayment.vn/apis/docs/truy-van-hoan-tien/querydr&refund.html
    private void queryVnpay(Payment payment) {

        String ref = payment.getTransactionRef();
        String requestId = "Q" + System.currentTimeMillis();
        String createDate = ZonedDateTime.now(VN_ZONE).format(VNP_DATE);
        String transactionDate = refCreatedAt(ref).format(VNP_DATE);
        String ipAddr = "127.0.0.1";
        String orderInfo = "Truy van giao dich " + ref;

        String hashData = String.join("|",
                requestId,
                "2.1.0",
                "querydr",
                vnpTmnCode,
                ref,
                transactionDate,
                createDate,
                ipAddr,
                orderInfo
        );

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("vnp_RequestId", requestId);
        body.put("vnp_Version", "2.1.0");
        body.put("vnp_Command", "querydr");
        body.put("vnp_TmnCode", vnpTmnCode);
        body.put("vnp_TxnRef", ref);
        body.put("vnp_OrderInfo", orderInfo);
        body.put("vnp_TransactionDate", transactionDate);
        body.put("vnp_CreateDate", createDate);
        body.put("vnp_IpAddr", ipAddr);
        body.put("vnp_SecureHash", hmacHex("HmacSHA512", vnpHashSecret, hashData));

        // Gọi trực tiếp tới VNPay qua HTTPS nên tin cậy phản hồi
        JsonNode json = postJson(vnpApiUrl, body, "VNPay");

        String responseCode = json.path("vnp_ResponseCode").asText("");
        String txnStatus = json.path("vnp_TransactionStatus").asText("");

        if (!"00".equals(responseCode)) {
            // 91: VNPay chưa ghi nhận giao dịch (khách chưa thanh toán)
            return;
        }

        if ("00".equals(txnStatus)) {
            applyResult(
                    ref,
                    true,
                    parseLong(json.path("vnp_Amount").asText("")) / 100,
                    json.path("vnp_TransactionNo").asText(""),
                    "Giao dịch thành công (đối soát)"
            );
        } else if ("02".equals(txnStatus)) {
            applyResult(ref, false, 0, json.path("vnp_TransactionNo").asText(""),
                    "Giao dịch lỗi (đối soát)");
        }
        // Trạng thái khác (01 đang xử lý...): chờ lần sau
    }

    // MoMo query: https://developers.momo.vn/v3/docs/payment/api/payment-api/query
    private void queryMomo(Payment payment) {

        String ref = payment.getTransactionRef();
        String requestId = "Q" + System.currentTimeMillis();

        String raw = "accessKey=" + momoAccessKey
                + "&orderId=" + ref
                + "&partnerCode=" + momoPartnerCode
                + "&requestId=" + requestId;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", momoPartnerCode);
        body.put("requestId", requestId);
        body.put("orderId", ref);
        body.put("lang", "vi");
        body.put("signature", hmacHex("HmacSHA256", momoSecretKey, raw));

        String queryUrl = momoEndpoint.replace("/create", "/query");

        JsonNode json = postJson(queryUrl, body, "MoMo");

        int resultCode = json.path("resultCode").asInt(-1);

        if (resultCode == 0 || resultCode == 9000) {
            applyResult(
                    ref,
                    true,
                    json.path("amount").asLong(-1),
                    json.path("transId").asText(""),
                    "Giao dịch thành công (đối soát)"
            );
        }
        // 1000: đang chờ khách xác nhận; mã lỗi khác: không đổi trạng thái
    }

    private JsonNode postJson(String url, Map<String, Object> body, String gatewayName) {

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(body),
                            StandardCharsets.UTF_8
                    ))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            String text = response.body() == null ? "" : response.body().trim();

            if (!text.startsWith("{")) {
                throw new RuntimeException(
                        gatewayName + " trả về HTTP " + response.statusCode()
                );
            }

            return objectMapper.readTree(text);

        } catch (RuntimeException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Không thể kết nối tới " + gatewayName);
        } catch (Exception e) {
            throw new RuntimeException(
                    "Không thể kết nối tới " + gatewayName + ": " + e.getMessage()
            );
        }
    }

    // Mã giao dịch dạng SS{orderId}T{millis} -> thời điểm tạo giao dịch
    private static ZonedDateTime refCreatedAt(String ref) {
        try {
            long millis = Long.parseLong(ref.substring(ref.lastIndexOf('T') + 1));
            return java.time.Instant.ofEpochMilli(millis).atZone(VN_ZONE);
        } catch (Exception e) {
            return ZonedDateTime.now(VN_ZONE);
        }
    }

    public PaymentNotificationService.OrderMailInfo buildMailInfo(Order order, Payment payment) {

        String email = null;
        String name = order.getShippingName();

        if (order.getCustomer() != null && order.getCustomer().getUser() != null) {
            email = order.getCustomer().getUser().getEmail();
            if (name == null || name.isBlank()) {
                name = order.getCustomer().getUser().getFullName();
            }
        }

        return new PaymentNotificationService.OrderMailInfo(
                email,
                name == null || name.isBlank() ? "quý khách" : name,
                order.getId(),
                order.getTotalAmount(),
                providerLabel(payment == null ? null : payment.getProvider())
        );
    }

    private static String providerLabel(Payment.Provider provider) {
        if (provider == null) {
            return "Thanh toán khi nhận hàng";
        }
        return switch (provider) {
            case COD -> "Thanh toán khi nhận hàng";
            case MOMO -> "Ví MoMo";
            case MOMO_ATM -> "Thẻ ATM / Internet Banking (MoMo)";
            case VNPAY -> "VNPay";
            case DEMO -> "Cổng thanh toán giả lập (Demo)";
            case BANK_QR -> "Chuyển khoản ngân hàng (VietQR)";
        };
    }


    // =====================================================
    // HỦY ĐƠN -> CẬP NHẬT PAYMENT (gọi từ OrderService)
    // =====================================================

    public boolean isOrderPaid(Long orderId) {

        return paymentRepository
                .findByOrderId(orderId)
                .map(p -> p.getStatus() == Payment.Status.PAID)
                .orElse(false);
    }

    public void markCancelled(Long orderId) {

        paymentRepository.findByOrderId(orderId).ifPresent(payment -> {
            if (payment.getStatus() != Payment.Status.PAID) {
                payment.setStatus(Payment.Status.CANCELLED);
                paymentRepository.save(payment);
            }
        });
    }


    // =====================================================
    // HELPER
    // =====================================================

    private Order getOwnedOrder(Long orderId, Authentication authentication) {

        if (authentication == null
                || !(authentication.getPrincipal() instanceof User user)) {
            throw new RuntimeException("Bạn chưa đăng nhập");
        }

        Customer customer = customerRepository
                .findByUserId(user.getId())
                .orElseThrow(() -> new RuntimeException(
                        "Không tìm thấy thông tin khách hàng"
                ));

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException(
                        "Không tìm thấy đơn hàng"
                ));

        if (order.getCustomer() == null
                || !customer.getId().equals(order.getCustomer().getId())) {
            throw new RuntimeException(
                    "Bạn không có quyền thanh toán đơn hàng này"
            );
        }

        return order;
    }

    private void validateAmount(Payment.Provider provider, long amount) {

        long min;
        long max;

        switch (provider) {
            case MOMO -> { min = MOMO_WALLET_MIN; max = MOMO_MAX; }
            case MOMO_ATM -> { min = MOMO_ATM_MIN; max = MOMO_MAX; }
            case VNPAY -> { min = VNPAY_MIN; max = VNPAY_MAX; }
            default -> { return; }
        }

        if (amount < min || amount > max) {
            throw new RuntimeException(
                    String.format(
                            "Số tiền thanh toán qua phương thức này phải từ %,d ₫ đến %,d ₫",
                            min,
                            max
                    ).replace(',', '.')
            );
        }
    }

    private static long toVnd(BigDecimal amount) {
        if (amount == null) {
            return 0L;
        }
        return amount.setScale(0, RoundingMode.HALF_UP).longValue();
    }

    private static String hmacHex(String algorithm, String key, String data) {

        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(
                    key.getBytes(StandardCharsets.UTF_8),
                    algorithm
            ));

            byte[] bytes = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(bytes);

        } catch (Exception e) {
            throw new RuntimeException("Không thể tạo chữ ký thanh toán", e);
        }
    }

    // VNPay mẫu chính thức encode theo US-ASCII (khoảng trắng -> '+')
    private static String vnpEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.US_ASCII);
    }

    private static boolean safeEquals(String expected, String received) {

        if (received == null) {
            return false;
        }

        return MessageDigest.isEqual(
                expected.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
                received.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String normalizeIp(String ip) {

        if (ip == null || ip.isBlank()
                || "0:0:0:0:0:0:0:1".equals(ip)
                || "::1".equals(ip)) {
            return "127.0.0.1";
        }

        int comma = ip.indexOf(',');
        return comma > 0 ? ip.substring(0, comma).trim() : ip;
    }

    private static String get(Map<String, String> params, String key) {
        String value = params.get(key);
        return value == null ? "" : value;
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (Exception e) {
            return -1L;
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }


    // =====================================================
    // KẾT QUẢ / LỖI
    // =====================================================

    public record PaymentResult(
            Long orderId,
            boolean success,
            boolean alreadyProcessed,
            String provider,
            String paymentStatus,
            BigDecimal amount,
            String message
    ) {
        static PaymentResult of(
                Order order,
                Payment payment,
                boolean success,
                boolean alreadyProcessed
        ) {
            return new PaymentResult(
                    order != null ? order.getId() : null,
                    success,
                    alreadyProcessed,
                    payment.getProvider().name(),
                    payment.getStatus().name(),
                    payment.getAmount(),
                    payment.getGatewayMessage()
            );
        }
    }

    public static class InvalidSignatureException extends RuntimeException {
        public InvalidSignatureException() {
            super("Chữ ký thanh toán không hợp lệ");
        }
    }

    public static class PaymentNotFoundException extends RuntimeException {
        public PaymentNotFoundException() {
            super("Không tìm thấy giao dịch thanh toán");
        }
    }

    public static class AmountMismatchException extends RuntimeException {
        public AmountMismatchException() {
            super("Số tiền thanh toán không khớp với đơn hàng");
        }
    }
}
