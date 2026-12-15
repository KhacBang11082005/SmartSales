package com.smartsales.service;

import com.smartsales.entity.Customer;
import com.smartsales.entity.Order;
import com.smartsales.entity.Payment;
import com.smartsales.entity.User;
import com.smartsales.repository.CustomerRepository;
import com.smartsales.repository.OrderRepository;
import com.smartsales.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PaymentServiceTest {

    private static final String SECRET = "TESTSECRETKEY123";

    private PaymentRepository paymentRepository;
    private OrderRepository orderRepository;
    private CustomerRepository customerRepository;
    private PaymentNotificationService notificationService;
    private PaymentService service;

    private Order order;
    private Payment payment;
    private Authentication auth;

    @BeforeEach
    void setUp() {

        paymentRepository = mock(PaymentRepository.class);
        orderRepository = mock(OrderRepository.class);
        customerRepository = mock(CustomerRepository.class);
        notificationService = mock(PaymentNotificationService.class);

        service = new PaymentService(
                paymentRepository, orderRepository, customerRepository, notificationService,
                mock(DemoGatewayService.class),
                mock(BankTransferService.class)
        );

        ReflectionTestUtils.setField(service, "frontendUrl", "http://localhost:5173");
        ReflectionTestUtils.setField(service, "backendUrl", "http://localhost:8080");
        ReflectionTestUtils.setField(service, "momoEndpoint", "https://test-payment.momo.vn/v2/gateway/api/create");
        ReflectionTestUtils.setField(service, "momoPartnerCode", "MOMOTEST");
        ReflectionTestUtils.setField(service, "momoAccessKey", "ACCESS");
        ReflectionTestUtils.setField(service, "momoSecretKey", SECRET);
        ReflectionTestUtils.setField(service, "vnpPayUrl", "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html");
        ReflectionTestUtils.setField(service, "vnpTmnCode", "TESTTMN1");
        ReflectionTestUtils.setField(service, "vnpHashSecret", SECRET);
        ReflectionTestUtils.setField(service, "timeoutMinutes", 15L);

        User user = new User();
        user.setId(7L);
        Customer customer = new Customer();
        customer.setId(3L);
        customer.setUser(user);

        order = new Order();
        order.setId(101L);
        order.setCustomer(customer);
        order.setStatus(Order.Status.PENDING);
        order.setOrderDate(LocalDateTime.now());
        order.setTotalAmount(new BigDecimal("250000.00"));

        payment = new Payment();
        payment.setOrder(order);
        payment.setProvider(Payment.Provider.VNPAY);
        payment.setAmount(order.getTotalAmount());
        order.setPayment(payment);

        auth = new UsernamePasswordAuthenticationToken(user, null, List.of());

        when(customerRepository.findByUserId(7L)).thenReturn(Optional.of(customer));
        when(orderRepository.findById(101L)).thenReturn(Optional.of(order));
        when(paymentRepository.findByOrderId(101L)).thenReturn(Optional.of(payment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
        when(paymentRepository.findByTransactionRef(any()))
                .thenAnswer(i -> i.getArgument(0).equals(payment.getTransactionRef())
                        ? Optional.of(payment) : Optional.empty());
    }


    // ---------------------------------------------------------
    // VNPay
    // ---------------------------------------------------------

    @Test
    void vnpayUrlHasValidSignatureAndAmountTimes100() throws Exception {

        String url = service.createPaymentUrl(101L, Payment.Provider.VNPAY, auth, "0:0:0:0:0:0:0:1");
        Map<String, String> params = parseQuery(url);

        assertEquals("25000000", params.get("vnp_Amount"));
        assertEquals("TESTTMN1", params.get("vnp_TmnCode"));
        assertEquals("127.0.0.1", params.get("vnp_IpAddr"));
        assertEquals(payment.getTransactionRef(), params.get("vnp_TxnRef"));
        assertTrue(params.get("vnp_ReturnUrl").endsWith("/payment/vnpay-return"));

        // Tự tính lại chữ ký độc lập (giống code mẫu VNPay)
        String received = params.remove("vnp_SecureHash");
        assertEquals(hmac512(buildVnpHashData(params)), received);
    }

    @Test
    void vnpayReturnSuccessMarksPaidAndSendsEmail() throws Exception {

        String ref = startVnpay();
        Map<String, String> ret = vnpayReturn(ref, "25000000", "00", "00");

        PaymentService.PaymentResult result = service.handleVnpayResult(ret);

        assertTrue(result.success());
        assertEquals(Payment.Status.PAID, payment.getStatus());
        assertNotNull(payment.getPaidAt());
        assertEquals("14512345", payment.getGatewayTransactionId());
        verify(notificationService, times(1)).sendPaymentSuccess(any());

        // IPN tới sau -> không xử lý lại, không gửi mail lần 2
        PaymentService.PaymentResult again = service.handleVnpayResult(ret);
        assertTrue(again.alreadyProcessed());
        verify(notificationService, times(1)).sendPaymentSuccess(any());
    }

    @Test
    void vnpayReturnCancelledByCustomerMarksFailed() throws Exception {

        String ref = startVnpay();

        PaymentService.PaymentResult result =
                service.handleVnpayResult(vnpayReturn(ref, "25000000", "24", "02"));

        assertFalse(result.success());
        assertEquals(Payment.Status.FAILED, payment.getStatus());
        verify(notificationService, never()).sendPaymentSuccess(any());
    }

    @Test
    void vnpayTamperedParamsRejected() throws Exception {

        String ref = startVnpay();
        Map<String, String> ret = vnpayReturn(ref, "25000000", "00", "00");
        ret.put("vnp_Amount", "100");  // sửa số tiền sau khi ký

        assertThrows(PaymentService.InvalidSignatureException.class,
                () -> service.handleVnpayResult(ret));
        assertEquals(Payment.Status.PENDING, payment.getStatus());
    }

    @Test
    void vnpayWrongAmountRejectedEvenWithValidSignature() throws Exception {

        String ref = startVnpay();

        assertThrows(PaymentService.AmountMismatchException.class,
                () -> service.handleVnpayResult(vnpayReturn(ref, "100", "00", "00")));
        assertEquals(Payment.Status.FAILED, payment.getStatus());
    }


    // ---------------------------------------------------------
    // MoMo
    // ---------------------------------------------------------

    @Test
    void momoReturnSignatureVerified() {

        payment.setProvider(Payment.Provider.MOMO);
        payment.setTransactionRef("SS101T1700000000000");

        Map<String, String> p = new HashMap<>();
        p.put("partnerCode", "MOMOTEST");
        p.put("orderId", "SS101T1700000000000");
        p.put("requestId", "SS101T1700000000000");
        p.put("amount", "250000");
        p.put("orderInfo", "Thanh toan don hang SmartSales #101");
        p.put("orderType", "momo_wallet");
        p.put("transId", "4088878653");
        p.put("resultCode", "0");
        p.put("message", "Thành công.");
        p.put("payType", "qr");
        p.put("responseTime", "1700000001000");
        p.put("extraData", "");

        String raw = "accessKey=ACCESS&amount=250000&extraData=&message=Thành công."
                + "&orderId=SS101T1700000000000&orderInfo=Thanh toan don hang SmartSales #101"
                + "&orderType=momo_wallet&partnerCode=MOMOTEST&payType=qr"
                + "&requestId=SS101T1700000000000&responseTime=1700000001000&resultCode=0&transId=4088878653";
        p.put("signature", hmac("HmacSHA256", raw));

        assertTrue(service.handleMomoResult(p).success());
        assertEquals(Payment.Status.PAID, payment.getStatus());

        p.put("resultCode", "1006"); // sửa kết quả -> sai chữ ký
        payment.setStatus(Payment.Status.PENDING);
        assertThrows(PaymentService.InvalidSignatureException.class,
                () -> service.handleMomoResult(p));
    }


    // ---------------------------------------------------------
    // Hạn thanh toán / quyền
    // ---------------------------------------------------------

    @Test
    void expiredOrderCannotCreatePaymentLink() {

        order.setOrderDate(LocalDateTime.now().minusMinutes(20));

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.createPaymentUrl(101L, Payment.Provider.VNPAY, auth, "1.2.3.4"));
        assertTrue(e.getMessage().contains("quá hạn"));
    }

    @Test
    void otherCustomerCannotPay() {

        User stranger = new User();
        stranger.setId(99L);
        Customer other = new Customer();
        other.setId(55L);
        when(customerRepository.findByUserId(99L)).thenReturn(Optional.of(other));

        Authentication strangerAuth =
                new UsernamePasswordAuthenticationToken(stranger, null, List.of());

        assertThrows(RuntimeException.class,
                () -> service.createPaymentUrl(101L, Payment.Provider.VNPAY, strangerAuth, "1.2.3.4"));
    }

    @Test
    void awaitingPaymentRules() {

        assertTrue(PaymentService.isAwaitingPayment(order, payment));

        payment.setStatus(Payment.Status.PAID);
        assertFalse(PaymentService.isAwaitingPayment(order, payment));

        payment.setStatus(Payment.Status.PENDING);
        payment.setProvider(Payment.Provider.COD);
        assertFalse(PaymentService.isAwaitingPayment(order, payment));
    }


    // ---------------------------------------------------------
    // Helper: mô phỏng VNPay độc lập với code đang test
    // ---------------------------------------------------------

    private String startVnpay() {
        service.createPaymentUrl(101L, Payment.Provider.VNPAY, auth, "1.2.3.4");
        return payment.getTransactionRef();
    }

    private Map<String, String> vnpayReturn(String ref, String amount, String responseCode, String status)
            throws Exception {

        Map<String, String> p = new TreeMap<>();
        p.put("vnp_Amount", amount);
        p.put("vnp_BankCode", "NCB");
        p.put("vnp_BankTranNo", "VNP14512345");
        p.put("vnp_CardType", "ATM");
        p.put("vnp_OrderInfo", "Thanh toan don hang SmartSales #101");
        p.put("vnp_PayDate", "20261209153000");
        p.put("vnp_ResponseCode", responseCode);
        p.put("vnp_TmnCode", "TESTTMN1");
        p.put("vnp_TransactionNo", "14512345");
        p.put("vnp_TransactionStatus", status);
        p.put("vnp_TxnRef", ref);

        Map<String, String> result = new HashMap<>(p);
        result.put("vnp_SecureHashType", "HmacSHA512");
        result.put("vnp_SecureHash", hmac512(buildVnpHashData(p)));
        return result;
    }

    private static String buildVnpHashData(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : new TreeMap<>(params).entrySet()) {
            if (sb.length() > 0) sb.append('&');
            sb.append(e.getKey()).append('=')
                    .append(java.net.URLEncoder.encode(e.getValue(), StandardCharsets.US_ASCII));
        }
        return sb.toString();
    }

    private static Map<String, String> parseQuery(String url) {
        Map<String, String> map = new TreeMap<>();
        for (String pair : URI.create(url).getRawQuery().split("&")) {
            int i = pair.indexOf('=');
            map.put(URLDecoder.decode(pair.substring(0, i), StandardCharsets.US_ASCII),
                    URLDecoder.decode(pair.substring(i + 1), StandardCharsets.US_ASCII));
        }
        return map;
    }

    private static String hmac512(String data) throws Exception {
        return hmac("HmacSHA512", data);
    }

    private static String hmac(String alg, String data) {
        try {
            Mac mac = Mac.getInstance(alg);
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), alg));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
