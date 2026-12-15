-- =====================================================
-- THANH TOÁN ONLINE (MoMo / VNPay)
--
-- Mở rộng bảng payments có sẵn để lưu thông tin giao dịch
-- với cổng thanh toán. Chạy 1 lần trên database smart_sales.
-- =====================================================

USE smart_sales;

ALTER TABLE payments
    MODIFY COLUMN payment_status ENUM(
        'PENDING',
        'PAID',
        'FAILED',
        'REFUNDED',
        'CANCELLED'
    ) DEFAULT 'PENDING',

    -- Cổng / hình thức: COD, MOMO, MOMO_ATM, VNPAY
    ADD COLUMN provider VARCHAR(20) NOT NULL DEFAULT 'COD',

    -- Mã giao dịch gửi sang cổng thanh toán (mỗi lần thanh toán lại sẽ đổi)
    ADD COLUMN transaction_ref VARCHAR(100) NULL,

    -- Mã giao dịch do MoMo / VNPay trả về
    ADD COLUMN gateway_transaction_id VARCHAR(100) NULL,

    -- Thông báo kết quả từ cổng thanh toán
    ADD COLUMN gateway_message VARCHAR(255) NULL,

    ADD COLUMN created_at TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP NULL DEFAULT NULL,

    ADD UNIQUE KEY uk_payments_transaction_ref (transaction_ref);
