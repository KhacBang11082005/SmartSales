package com.smartsales.service;

/**
 * Các công thức dự báo dùng cho Dashboard (không phụ thuộc Spring / DB
 * để dễ kiểm thử).
 *
 * <p>Dự báo doanh thu theo tháng dùng phương pháp làm mượt hàm mũ kép
 * của Holt với xu hướng tắt dần (damped trend): mô hình theo dõi "mức" doanh
 * thu hiện tại và "xu hướng" tăng / giảm mỗi tháng, tháng càng gần càng được
 * tính nặng. Xu hướng bắt đầu từ 0 và bị giảm dần để vài tháng biến động
 * mạnh (thường gặp khi cửa hàng còn ít dữ liệu) không kéo dự báo đi quá xa.</p>
 */
public final class SalesForecaster {

    /** Mức độ bám theo số liệu mới (0..1): càng lớn càng phản ứng nhanh. */
    static final double ALPHA = 0.5;

    /** Mức độ cập nhật xu hướng (0..1). */
    static final double BETA = 0.3;

    /** Hệ số tắt dần của xu hướng (0..1): 1 = Holt thường. */
    static final double PHI = 0.8;

    /** z cho khoảng tin cậy ~80% (phân phối chuẩn). */
    static final double Z_80 = 1.2816;

    /** Độ rộng tối thiểu của khoảng dự báo, tính theo % giá trị dự báo. */
    static final double MIN_RELATIVE_SPREAD = 0.10;

    private SalesForecaster() {
    }

    /**
     * Kết quả dự báo một bước.
     *
     * @param forecast giá trị dự báo cho kỳ tiếp theo (không âm)
     * @param low      cận dưới (~80%)
     * @param high     cận trên (~80%)
     */
    public record Forecast(double forecast, double low, double high) {
    }

    /**
     * Dự báo giá trị kỳ tiếp theo của chuỗi {@code series} bằng Holt.
     * Cần ít nhất 1 điểm; với 1 điểm thì dự báo bằng chính điểm đó.
     */
    public static Forecast holt(double[] series) {

        if (series == null || series.length == 0) {
            return new Forecast(0, 0, 0);
        }

        double level = series[0];
        double trend = 0;

        double squaredErrors = 0;
        int errorCount = 0;

        for (int t = 1; t < series.length; t++) {

            double predicted = level + PHI * trend;

            double error = series[t] - predicted;
            squaredErrors += error * error;
            errorCount++;

            double previousLevel = level;
            level = ALPHA * series[t] + (1 - ALPHA) * predicted;
            trend = BETA * (level - previousLevel) + (1 - BETA) * PHI * trend;
        }

        double forecast = Math.max(0, level + PHI * trend);

        double rmse = errorCount > 0 ? Math.sqrt(squaredErrors / errorCount) : 0;
        double spread = Z_80 * Math.max(rmse, MIN_RELATIVE_SPREAD * forecast);

        return new Forecast(
                forecast,
                Math.max(0, forecast - spread),
                forecast + spread
        );
    }

    /**
     * Ước tính doanh thu cả tháng hiện tại.
     *
     * <p>Đầu tháng dựa chủ yếu vào mô hình (số liệu vài ngày còn ít), càng về
     * cuối tháng càng dựa vào tốc độ bán thực tế. Không bao giờ thấp hơn
     * doanh thu đã có.</p>
     *
     * @param monthToDate  doanh thu từ đầu tháng đến nay
     * @param daysElapsed  số ngày đã qua (tính cả hôm nay)
     * @param daysInMonth  số ngày của tháng
     * @param modelForecast dự báo của mô hình cho tháng này; {@code null} nếu
     *                      chưa đủ lịch sử, khi đó chỉ dùng tốc độ bán
     */
    public static double estimateCurrentMonth(
            double monthToDate,
            int daysElapsed,
            int daysInMonth,
            Double modelForecast) {

        int elapsed = Math.clamp(daysElapsed, 1, daysInMonth);
        double runRate = monthToDate / elapsed * daysInMonth;

        if (modelForecast == null) {
            return runRate;
        }

        double weight = (double) elapsed / daysInMonth;
        double blended = weight * runRate + (1 - weight) * modelForecast;

        return Math.max(monthToDate, blended);
    }

    /**
     * Tốc độ bán (sản phẩm / ngày) của một mặt hàng, ưu tiên 30 ngày gần nhất.
     *
     * @param soldLast30   số lượng bán trong 30 ngày gần nhất
     * @param soldLast90   số lượng bán trong 90 ngày gần nhất (gồm cả 30 ngày trên)
     * @param historyDays  số ngày cửa hàng có dữ liệu bán hàng
     */
    public static double dailyRate(long soldLast30, long soldLast90, long historyDays) {

        long recentDays = Math.clamp(historyDays, 1, 30);
        double recentRate = (double) soldLast30 / recentDays;

        long olderDays = Math.clamp(historyDays, 0, 90) - 30;
        if (olderDays <= 0) {
            return recentRate;
        }

        double olderRate = (double) (soldLast90 - soldLast30) / olderDays;

        return 0.6 * recentRate + 0.4 * olderRate;
    }
}
