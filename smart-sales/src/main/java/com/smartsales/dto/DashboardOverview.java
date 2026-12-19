package com.smartsales.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Dữ liệu tổng quan cho Dashboard admin:
 * doanh thu, đơn hàng, khách hàng, tồn kho.
 */
public record DashboardOverview(

        // ===== DOANH THU (chỉ tính đơn COMPLETED) =====
        BigDecimal revenueThisMonth,
        BigDecimal revenueLastMonthSamePeriod,
        BigDecimal revenueAllTime,

        // ===== ĐƠN HÀNG =====
        long ordersToday,
        long ordersThisMonth,
        long ordersLastMonthSamePeriod,
        long pendingOrders,
        long confirmedOrders,
        long processingOrders,
        long completedOrders,
        long cancelledOrders,

        // ===== KHÁCH HÀNG =====
        long totalCustomers,
        long newCustomersThisMonth,

        // ===== TỒN KHO =====
        int lowStockThreshold,
        long totalProducts,
        long totalStockQuantity,
        BigDecimal inventoryValue,
        long outOfStockProducts,
        long lowStockProducts,

        List<DailyRevenue> dailyRevenue,
        List<CategoryStock> stockByCategory,
        List<LowStockProduct> lowStockList,
        List<RecentOrder> recentOrders
) {

    /** Doanh thu + số đơn hoàn thành của một ngày. */
    public record DailyRevenue(
            LocalDate date,
            BigDecimal revenue,
            long orders
    ) {
    }

    /** Tồn kho gom theo danh mục. */
    public record CategoryStock(
            String categoryName,
            long productCount,
            long quantity,
            BigDecimal value
    ) {
    }

    /** Sản phẩm hết hàng / sắp hết hàng. */
    public record LowStockProduct(
            Long id,
            String name,
            String categoryName,
            int quantity,
            BigDecimal price
    ) {
    }

    /** Đơn hàng mới nhất. */
    public record RecentOrder(
            Long id,
            String customerName,
            BigDecimal totalAmount,
            String status,
            LocalDateTime orderDate
    ) {
    }
}
