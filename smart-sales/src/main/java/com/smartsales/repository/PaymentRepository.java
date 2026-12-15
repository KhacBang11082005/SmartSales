package com.smartsales.repository;

import com.smartsales.entity.Order;
import com.smartsales.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByOrderId(Long orderId);

    Optional<Payment> findByTransactionRef(String transactionRef);

    // Đơn online đang chờ thanh toán, đặt trước thời điểm cutoff
    @Query("""
            select p.order.id from Payment p
            where p.order.status = :orderStatus
              and p.provider in :providers
              and p.status in :statuses
              and p.order.orderDate < :cutoff
            """)
    List<Long> findUnpaidOrderIds(
            @Param("orderStatus") Order.Status orderStatus,
            @Param("providers") Collection<Payment.Provider> providers,
            @Param("statuses") Collection<Payment.Status> statuses,
            @Param("cutoff") LocalDateTime cutoff
    );
}
