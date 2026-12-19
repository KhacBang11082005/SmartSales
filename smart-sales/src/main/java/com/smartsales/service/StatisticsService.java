package com.smartsales.service;

import com.smartsales.dto.DashboardOverview;
import com.smartsales.dto.DashboardStatistics;
import com.smartsales.dto.SalesForecast;
import com.smartsales.dto.TopProductStatistics;
import com.smartsales.entity.Order;
import com.smartsales.entity.Product;
import com.smartsales.repository.StatisticsRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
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

    // =====================================================
    // DỰ BÁO DOANH THU + GỢI Ý NHẬP HÀNG
    // =====================================================

    /** Số tháng trọn vẹn tối thiểu để dự báo tháng tới. */
    public static final int FORECAST_MIN_MONTHS = 2;

    /** Chỉ dùng tối đa ngần này tháng gần nhất cho mô hình. */
    private static final int FORECAST_HISTORY_MONTHS = 24;

    /** Số tháng thực tế hiển thị trên biểu đồ dự báo. */
    private static final int FORECAST_CHART_MONTHS = 6;

    /** Cần ít nhất ngần này ngày bán hàng để tính tốc độ bán. */
    public static final int RESTOCK_MIN_DAYS = 14;

    /** Nhập đủ hàng để bán trong 30 ngày tới ... */
    public static final int RESTOCK_COVER_DAYS = 30;

    /** ... cộng thêm ngần này ngày dự phòng. */
    private static final int RESTOCK_SAFETY_DAYS = 7;

    private static final int RESTOCK_LIMIT = 10;

    @Transactional(readOnly = true)
    public SalesForecast getSalesForecast() {

        LocalDate today = LocalDate.now();
        YearMonth thisMonth = YearMonth.from(today);

        // ----- Doanh thu theo tháng (đơn hoàn thành) -----
        LocalDateTime firstCompleted = statisticsRepository.findFirstCompletedOrderDate();

        YearMonth startMonth = firstCompleted == null
                ? thisMonth
                : YearMonth.from(firstCompleted);
        YearMonth oldestAllowed = thisMonth.minusMonths(FORECAST_HISTORY_MONTHS);
        if (startMonth.isBefore(oldestAllowed)) {
            startMonth = oldestAllowed;
        }
        if (startMonth.isAfter(thisMonth)) {
            startMonth = thisMonth;
        }

        Map<YearMonth, BigDecimal> revenueByMonth = new LinkedHashMap<>();
        for (YearMonth m = startMonth; !m.isAfter(thisMonth); m = m.plusMonths(1)) {
            revenueByMonth.put(m, BigDecimal.ZERO);
        }
        for (Object[] row : statisticsRepository
                .findCompletedOrderAmountsSince(startMonth.atDay(1).atStartOfDay())) {
            if (row[0] == null || row[1] == null) {
                continue;
            }
            YearMonth month = YearMonth.from((LocalDateTime) row[0]);
            revenueByMonth.computeIfPresent(month, (m, v) -> v.add((BigDecimal) row[1]));
        }

        List<YearMonth> completeMonths = revenueByMonth.keySet().stream()
                .filter(m -> m.isBefore(thisMonth))
                .toList();
        double[] history = completeMonths.stream()
                .mapToDouble(m -> revenueByMonth.get(m).doubleValue())
                .toArray();

        BigDecimal monthToDate = revenueByMonth.get(thisMonth);
        boolean enoughData = completeMonths.size() >= FORECAST_MIN_MONTHS;

        Double modelThisMonth = enoughData
                ? SalesForecaster.holt(history).forecast()
                : null;

        double currentEstimate = SalesForecaster.estimateCurrentMonth(
                monthToDate.doubleValue(),
                today.getDayOfMonth(),
                thisMonth.lengthOfMonth(),
                modelThisMonth
        );

        SalesForecaster.Forecast next = null;
        if (enoughData) {
            double[] withCurrent = Arrays.copyOf(history, history.length + 1);
            withCurrent[history.length] = currentEstimate;
            next = SalesForecaster.holt(withCurrent);
        }

        List<SalesForecast.MonthPoint> months = new ArrayList<>();
        completeMonths.stream()
                .skip(Math.max(0, completeMonths.size() - FORECAST_CHART_MONTHS))
                .forEach(m -> months.add(new SalesForecast.MonthPoint(
                        m.toString(),
                        SalesForecast.MonthKind.ACTUAL,
                        revenueByMonth.get(m),
                        null, null, null)));
        months.add(new SalesForecast.MonthPoint(
                thisMonth.toString(),
                SalesForecast.MonthKind.CURRENT,
                monthToDate,
                money(currentEstimate),
                null, null));
        if (next != null) {
            months.add(new SalesForecast.MonthPoint(
                    thisMonth.plusMonths(1).toString(),
                    SalesForecast.MonthKind.FORECAST,
                    money(next.forecast()),
                    null,
                    money(next.low()),
                    money(next.high())));
        }

        // ----- Gợi ý nhập hàng -----
        LocalDateTime firstActive = statisticsRepository.findFirstActiveOrderDate();
        long historyDays = firstActive == null
                ? 0
                : ChronoUnit.DAYS.between(firstActive.toLocalDate(), today) + 1;
        boolean restockEnoughData = historyDays >= RESTOCK_MIN_DAYS;

        List<SalesForecast.RestockSuggestion> restock = restockEnoughData
                ? restockSuggestions(today, historyDays)
                : List.of();

        return new SalesForecast(
                enoughData,
                completeMonths.size(),
                FORECAST_MIN_MONTHS,
                "Holt – làm mượt hàm mũ, xu hướng tắt dần",
                monthToDate,
                money(currentEstimate),
                thisMonth.plusMonths(1).toString(),
                next == null ? null : money(next.forecast()),
                next == null ? null : money(next.low()),
                next == null ? null : money(next.high()),
                months,
                restockEnoughData,
                RESTOCK_MIN_DAYS,
                RESTOCK_COVER_DAYS,
                restock
        );
    }

    private List<SalesForecast.RestockSuggestion> restockSuggestions(
            LocalDate today, long historyDays) {

        Map<Long, long[]> soldByProduct = new HashMap<>();
        for (Object[] row : statisticsRepository.sumQuantitySoldByProductSince(
                today.minusDays(29).atStartOfDay(),
                today.minusDays(89).atStartOfDay())) {
            soldByProduct.put(toLong(row[0]), new long[]{toLong(row[1]), toLong(row[2])});
        }

        if (soldByProduct.isEmpty()) {
            return List.of();
        }

        List<SalesForecast.RestockSuggestion> result = new ArrayList<>();

        for (Product product : statisticsRepository
                .findActiveProductsByIds(new ArrayList<>(soldByProduct.keySet()))) {

            long[] sold = soldByProduct.get(product.getId());
            double rate = SalesForecaster.dailyRate(sold[0], sold[1], historyDays);
            if (rate <= 0) {
                continue;
            }

            int stock = Math.max(0, product.getQuantity() == null ? 0 : product.getQuantity());
            int needed = (int) Math.ceil(rate * (RESTOCK_COVER_DAYS + RESTOCK_SAFETY_DAYS));
            int suggested = needed - stock;
            if (suggested <= 0) {
                continue;
            }

            int daysLeft = (int) Math.floor(stock / rate);
            SalesForecast.Urgency urgency = stock <= 0
                    ? SalesForecast.Urgency.OUT_OF_STOCK
                    : daysLeft < RESTOCK_SAFETY_DAYS
                    ? SalesForecast.Urgency.URGENT
                    : SalesForecast.Urgency.SOON;

            result.add(new SalesForecast.RestockSuggestion(
                    product.getId(),
                    product.getName(),
                    product.getCategory() == null ? null : product.getCategory().getName(),
                    stock,
                    Math.round(rate * 100) / 100.0,
                    Math.round(rate * RESTOCK_COVER_DAYS),
                    daysLeft,
                    suggested,
                    urgency
            ));
        }

        return result.stream()
                .sorted(Comparator
                        .comparing(SalesForecast.RestockSuggestion::urgency)
                        .thenComparing(SalesForecast.RestockSuggestion::daysOfStockLeft)
                        .thenComparing(SalesForecast.RestockSuggestion::dailyRate,
                                Comparator.reverseOrder()))
                .limit(RESTOCK_LIMIT)
                .toList();
    }

    private static BigDecimal money(double value) {
        return BigDecimal.valueOf(Math.round(value));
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
