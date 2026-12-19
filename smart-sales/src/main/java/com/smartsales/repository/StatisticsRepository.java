package com.smartsales.repository;

import com.smartsales.dto.TopProductStatistics;
import com.smartsales.entity.Order;
import com.smartsales.entity.OrderDetail;
import com.smartsales.entity.Product;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface StatisticsRepository extends Repository<Order, Long> {

    // Tổng số đơn hàng
    @Query("""
            SELECT COUNT(o)
            FROM Order o
            """)
    Long countTotalOrders();

    // Tổng số đơn đã hoàn thành
    @Query("""
            SELECT COUNT(o)
            FROM Order o
            WHERE o.status = :status
            """)
    Long countOrdersByStatus(Order.Status status);

    // Tổng doanh thu của các đơn hoàn thành
    @Query("""
            SELECT COALESCE(SUM(o.totalAmount), 0)
            FROM Order o
            WHERE o.status = com.smartsales.entity.Order.Status.COMPLETED
            """)
    BigDecimal getTotalRevenue();

    // Tổng số sản phẩm đã bán
    @Query("""
            SELECT COALESCE(SUM(od.quantity), 0)
            FROM OrderDetail od
            WHERE od.order.status =
                  com.smartsales.entity.Order.Status.COMPLETED
            """)
    Long getTotalProductsSold();
    // Top các sản phẩm bán chạy
    @Query("""
        SELECT new com.smartsales.dto.TopProductStatistics(
            od.product.id,
            od.product.name,
            SUM(od.quantity),
            SUM(od.subtotal)
        )
        FROM OrderDetail od
        WHERE od.order.status =
              com.smartsales.entity.Order.Status.COMPLETED
        GROUP BY od.product.id, od.product.name
        ORDER BY SUM(od.quantity) DESC
        """)
    List<TopProductStatistics> findTopSellingProducts(
            org.springframework.data.domain.Pageable pageable
    );


    // =====================================================
    // DASHBOARD OVERVIEW
    // =====================================================

    // Doanh thu (đơn hoàn thành) trong khoảng [from, to)
    @Query("""
            SELECT COALESCE(SUM(o.totalAmount), 0)
            FROM Order o
            WHERE o.status = com.smartsales.entity.Order.Status.COMPLETED
              AND o.orderDate >= :from
              AND o.orderDate < :to
            """)
    BigDecimal sumRevenueBetween(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to
    );

    // Số đơn được đặt trong khoảng [from, to)
    @Query("""
            SELECT COUNT(o)
            FROM Order o
            WHERE o.orderDate >= :from
              AND o.orderDate < :to
            """)
    long countOrdersBetween(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to
    );

    // Ngày đặt + tiền của các đơn hoàn thành từ :from (gom theo ngày ở service)
    @Query("""
            SELECT o.orderDate, o.totalAmount
            FROM Order o
            WHERE o.status = com.smartsales.entity.Order.Status.COMPLETED
              AND o.orderDate >= :from
            """)
    List<Object[]> findCompletedOrderAmountsSince(
            @Param("from") LocalDateTime from
    );

    // Đơn hàng mới nhất
    @Query("""
            SELECT o
            FROM Order o
            ORDER BY o.orderDate DESC, o.id DESC
            """)
    List<Order> findRecentOrders(Pageable pageable);

    // Khách hàng
    @Query("""
            SELECT COUNT(c)
            FROM Customer c
            """)
    long countCustomers();

    @Query("""
            SELECT COUNT(c)
            FROM Customer c
            WHERE c.createdAt >= :from
            """)
    long countCustomersSince(@Param("from") LocalDateTime from);

    // Tồn kho: [số sản phẩm, tổng số lượng, tổng giá trị]
    @Query("""
            SELECT COUNT(p),
                   COALESCE(SUM(p.quantity), 0),
                   COALESCE(SUM(p.price * p.quantity), 0)
            FROM Product p
            """)
    List<Object[]> getInventoryTotals();

    // Tồn kho theo danh mục: [tên, số sản phẩm, số lượng, giá trị]
    @Query("""
            SELECT c.name,
                   COUNT(p),
                   COALESCE(SUM(p.quantity), 0),
                   COALESCE(SUM(p.price * p.quantity), 0)
            FROM Product p
            JOIN p.category c
            GROUP BY c.id, c.name
            ORDER BY COALESCE(SUM(p.quantity), 0) DESC
            """)
    List<Object[]> getStockByCategory();

    // Sản phẩm đang bán có số lượng <= ngưỡng (hết hàng lên đầu)
    @Query("""
            SELECT p
            FROM Product p
            WHERE p.quantity <= :threshold
              AND (p.status IS NULL
                   OR p.status <> com.smartsales.entity.Product.Status.INACTIVE)
            ORDER BY p.quantity ASC, p.name ASC
            """)
    List<Product> findLowStockProducts(@Param("threshold") int threshold);
}
