import api from "./api";


// ==========================================
// THÔNG TIN HIỂN THỊ CỦA TỪNG PHƯƠNG THỨC
// ==========================================

export const PAYMENT_METHOD_INFO = {

    COD: {
        label: "Thanh toán khi nhận hàng (COD)",
        description: "Thanh toán bằng tiền mặt khi nhận được hàng."
    },

    MOMO: {
        label: "Ví MoMo",
        description: "Quét mã QR hoặc thanh toán qua ứng dụng MoMo."
    },

    MOMO_ATM: {
        label: "Thẻ ATM / Internet Banking",
        description: "Thẻ ATM nội địa của các ngân hàng Việt Nam (qua cổng MoMo, Napas)."
    },

    VNPAY: {
        label: "VNPay - QR ngân hàng",
        description: "Quét VNPay-QR bằng app ngân hàng, hoặc dùng thẻ ATM / thẻ quốc tế."
    },

    BANK_QR: {
        label: "Chuyển khoản ngân hàng (VietQR)",
        description: "Quét mã VietQR bằng app ngân hàng bất kỳ. Hệ thống tự xác nhận khi nhận được tiền."
    },

    DEMO: {
        label: "Chuyển khoản ngân hàng / QR (Giả lập)",
        description: "Cổng thanh toán giả lập để demo: quét QR hoặc nhập thẻ ATM, không trừ tiền thật."
    }

};


export const PAYMENT_STATUS_INFO = {

    PENDING: { label: "Chưa thanh toán", tone: "pending" },
    PAID: { label: "Đã thanh toán", tone: "paid" },
    FAILED: { label: "Thanh toán thất bại", tone: "failed" },
    REFUNDED: { label: "Đã hoàn tiền", tone: "refunded" },
    CANCELLED: { label: "Đã hủy", tone: "cancelled" }

};


// ==========================================
// DANH SÁCH PHƯƠNG THỨC ĐANG BẬT
// ==========================================

export const getPaymentMethods = async () => {

    const response = await api.get("/payments/methods");

    return Array.isArray(response.data)
        ? response.data
        : [];

};


// ==========================================
// TẠO LINK THANH TOÁN -> TRẢ VỀ payUrl
// ==========================================

export const createPaymentUrl = async (orderId, provider) => {

    const response = await api.post(
        `/payments/orders/${orderId}/pay`,
        provider ? { provider } : {}
    );

    return response.data?.payUrl;

};


// ==========================================
// XÁC NHẬN KẾT QUẢ KHI CỔNG THANH TOÁN CHUYỂN VỀ
//
// gateway: "momo" | "vnpay"
// search:  window.location.search (nguyên query string)
// ==========================================

export const confirmPaymentReturn = async (gateway, search) => {

    const response = await api.get(
        `/payments/${gateway}/return${search || ""}`
    );

    return response.data;

};


// ==========================================
// CẤU HÌNH: phương thức + số phút giữ đơn chờ thanh toán
// ==========================================

export const getPaymentConfig = async () => {

    const response = await api.get("/payments/config");

    return response.data || { methods: [], timeoutMinutes: 15 };

};


// ==========================================
// ĐỐI SOÁT: nhờ backend hỏi lại cổng thanh toán
// (khi khách đã trả tiền nhưng chưa quay về trang kết quả)
// ==========================================

export const syncPayment = async (orderId) => {

    const response = await api.post(
        `/payments/orders/${orderId}/sync`
    );

    return response.data;

};


// ==========================================
// ĐƠN ONLINE CHƯA THANH TOÁN -> "CHỜ THANH TOÁN"
// ==========================================

export const isAwaitingPayment = (order) => {

    const payment = order?.payment;

    return (
        order?.status === "PENDING" &&
        !!payment &&
        !!payment.provider &&
        payment.provider !== "COD" &&
        payment.status !== "PAID"
    );

};


// Trạng thái để hiển thị (thêm AWAITING_PAYMENT)
export const getDisplayStatus = (order) =>
    isAwaitingPayment(order)
        ? "AWAITING_PAYMENT"
        : order?.status;


// Hạn chót thanh toán (Date) = ngày đặt + timeoutMinutes
export const getPaymentDeadline = (order, timeoutMinutes) => {

    if (!order?.orderDate || !timeoutMinutes) {
        return null;
    }

    const orderDate = new Date(order.orderDate);

    if (Number.isNaN(orderDate.getTime())) {
        return null;
    }

    return new Date(
        orderDate.getTime() + Number(timeoutMinutes) * 60 * 1000
    );

};


// ==========================================
// CỔNG THANH TOÁN GIẢ LẬP
// (các API này thuộc "máy chủ của cổng", không phải của shop)
// ==========================================

export const demoGatewayCheckout = async (search) => {

    const response = await api.get(
        `/demo-gateway/checkout${search || ""}`
    );

    return response.data;

};

export const demoGatewayProcess = async (link, action, bankCode, sendIpn) => {

    const response = await api.post(
        "/demo-gateway/process",
        { link, action, bankCode, sendIpn }
    );

    return response.data?.redirectUrl;

};


// ==========================================
// CHUYỂN KHOẢN VIETQR
// ==========================================

export const getBankTransferInfo = async (orderId) => {

    const response = await api.get(
        `/payments/orders/${orderId}/bank-transfer`
    );

    return response.data;

};


// Nhân viên xác nhận đã nhận chuyển khoản
export const confirmManualPayment = async (orderId) => {

    const response = await api.post(
        `/payments/orders/${orderId}/confirm-manual`
    );

    return response.data;

};
