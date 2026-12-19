package com.smartsales.service;

import com.smartsales.dto.DashboardOverview;
import com.smartsales.dto.DashboardStatistics;
import com.smartsales.dto.TopProductStatistics;
import com.smartsales.entity.Order;
import com.smartsales.repository.StatisticsRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class StatisticsService {

    private final StatisticsRepository statisticsRepository;

    public StatisticsService(
            StatisticsRepository statisticsRepository) {

        this.statisticsRepository = statisticsRepository;
    }

    public DashboardStatistics getDashboardStatistics() {

        DashboardStatistics statistics =
                new DashboardStatistics();

        // Tổng số đơn
        statistics.setTotalOrders(
                statisticsRepository.countTotalOrders()
        );

        // Đơn hoàn thành
        statistics.setCompletedOrders(
                statisticsRepository.countOrdersByStatus(
                        Order.Status.COMPLETED
                )
        );

        // Doanh thu
        BigDecimal revenue =
                statisticsRepository.getTotalRevenue();

        statistics.setTotalRevenue(revenue);

        // Số sản phẩm đã bán
        statistics.setTotalProductsSold(
                statisticsRepository.getTotalProductsSold()
        );

        // PENDING
        statistics.setPendingOrders(
                statisticsRepository.countOrdersByStatus(
                        Order.Status.PENDING
                )
        );

        // CONFIRMED
        statistics.setConfirmedOrders(
                statisticsRepository.countOrdersByStatus(
                        Order.Status.CONFIRMED
                )
        );

        // PROCESSING
        statistics.setProcessingOrders(
                statisticsRepository.countOrdersByStatus(
                        Order.Status.PROCESSING
                )
        );

        // CANCELLED
        statistics.setCancelledOrders(
                statisticsRepository.countOrdersByStatus(
                        Order.Status.CANCELLED
                )
        );

        return statistics;
    }
    // TOP SẢN PHẩm bán chạy
    public List<TopProductStatistics> getTopSellingProducts() {

        return statisticsRepository.findTopSellingProducts(
                PageRequest.of(0, 5)
        );
    }


    // =====================================================
    // DASHBOARD OVERVIEW (admin)
    // =====================================================

    /** Sản phẩm còn <= số này được coi là sắp hết hàng. */
    public static final int LOW_STOCK_THRESHOLD = 5;

    private static final int REVENUE_DAYS = 30;

    private static final int RECENT_ORDER_LIMIT = 6;

    @Transactional(readOnly = true)
    public DashboardOverview getDashboardOverview() {

        LocalDate today = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startOfToday = today.atStartOfDay();
        LocalDateTime startOfMonth = today.withDayOfMonth(1).atStartOfDay();

        // Cùng kỳ tháng trước: từ ngày 1 tháng trước đến cùng thời điểm
        // (tháng trước ngắn hơn thì dừng ở cuối tháng).
        LocalDateTime startOfLastMonth = startOfMonth.minusMonths(1);
        LocalDateTime lastMonthSamePoint = now.minusMonths(1);
        if (!lastMonthSamePoint.isBefore(startOfMonth)) {
            lastMonthSamePoint = startOfMonth;
        }

        // ----- Doanh thu theo ngày (30 ngày gần nhất, tính cả hôm nay) -----
        LocalDate firstDay = today.minusDays(REVENUE_DAYS - 1L);
        Map<LocalDate, BigDecimal> revenueByDay = new LinkedHashMap<>();
        Map<LocalDate, Long> ordersByDay = new LinkedHashMap<>();
        for (int i = 0; i < REVENUE_DAYS; i++) {
            revenueByDay.put(firstDay.plusDays(i), BigDecimal.ZERO);
            ordersByDay.put(firstDay.plusDays(i), 0L);
        }
        for (Object[] row : statisticsRepository
                .findCompletedOrderAmountsSince(firstDay.atStartOfDay())) {
            if (row[0] == null) {
                continue;
            }
            LocalDate day = ((LocalDateTime) row[0]).toLocalDate();
            BigDecimal amount = row[1] == null ? BigDecimal.ZERO : (BigDecimal) row[1];
            revenueByDay.computeIfPresent(day, (d, v) -> v.add(amount));
            ordersByDay.computeIfPresent(day, (d, v) -> v + 1);
        }
        List<DashboardOverview.DailyRevenue> dailyRevenue = revenueByDay.entrySet()
                .stream()
                .map(e -> new DashboardOverview.DailyRevenue(
                        e.getKey(), e.getValue(), ordersByDay.get(e.getKey())))
                .toList();

        // ----- Tồn kho -----
        Object[] inventory = statisticsRepository.getInventoryTotals().get(0);

        List<DashboardOverview.CategoryStock> stockByCategory = statisticsRepository
                .getStockByCategory()
                .stream()
                .map(row -> new DashboardOverview.CategoryStock(
                        (String) row[0],
                        toLong(row[1]),
                        toLong(row[2]),
                        toDecimal(row[3])))
                .toList();

        List<DashboardOverview.LowStockProduct> lowStockList = statisticsRepository
                .findLowStockProducts(LOW_STOCK_THRESHOLD)
                .stream()
                .map(p -> new DashboardOverview.LowStockProduct(
                        p.getId(),
                        p.getName(),
                        p.getCategory() == null ? null : p.getCategory().getName(),
                        p.getQuantity() == null ? 0 : p.getQuantity(),
                        p.getPrice()))
                .toList();

        long outOfStock = lowStockList.stream().filter(p -> p.quantity() <= 0).count();

        // ----- Đơn hàng mới nhất -----
        List<DashboardOverview.RecentOrder> recentOrders = statisticsRepository
                .findRecentOrders(PageRequest.of(0, RECENT_ORDER_LIMIT))
                .stream()
                .map(o -> new DashboardOverview.RecentOrder(
                        o.getId(),
                        customerName(o),
                        o.getTotalAmount(),
                        o.getStatus() == null ? null : o.getStatus().name(),
                        o.getOrderDate()))
                .toList();

        return new DashboardOverview(
                statisticsRepository.sumRevenueBetween(startOfMonth, now.plusSeconds(1)),
                statisticsRepository.sumRevenueBetween(startOfLastMonth, lastMonthSamePoint),
                statisticsRepository.getTotalRevenue(),

                statisticsRepository.countOrdersBetween(startOfToday, now.plusSeconds(1)),
                statisticsRepository.countOrdersBetween(startOfMonth, now.plusSeconds(1)),
                statisticsRepository.countOrdersBetween(startOfLastMonth, lastMonthSamePoint),
                statisticsRepository.countOrdersByStatus(Order.Status.PENDING),
                statisticsRepository.countOrdersByStatus(Order.Status.CONFIRMED),
                statisticsRepository.countOrdersByStatus(Order.Status.PROCESSING),
                statisticsRepository.countOrdersByStatus(Order.Status.COMPLETED),
                statisticsRepository.countOrdersByStatus(Order.Status.CANCELLED),

                statisticsRepository.countCustomers(),
                statisticsRepository.countCustomersSince(startOfMonth),

                LOW_STOCK_THRESHOLD,
                toLong(inventory[0]),
                toLong(inventory[1]),
                toDecimal(inventory[2]),
                outOfStock,
                lowStockList.size() - outOfStock,

                dailyRevenue,
                stockByCategory,
                lowStockList,
                recentOrders
        );
    }

    private static String customerName(Order order) {
        if (order.getShippingName() != null && !order.getShippingName().isBlank()) {
            return order.getShippingName();
        }
        if (order.getCustomer() != null && order.getCustomer().getUser() != null) {
            var user = order.getCustomer().getUser();
            return user.getFullName() != null ? user.getFullName() : user.getUsername();
        }
        return "Khách hàng";
    }

    private static long toLong(Object value) {
        return value instanceof Number n ? n.longValue() : 0L;
    }

    private static BigDecimal toDecimal(Object value) {
        if (value instanceof BigDecimal d) {
            return d;
        }
        return value instanceof Number n ? BigDecimal.valueOf(n.doubleValue()) : BigDecimal.ZERO;
    }
}
