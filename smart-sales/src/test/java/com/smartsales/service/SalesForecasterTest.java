package com.smartsales.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SalesForecasterTest {

    @Test
    void holtFollowsSteadyGrowth() {

        // Tăng đều 10 mỗi tháng → tháng sau cao hơn tháng cuối, nhưng xu
        // hướng bị tắt dần nên không vượt quá 160
        var f = SalesForecaster.holt(new double[]{100, 110, 120, 130, 140, 150});

        assertTrue(f.forecast() > 145 && f.forecast() <= 160, "forecast=" + f.forecast());
        assertTrue(f.low() < f.forecast() && f.forecast() < f.high());
    }

    @Test
    void holtSurvivesOneEmptyMonth() {

        // Tháng có doanh thu, một tháng trống, rồi bán lại: không được dự báo 0
        var f = SalesForecaster.holt(new double[]{155, 0, 60});

        assertTrue(f.forecast() > 20, "forecast=" + f.forecast());
        assertTrue(f.low() >= 0);
    }

    @Test
    void holtFlatSeriesStaysFlat() {

        var f = SalesForecaster.holt(new double[]{200, 200, 200, 200});

        assertEquals(200, f.forecast(), 1e-9);
    }

    @Test
    void holtNeverForecastsNegative() {

        var f = SalesForecaster.holt(new double[]{300, 150, 20});

        assertTrue(f.forecast() >= 0);
        assertTrue(f.low() >= 0);
    }

    @Test
    void holtHandlesShortOrEmptySeries() {

        assertEquals(0, SalesForecaster.holt(new double[]{}).forecast());
        assertEquals(50, SalesForecaster.holt(new double[]{50}).forecast(), 1e-9);
    }

    @Test
    void currentMonthUsesRunRateWithoutHistory() {

        // 10 ngày bán 100 → tháng 30 ngày ước 300
        assertEquals(300, SalesForecaster.estimateCurrentMonth(100, 10, 30, null), 1e-9);
    }

    @Test
    void currentMonthBlendsModelEarlyInMonth() {

        // Ngày 3/30: tốc độ bán gợi ý 1000, mô hình 400 → nghiêng về mô hình
        double estimate = SalesForecaster.estimateCurrentMonth(100, 3, 30, 400.0);

        assertEquals(0.1 * 1000 + 0.9 * 400, estimate, 1e-9);
    }

    @Test
    void currentMonthNeverBelowWhatIsAlreadySold() {

        assertEquals(500, SalesForecaster.estimateCurrentMonth(500, 29, 30, 0.0), 1e-9);
    }

    @Test
    void dailyRateWeightsRecentSales() {

        // 30 ngày gần: 60 (2/ngày); 60 ngày trước đó: 60 (1/ngày)
        assertEquals(0.6 * 2 + 0.4 * 1, SalesForecaster.dailyRate(60, 120, 365), 1e-9);
    }

    @Test
    void dailyRateWithShortHistory() {

        // Mới bán được 15 ngày, bán 30 cái → 2/ngày
        assertEquals(2, SalesForecaster.dailyRate(30, 30, 15), 1e-9);
    }
}
