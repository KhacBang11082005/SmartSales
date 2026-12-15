import { useEffect, useRef, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { CheckCircle2, Loader2, XCircle } from "lucide-react";

import {
    confirmPaymentReturn,
    PAYMENT_METHOD_INFO
} from "../../services/paymentApi";

import "./PaymentResult.css";


function formatPrice(price) {
    return new Intl.NumberFormat("vi-VN")
        .format(Number(price || 0)) + " ₫";
}


// =========================================================
// TRANG KẾT QUẢ THANH TOÁN
//
// MoMo / VNPay chuyển khách về đây kèm tham số kết quả.
// Trang gửi nguyên tham số lên backend để xác thực chữ ký
// và cập nhật trạng thái thanh toán của đơn hàng.
// =========================================================

function PaymentResult({ gateway }) {

    const location = useLocation();

    const [state, setState] = useState({
        loading: true,
        result: null,
        error: ""
    });

    // Tránh gọi 2 lần trong React StrictMode
    const confirmedRef = useRef(false);

    useEffect(() => {

        if (confirmedRef.current) {
            return;
        }

        confirmedRef.current = true;

        confirmPaymentReturn(gateway, location.search)
            .then(result => {
                setState({ loading: false, result, error: "" });
            })
            .catch(err => {
                setState({
                    loading: false,
                    result: null,
                    error:
                        err.response?.data?.message ||
                        "Không thể xác nhận kết quả thanh toán."
                });
            });

    }, [gateway, location.search]);


    const { loading, result, error } = state;

    const success =
        result?.success === true ||
        result?.paymentStatus === "PAID";


    if (loading) {

        return (
            <div className="payment-result-page">
                <div className="payment-result-card">
                    <Loader2 size={44} className="payment-result-spin" />
                    <h1>Đang xác nhận thanh toán...</h1>
                    <p>Vui lòng không đóng trang này.</p>
                </div>
            </div>
        );

    }


    return (

        <div className="payment-result-page">

            <div className="payment-result-card">

                <div
                    className={
                        `payment-result-icon ${success ? "success" : "failed"}`
                    }
                >
                    {success
                        ? <CheckCircle2 size={46} />
                        : <XCircle size={46} />}
                </div>

                <h1>
                    {success
                        ? "Thanh toán thành công"
                        : "Thanh toán chưa thành công"}
                </h1>

                <p>
                    {success
                        ? "Cảm ơn bạn! Đơn hàng đã được thanh toán và đang chờ cửa hàng xác nhận."
                        : error ||
                        result?.message ||
                        "Giao dịch đã bị hủy hoặc không thành công. Bạn có thể thanh toán lại trong trang đơn hàng."}
                </p>

                {result && (

                    <div className="payment-result-info">

                        <div>
                            <span>Mã đơn hàng</span>
                            <strong>#{result.orderId}</strong>
                        </div>

                        <div>
                            <span>Phương thức</span>
                            <strong>
                                {PAYMENT_METHOD_INFO[result.provider]?.label ||
                                    result.provider}
                            </strong>
                        </div>

                        <div>
                            <span>Số tiền</span>
                            <strong>{formatPrice(result.amount)}</strong>
                        </div>

                    </div>

                )}

                <div className="payment-result-actions">

                    {result?.orderId && (
                        <Link
                            to={`/orders/${result.orderId}`}
                            className="payment-result-primary"
                        >
                            {success ? "Xem đơn hàng" : "Thanh toán lại"}
                        </Link>
                    )}

                    <Link to="/" className="payment-result-secondary">
                        Về trang chủ
                    </Link>

                </div>

            </div>

        </div>

    );

}

export default PaymentResult;
