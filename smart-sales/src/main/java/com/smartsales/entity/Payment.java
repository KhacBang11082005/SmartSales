package com.smartsales.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// =====================================================
// THANH TOÁN CỦA ĐƠN HÀNG
//
// Mỗi đơn hàng có đúng 1 bản ghi payment.
// =====================================================
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    @JsonIgnore
    private Order order;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false)
    private Method method = Method.CASH;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status")
    private Status status = Status.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private Provider provider = Provider.COD;

    @Column(name = "transaction_ref", length = 100, unique = true)
    @JsonIgnore
    private String transactionRef;

    @Column(name = "gateway_transaction_id", length = 100)
    private String gatewayTransactionId;

    @Column(name = "gateway_message", length = 255)
    private String gatewayMessage;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;


    // =====================================================
    // ENUMS
    // =====================================================

    // Khớp với ENUM payment_method trong database
    public enum Method {
        CASH,
        BANK_TRANSFER,
        CREDIT_CARD,
        E_WALLET
    }

    public enum Status {
        PENDING,
        PAID,
        FAILED,
        REFUNDED,
        CANCELLED
    }

    // Hình thức khách chọn khi đặt hàng
    public enum Provider {

        COD(Method.CASH, false),           // Thanh toán khi nhận hàng
        MOMO(Method.E_WALLET, true),       // Ví MoMo (quét QR / app)
        MOMO_ATM(Method.BANK_TRANSFER, true), // Thẻ ATM nội địa qua cổng MoMo
        VNPAY(Method.BANK_TRANSFER, true), // QR ngân hàng / thẻ qua VNPay
        DEMO(Method.BANK_TRANSFER, true),  // Cổng thanh toán giả lập (demo)
        BANK_QR(Method.BANK_TRANSFER, true); // Chuyển khoản VietQR (tự xác nhận qua SePay)

        private final Method method;
        private final boolean online;

        Provider(Method method, boolean online) {
            this.method = method;
            this.online = online;
        }

        public Method getMethod() {
            return method;
        }

        public boolean isOnline() {
            return online;
        }
    }


    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }


    // =====================================================
    // GETTER / SETTER
    // =====================================================

    public Long getId() {
        return id;
    }

    public Order getOrder() {
        return order;
    }

    public void setOrder(Order order) {
        this.order = order;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public Method getMethod() {
        return method;
    }

    public void setMethod(Method method) {
        this.method = method;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public Provider getProvider() {
        return provider;
    }

    public void setProvider(Provider provider) {
        this.provider = provider;
        this.method = provider.getMethod();
    }

    public String getTransactionRef() {
        return transactionRef;
    }

    public void setTransactionRef(String transactionRef) {
        this.transactionRef = transactionRef;
    }

    public String getGatewayTransactionId() {
        return gatewayTransactionId;
    }

    public void setGatewayTransactionId(String gatewayTransactionId) {
        this.gatewayTransactionId = gatewayTransactionId;
    }

    public String getGatewayMessage() {
        return gatewayMessage;
    }

    public void setGatewayMessage(String gatewayMessage) {
        this.gatewayMessage = gatewayMessage;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(LocalDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
