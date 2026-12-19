package com.smartsales.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Dự báo doanh thu tháng tới và gợi ý nhập hàng cho Dashboard.
 */
public record SalesForecast(

        // ===== DỰ BÁO DOANH THU =====

        /** false nếu chưa đủ số tháng lịch sử để dự báo tháng tới. */
        boolean enoughData,
        /** Số tháng trọn vẹn đã có dữ liệu bán hàng. */
        int completeMonths,
        /** Số tháng trọn vẹn tối thiểu để dự báo. */
        int minMonths,
        String method,

        BigDecimal currentMonthToDate,
        /** Ước tính doanh thu cả tháng này. */
        BigDecimal currentMonthEstimate,

        /** Tháng được dự báo, dạng yyyy-MM. */
        String nextMonth,
        BigDecimal nextMonthForecast,
        BigDecimal nextMonthLow,
        BigDecimal nextMonthHigh,

        /** Các tháng gần đây + tháng này (ước tính) + tháng tới (dự báo). */
        List<MonthPoint> months,

        // ===== GỢI Ý NHẬP HÀNG =====

        boolean restockEnoughData,
        /** Số ngày bán hàng tối thiểu để tính tốc độ bán. */
        int restockMinDays,
        /** Nhập đủ hàng để bán trong ngần này ngày. */
        int coverDays,
        List<RestockSuggestion> restock
) {

    public enum MonthKind {
        ACTUAL,
        CURRENT,
        FORECAST
    }

    /**
     * Doanh thu một tháng. Với tháng {@code CURRENT}, {@code revenue} là phần
     * đã bán và {@code estimate} là ước tính cả tháng; với {@code FORECAST},
     * {@code revenue} là dự báo và {@code low}/{@code high} là khoảng dự báo.
     */
    public record MonthPoint(
            String month,
            MonthKind kind,
            BigDecimal revenue,
            BigDecimal estimate,
            BigDecimal low,
            BigDecimal high
    ) {
    }

    public enum Urgency {
        /** Đã hết hàng nhưng vẫn đang có người mua. */
        OUT_OF_STOCK,
        /** Còn hàng dưới 7 ngày bán. */
        URGENT,
        /** Không đủ hàng cho cả kỳ dự trữ. */
        SOON
    }

    /** Sản phẩm nên nhập thêm. */
    public record RestockSuggestion(
            Long productId,
            String productName,
            String categoryName,
            int stock,
            /** Số lượng bán trung bình mỗi ngày. */
            double dailyRate,
            /** Dự báo số lượng bán trong 30 ngày tới. */
            long forecastNext30Days,
            /** Số ngày còn đủ hàng để bán; null nếu không xác định. */
            Integer daysOfStockLeft,
            int suggestedQuantity,
            Urgency urgency
    ) {
    }
}
