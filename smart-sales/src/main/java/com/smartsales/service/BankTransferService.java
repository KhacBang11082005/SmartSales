package com.smartsales.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// =====================================================
// CHUYỂN KHOẢN NGÂN HÀNG (VietQR) + SePay
//
// - Tạo mã VietQR động: đúng số tiền + nội dung riêng mỗi đơn
//   (ảnh QR từ https://img.vietqr.io, không cần đăng ký)
// - SePay theo dõi biến động số dư tài khoản của shop:
//     + Webhook: có tiền vào -> SePay gọi về backend (như IPN)
//     + API lịch sử giao dịch: dùng để đối soát khi lỡ webhook
//
// Lớp này chỉ lo phần "nói chuyện với ngân hàng / SePay".
// Cập nhật đơn hàng nằm ở PaymentService.
// =====================================================
@Service
public class BankTransferService {

    // Nội dung chuyển khoản: SS + mã đơn, ví dụ SS123
    public static final String CONTENT_PREFIX = "SS";

    private static final Pattern CONTENT_PATTERN =
            Pattern.compile(CONTENT_PREFIX + "(\\d+)", Pattern.CASE_INSENSITIVE);

    // Mã ngân hàng theo VietQR: VCB, MB, TCB, BIDV, ICB, ACB... hoặc mã BIN
    @Value("${bank.qr.bank-id:}")
    private String bankId;

    @Value("${bank.qr.bank-name:}")
    private String bankName;

    @Value("${bank.qr.account-no:}")
    private String accountNo;

    @Value("${bank.qr.account-name:}")
    private String accountName;

    // API key bạn tự đặt khi tạo webhook trên SePay
    @Value("${sepay.webhook-api-key:}")
    private String webhookApiKey;

    // API token tạo trong SePay (Cấu hình công ty > API Access)
    @Value("${sepay.api-token:}")
    private String apiToken;

    @Value("${sepay.api-url:https://my.sepay.vn/userapi/transactions/list}")
    private String apiUrl;

    private final HttpClient httpClient =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();

    private final ObjectMapper objectMapper = new ObjectMapper();


    public boolean isEnabled() {
        return notBlank(bankId) && notBlank(accountNo);
    }

    public boolean isAutoConfirmEnabled() {
        return notBlank(webhookApiKey) || notBlank(apiToken);
    }

    public static String transferContent(Long orderId) {
        return CONTENT_PREFIX + orderId;
    }

    // Tìm mã đơn trong nội dung chuyển khoản (ngân hàng có thể thêm chữ khác)
    public static Long extractOrderId(String content) {

        if (content == null) {
            return null;
        }

        Matcher matcher = CONTENT_PATTERN.matcher(content.replace(" ", ""));

        Long found = null;

        while (matcher.find()) {
            try {
                found = Long.parseLong(matcher.group(1));
            } catch (NumberFormatException ignored) {
                // số quá dài, bỏ qua
            }
        }

        return found;
    }

    public String qrImageUrl(long amount, String content) {

        return "https://img.vietqr.io/image/"
                + enc(bankId) + "-" + enc(accountNo) + "-compact2.png"
                + "?amount=" + amount
                + "&addInfo=" + enc(content)
                + "&accountName=" + enc(normalizedAccountName());
    }

    public String getBankId() {
        return bankId;
    }

    public String getBankName() {
        return notBlank(bankName) ? bankName : bankId;
    }

    public String getAccountNo() {
        return accountNo;
    }

    public String normalizedAccountName() {

        if (accountName == null) {
            return "";
        }

        // VietQR yêu cầu tên in hoa, không dấu
        String noAccent = Normalizer.normalize(accountName, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');

        return noAccent.toUpperCase(Locale.ROOT).trim();
    }


    // =====================================================
    // WEBHOOK SEPAY
    //
    // SePay gửi header: Authorization: Apikey <API_KEY>
    // =====================================================

    public boolean isValidWebhook(String authorizationHeader) {

        if (!notBlank(webhookApiKey) || authorizationHeader == null) {
            return false;
        }

        String expected = "Apikey " + webhookApiKey;

        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                authorizationHeader.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    public boolean isOwnAccount(String account) {
        // Một số cấu hình SePay không gửi accountNumber -> chấp nhận
        return account == null || account.isBlank() || account.trim().equals(accountNo);
    }


    // =====================================================
    // API LỊCH SỬ GIAO DỊCH SEPAY (đối soát)
    // =====================================================

    public record BankTransaction(
            String id,
            long amountIn,
            String content,
            String referenceNumber,
            String accountNumber
    ) {
    }

    public List<BankTransaction> fetchRecentTransactions() {

        if (!notBlank(apiToken)) {
            return List.of();
        }

        try {
            String url = apiUrl
                    + "?account_number=" + enc(accountNo)
                    + "&limit=100";

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + apiToken)
                    .header("Content-Type", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

            String text = response.body() == null ? "" : response.body().trim();

            if (response.statusCode() != 200 || !text.startsWith("{")) {
                throw new RuntimeException("SePay trả về HTTP " + response.statusCode());
            }

            JsonNode root = objectMapper.readTree(text);
            List<BankTransaction> list = new ArrayList<>();

            for (JsonNode item : root.path("transactions")) {
                list.add(new BankTransaction(
                        item.path("id").asText(""),
                        Math.round(item.path("amount_in").asDouble(0)),
                        item.path("transaction_content").asText(""),
                        item.path("reference_number").asText(""),
                        item.path("account_number").asText("")
                ));
            }

            return list;

        } catch (RuntimeException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Không thể kết nối SePay");
        } catch (Exception e) {
            throw new RuntimeException("Không thể kết nối SePay: " + e.getMessage());
        }
    }


    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8)
                .replace("+", "%20");
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
