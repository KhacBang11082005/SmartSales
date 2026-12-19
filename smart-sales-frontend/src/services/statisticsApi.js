import api from "./api";

// =========================================================
// LẤY TOP 5 SẢN PHẨM BÁN CHẠY
// =========================================================

export const getTopSellingProducts = async () => {

    const response =
        await api.get("/statistics/top-products");

    return response.data;
};

// =========================================================
// TỔNG QUAN DASHBOARD ADMIN (doanh thu, tồn kho, đơn mới...)
// =========================================================

export const getDashboardOverview = async () => {

    const response =
        await api.get("/statistics/overview");

    return response.data;
};

// =========================================================
// DỰ BÁO DOANH THU THÁNG TỚI + GỢI Ý NHẬP HÀNG
// =========================================================

export const getSalesForecast = async () => {

    const response =
        await api.get("/statistics/forecast");

    return response.data;
};
