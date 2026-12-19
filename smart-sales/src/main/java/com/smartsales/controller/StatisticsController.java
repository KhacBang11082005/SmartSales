package com.smartsales.controller;

import com.smartsales.dto.DashboardOverview;
import com.smartsales.dto.SalesForecast;
import com.smartsales.dto.DashboardStatistics;
import com.smartsales.dto.TopProductStatistics;
import com.smartsales.service.StatisticsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/statistics")
public class StatisticsController {

    private final StatisticsService statisticsService;

    public StatisticsController(
            StatisticsService statisticsService) {

        this.statisticsService = statisticsService;
    }

    @GetMapping("/dashboard")
    public DashboardStatistics getDashboardStatistics() {

        return statisticsService.getDashboardStatistics();
    }

    // Tổng quan cho Dashboard admin (doanh thu, tồn kho, đơn mới...)
    @GetMapping("/overview")
    public DashboardOverview getDashboardOverview() {
        return statisticsService.getDashboardOverview();
    }

    // Dự báo doanh thu tháng tới + gợi ý nhập hàng
    @GetMapping("/forecast")
    public SalesForecast getSalesForecast() {
        return statisticsService.getSalesForecast();
    }

    @GetMapping("/top-products")
    public List<TopProductStatistics> getTopSellingProducts() {

        return statisticsService.getTopSellingProducts();
    }
}