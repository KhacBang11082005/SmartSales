import AdminDashboard from "../admin/AdminDashboard";

// Nhân viên dùng chung giao diện Dashboard với admin
// (API /statistics/overview cho phép cả ADMIN và EMPLOYEE),
// chỉ đổi các liên kết sang khu vực /staff.
function StaffDashboard() {

    return (
        <AdminDashboard
            basePath="/staff"
            title="Tổng quan bán hàng"
            subtitle="Theo dõi doanh thu, đơn hàng và tồn kho."
        />
    );

}

export default StaffDashboard;
