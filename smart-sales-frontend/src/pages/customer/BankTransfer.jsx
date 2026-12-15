import { useCallback, useEffect, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import {
    CheckCircle2,
    Clock3,
    Copy,
    Landmark,
    Loader2,
    XCircle,
} from "lucide-react";

import {
    getBankTransferInfo,
    syncPayment,
} from "../../services/paymentApi";

import "./BankTransfer.css";


function formatPrice(value) {
    return new Intl.NumberFormat("vi-VN")
        .format(Number(value || 0)) + " ₫";
}


// Hỏi trạng thái mỗi 3 giây, nhờ backend đối soát với SePay mỗi 15 giây
const POLL_MS = 3000;
const SYNC_EVERY = 5;


// =========================================================
// TRANG CHUYỂN KHOẢN VIETQR
//
// Giống các shop thật: hiện mã QR (đúng số tiền + nội dung),
// chờ tiền về rồi tự chuyển sang "Thanh toán thành công".
// =========================================================

function BankTransfer() {

    const { orderId } = useParams();

    const [info, setInfo] = useState(null);
    const [error, setError] = useState("");
    const [copied, setCopied] = useState("");
    const [now, setNow] = useState(() => Date.now());

    const pollCount = useRef(0);


    const refresh = useCallback(async () => {

        try {

            pollCount.current += 1;

            if (pollCount.current % SYNC_EVERY === 0) {
                await syncPayment(orderId).catch(() => {});
            }

            const data = await getBankTransferInfo(orderId);
            setInfo(data);
            setError("");

        } catch (err) {

            setError(
                err.response?.data?.message ||
                "Không thể tải thông tin chuyển khoản."
            );

        }

    }, [orderId]);


    // Tải lần đầu + hỏi định kỳ tới khi có kết quả
    useEffect(() => {

        let stopped = false;
        let timer;

        const loop = async () => {

            await refresh();

            if (!stopped) {
                timer = setTimeout(loop, POLL_MS);
            }

        };

        loop();

        return () => {
            stopped = true;
            clearTimeout(timer);
        };

    }, [refresh]);


    useEffect(() => {
        const timer = setInterval(() => setNow(Date.now()), 1000);
        return () => clearInterval(timer);
    }, []);


    const copy = async (key, value) => {

        try {
            await navigator.clipboard.writeText(String(value));
            setCopied(key);
            setTimeout(() => setCopied(""), 1500);
        } catch {
            setCopied("");
        }

    };


    if (error && !info) {

        return (
            <div className="bt-page">
                <div className="bt-result-card">
                    <XCircle size={44} className="bt-failed" />
                    <h1>Không thể mở trang chuyển khoản</h1>
                    <p>{error}</p>
                    <Link to="/orders" className="bt-button">Về đơn hàng của tôi</Link>
                </div>
            </div>
        );

    }


    if (!info) {

        return (
            <div className="bt-page">
                <div className="bt-result-card">
                    <Loader2 size={40} className="bt-spin" />
                    <p>Đang tải thông tin chuyển khoản...</p>
                </div>
            </div>
        );

    }


    const paid = info.paymentStatus === "PAID";
    const cancelled = !paid && info.orderStatus === "CANCELLED";
    const secondsLeft = Math.max(0, Math.floor((info.deadline - now) / 1000));


    if (paid || cancelled) {

        return (
            <div className="bt-page">
                <div className="bt-result-card">

                    {paid
                        ? <CheckCircle2 size={52} className="bt-success" />
                        : <XCircle size={52} className="bt-failed" />}

                    <h1>
                        {paid ? "Thanh toán thành công" : "Đơn hàng đã bị hủy"}
                    </h1>

                    <p>
                        {paid
                            ? `SmartSales đã nhận được ${formatPrice(info.amount)} cho đơn hàng #${info.orderId}. Đơn hàng đang chờ cửa hàng xác nhận.`
                            : "Đơn hàng đã quá hạn thanh toán nên bị hủy tự động. Nếu bạn đã chuyển khoản, vui lòng liên hệ CSKH để được hoàn tiền."}
                    </p>

                    <div className="bt-result-actions">
                        <Link to={`/orders/${info.orderId}`} className="bt-button">
                            Xem đơn hàng
                        </Link>
                        <Link to="/" className="bt-button secondary">
                            Tiếp tục mua sắm
                        </Link>
                    </div>

                </div>
            </div>
        );

    }


    const rows = [
        { key: "bank", label: "Ngân hàng", value: info.bankName },
        { key: "account", label: "Số tài khoản", value: info.accountNo, copy: true },
        { key: "name", label: "Chủ tài khoản", value: info.accountName },
        { key: "amount", label: "Số tiền", value: formatPrice(info.amount), raw: info.amount, copy: true, strong: true },
        { key: "content", label: "Nội dung chuyển khoản", value: info.content, copy: true, strong: true },
    ];


    return (

        <div className="bt-page">

            <div className="bt-card">

                <div className="bt-header">
                    <Landmark size={22} />
                    <div>
                        <h1>Thanh toán chuyển khoản</h1>
                        <p>Đơn hàng #{info.orderId}</p>
                    </div>
                </div>


                <div className={`bt-timer ${secondsLeft === 0 ? "expired" : ""}`}>
                    <Clock3 size={16} />
                    {secondsLeft > 0 ? (
                        <span>
                            Vui lòng thanh toán trong{" "}
                            <b>
                                {String(Math.floor(secondsLeft / 60)).padStart(2, "0")}:
                                {String(secondsLeft % 60).padStart(2, "0")}
                            </b>
                        </span>
                    ) : (
                        <span>Đơn hàng đã hết hạn thanh toán</span>
                    )}
                </div>


                <div className="bt-body">

                    <div className="bt-qr">
                        <img
                            src={info.qrUrl}
                            alt={`Mã VietQR chuyển ${formatPrice(info.amount)} với nội dung ${info.content}`}
                        />
                        <span>Quét bằng app ngân hàng hoặc ví điện tử bất kỳ</span>
                    </div>


                    <div className="bt-info">

                        {rows.map(row => (

                            <div className="bt-row" key={row.key}>

                                <span>{row.label}</span>

                                <div>
                                    <strong className={row.strong ? "bt-strong" : ""}>
                                        {row.value}
                                    </strong>

                                    {row.copy && (
                                        <button
                                            type="button"
                                            onClick={() => copy(row.key, row.raw ?? row.value)}
                                            aria-label={`Sao chép ${row.label}`}
                                        >
                                            <Copy size={14} />
                                            {copied === row.key ? "Đã chép" : "Chép"}
                                        </button>
                                    )}
                                </div>

                            </div>

                        ))}

                        <div className="bt-warning">
                            Nhập <b>đúng nội dung {info.content}</b> và <b>đúng số tiền</b>{" "}
                            để hệ thống tự động xác nhận. Quét mã QR sẽ tự điền sẵn cả hai.
                        </div>

                    </div>

                </div>


                <div className="bt-waiting">
                    <Loader2 size={18} className="bt-spin" />
                    {info.autoConfirm
                        ? "Đang chờ nhận tiền... Trang sẽ tự cập nhật khi chuyển khoản thành công."
                        : "Đang chờ cửa hàng xác nhận đã nhận tiền. Trang sẽ tự cập nhật."}
                </div>


                <div className="bt-footer">
                    <Link to={`/orders/${info.orderId}`}>
                        Xem chi tiết đơn hàng
                    </Link>
                </div>

            </div>

        </div>

    );

}

export default BankTransfer;
