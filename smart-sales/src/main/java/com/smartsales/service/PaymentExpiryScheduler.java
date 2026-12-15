package com.smartsales.service;

import com.smartsales.entity.Order;
import com.smartsales.entity.Payment;
import com.smartsales.repository.OrderRepository;
import com.smartsales.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;

// =====================================================
// TỰ HỦY ĐƠN THANH TOÁN ONLINE QUÁ HẠN
//
// Giống các sàn TMĐT: đơn online không thanh toán trong
// payment.timeout-minutes phút sẽ bị hủy, hàng trả về kho.
//
// Trước khi hủy luôn hỏi lại cổng thanh toán (đối soát) để
// không hủy nhầm đơn khách đã trả tiền nhưng IPN bị lỡ.
// =====================================================
@Component
public class PaymentExpiryScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(PaymentExpiryScheduler.class);

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final PaymentService paymentService;
    private final OrderService orderService;
    private final PaymentNotificationService notificationService;

    public PaymentExpiryScheduler(
            PaymentRepository paymentRepository,
            OrderRepository orderRepository,
            PaymentService paymentService,
            OrderService orderService,
            PaymentNotificationService notificationService
    ) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.paymentService = paymentService;
        this.orderService = orderService;
        this.notificationService = notificationService;
    }

    @Scheduled(
            initialDelayString = "${payment.expiry-initial-delay-ms:30000}",
            fixedDelayString = "${payment.expiry-check-ms:60000}"
    )
    public void cancelExpiredOrders() {

        LocalDateTime cutoff = LocalDateTime.now()
                .minusMinutes(paymentService.getTimeoutMinutes());

        List<Long> orderIds = paymentRepository.findUnpaidOrderIds(
                Order.Status.PENDING,
                EnumSet.of(
                        Payment.Provider.MOMO,
                        Payment.Provider.MOMO_ATM,
                        Payment.Provider.VNPAY,
                        Payment.Provider.DEMO,
                        Payment.Provider.BANK_QR
                ),
                EnumSet.of(
                        Payment.Status.PENDING,
                        Payment.Status.FAILED
                ),
                cutoff
        );

        for (Long orderId : orderIds) {

            try {

                // 1. Đối soát lần cuối với cổng thanh toán
                Payment payment = paymentService.syncOrderPayment(orderId);

                if (payment != null && payment.getStatus() == Payment.Status.PAID) {
                    log.info("Đơn #{} đã được thanh toán (phát hiện khi đối soát)", orderId);
                    continue;
                }

                // 2. Hủy đơn, trả hàng về kho
                if (orderService.cancelExpiredUnpaidOrder(orderId)) {

                    log.info("Đã tự hủy đơn #{} do quá hạn thanh toán", orderId);

                    orderRepository.findById(orderId).ifPresent(order ->
                            notificationService.sendOrderExpired(
                                    paymentService.buildMailInfo(order, order.getPayment()),
                                    paymentService.getTimeoutMinutes()
                            )
                    );
                }

            } catch (Exception e) {
                log.warn("Không thể xử lý đơn quá hạn #{}: {}", orderId, e.getMessage());
            }
        }
    }
}
