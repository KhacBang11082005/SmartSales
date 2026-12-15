import { useEffect, useMemo, useState } from "react";
import { useLocation } from "react-router-dom";
import {
    ArrowLeft,
    CreditCard,
    Loader2,
    Lock,
    QrCode,
    ShieldCheck,
    Smartphone,
    XCircle,
} from "lucide-react";

import {
    demoGatewayCheckout,
    demoGatewayProcess,
} from "../../services/paymentApi";

import "./DemoGateway.css";


// =========================================================
// CỔNG THANH TOÁN GIẢ LẬP - "SmartPay Sandbox"
//
// Trang này đóng vai trang của cổng thanh toán (như trang
// sandbox.vnpayment.vn). Không thuộc giao diện shop.
// =========================================================

const BANKS = [
    { code: "VCB", name: "Vietcombank" },
    { code: "CTG", name: "VietinBank" },
    { code: "BIDV", name: "BIDV" },
    { code: "AGR", name: "Agribank" },
    { code: "TCB", name: "Techcombank" },
    { code: "MB", name: "MB Bank" },
    { code: "ACB", name: "ACB" },
    { code: "VPB", name: "VPBank" },
    { code: "TPB", name: "TPBank" },
    { code: "STB", name: "Sacombank" },
];

const TEST_OTP = "123456";


function formatPrice(value) {
    return new Intl.NumberFormat("vi-VN")
        .format(Number(value || 0)) + " ₫";
}


// Mã QR giả: hoa văn cố định theo mã giao dịch (không quét được)
function FakeQr({ seed }) {

    const size = 25;

    const cells = useMemo(() => {

        let hash = 2166136261;
        for (const ch of seed || "demo") {
            hash = Math.imul(hash ^ ch.charCodeAt(0), 16777619);
        }

        const list = [];
        const isFinder = (x, y) =>
            (x < 7 && y < 7) || (x >= size - 7 && y < 7) || (x < 7 && y >= size - 7);

        for (let y = 0; y < size; y++) {
            for (let x = 0; x < size; x++) {
                if (isFinder(x, y)) {
                    continue;
                }
                hash = Math.imul(hash ^ (x * 31 + y), 16777619);
                if ((hash >>> 0) % 2 === 0) {
                    list.push([x, y]);
                }
            }
        }
        return list;

    }, [seed]);

    const finder = (x, y) => (
        <g key={`f${x}${y}`}>
            <rect x={x} y={y} width="7" height="7" fill="#0f172a" />
            <rect x={x + 1} y={y + 1} width="5" height="5" fill="#fff" />
            <rect x={x + 2} y={y + 2} width="3" height="3" fill="#0f172a" />
        </g>
    );

    return (
        <svg
            viewBox={`-1 -1 ${size + 2} ${size + 2}`}
            className="dg-qr"
            role="img"
            aria-label="Mã QR giả lập"
        >
            <rect x="-1" y="-1" width={size + 2} height={size + 2} fill="#fff" />
            {cells.map(([x, y]) => (
                <rect key={`${x}-${y}`} x={x} y={y} width="1" height="1" fill="#0f172a" />
            ))}
            {finder(0, 0)}
            {finder(size - 7, 0)}
            {finder(0, size - 7)}
        </svg>
    );
}


function DemoGateway() {

    const location = useLocation();

    // Tham số link (đã được shop ký)
    const link = useMemo(
        () => Object.fromEntries(new URLSearchParams(location.search)),
        [location.search]
    );

    const [txn, setTxn] = useState(null);
    const [loadError, setLoadError] = useState("");

    const [tab, setTab] = useState("QR");
    const [bank, setBank] = useState(null);
    const [step, setStep] = useState("CHOOSE"); // CHOOSE | CARD | OTP
    const [card, setCard] = useState({
        number: "9704 0000 0000 0018",
        holder: "NGUYEN VAN A",
        issued: "03/07",
    });
    const [otp, setOtp] = useState("");

    const [sendIpn, setSendIpn] = useState(true);
    const [noReturn, setNoReturn] = useState(false);

    const [processing, setProcessing] = useState(false);
    const [error, setError] = useState("");
    const [done, setDone] = useState(null); // { success }

    const [now, setNow] = useState(() => Date.now());


    useEffect(() => {

        let cancelled = false;

        demoGatewayCheckout(location.search)
            .then(data => {
                if (!cancelled) {
                    setTxn(data);
                }
            })
            .catch(err => {
                if (!cancelled) {
                    setLoadError(
                        err.response?.data?.message ||
                        "Không thể mở giao dịch."
                    );
                }
            });

        return () => {
            cancelled = true;
        };

    }, [location.search]);


    useEffect(() => {
        const timer = setInterval(() => setNow(Date.now()), 1000);
        return () => clearInterval(timer);
    }, []);


    const secondsLeft = txn
        ? Math.max(0, Math.floor((new Date(txn.expireAt).getTime() - now) / 1000))
        : 0;

    const expired = !!txn && secondsLeft === 0;

    const alreadyHandled = txn && txn.status !== "PENDING";


    const submit = async (action, bankCode) => {

        if (processing) {
            return;
        }

        try {

            setProcessing(true);
            setError("");

            const redirectUrl = await demoGatewayProcess(
                link,
                action,
                bankCode,
                sendIpn
            );

            if (noReturn) {
                setDone({ success: action === "SUCCESS" });
                setProcessing(false);
                return;
            }

            // Chuyển khách về shop (giống cổng thật redirect về ReturnUrl)
            window.location.assign(redirectUrl);

        } catch (err) {

            setError(
                err.response?.data?.message ||
                "Giao dịch không thành công, vui lòng thử lại."
            );

            setProcessing(false);

        }

    };


    const handleCardContinue = event => {

        event.preventDefault();

        const digits = card.number.replace(/\s/g, "");

        if (!/^\d{16,19}$/.test(digits)) {
            setError("Số thẻ không hợp lệ.");
            return;
        }

        if (!card.holder.trim()) {
            setError("Vui lòng nhập tên chủ thẻ.");
            return;
        }

        if (!/^\d{2}\/\d{2}$/.test(card.issued)) {
            setError("Ngày phát hành có dạng MM/YY.");
            return;
        }

        setError("");
        setStep("OTP");

    };


    const handleOtpConfirm = event => {

        event.preventDefault();

        if (otp.trim() !== TEST_OTP) {
            setError("Mã OTP không đúng.");
            return;
        }

        submit("SUCCESS", bank?.code);

    };


    // ---------------------------------------------------------
    // RENDER
    // ---------------------------------------------------------

    const header = (
        <header className="dg-header">
            <div className="dg-brand">
                <ShieldCheck size={22} />
                <span>SmartPay</span>
                <small>Sandbox</small>
            </div>
            <div className="dg-sandbox-badge">
                MÔI TRƯỜNG GIẢ LẬP · KHÔNG TRỪ TIỀN THẬT
            </div>
        </header>
    );


    if (loadError) {

        return (
            <div className="dg-page">
                {header}
                <main className="dg-center-card">
                    <XCircle size={42} className="dg-icon-failed" />
                    <h1>Không thể mở giao dịch</h1>
                    <p>{loadError}</p>
                    <a href="/orders" className="dg-link-button">
                        Quay lại cửa hàng
                    </a>
                </main>
            </div>
        );

    }


    if (!txn) {

        return (
            <div className="dg-page">
                {header}
                <main className="dg-center-card">
                    <Loader2 size={38} className="dg-spin" />
                    <p>Đang tải giao dịch...</p>
                </main>
            </div>
        );

    }


    if (done) {

        return (
            <div className="dg-page">
                {header}
                <main className="dg-center-card">
                    {done.success
                        ? <ShieldCheck size={44} className="dg-icon-success" />
                        : <XCircle size={44} className="dg-icon-failed" />}
                    <h1>
                        {done.success ? "Giao dịch thành công" : "Đã hủy giao dịch"}
                    </h1>
                    <p>
                        Bạn đã chọn mô phỏng <b>không quay về cửa hàng</b> (như khi đóng tab).
                        {sendIpn
                            ? " Cửa hàng vẫn nhận được kết quả qua IPN."
                            : " IPN cũng bị tắt: cửa hàng sẽ biết kết quả khi đối soát (mở lại đơn hàng hoặc job tự động)."}
                    </p>
                    <a href={`/orders`} className="dg-link-button">
                        Mở trang đơn hàng của cửa hàng
                    </a>
                </main>
            </div>
        );

    }


    const disabled = processing || expired || alreadyHandled;


    return (

        <div className="dg-page">

            {header}

            <main className="dg-layout">

                {/* ================= THÔNG TIN ĐƠN ================= */}

                <aside className="dg-order">

                    <h2>Thông tin đơn hàng</h2>

                    <div className="dg-row">
                        <span>Nhà cung cấp</span>
                        <strong>SmartSales</strong>
                    </div>

                    <div className="dg-row">
                        <span>Mã giao dịch</span>
                        <strong className="dg-mono">{txn.ref}</strong>
                    </div>

                    <div className="dg-row">
                        <span>Nội dung</span>
                        <strong>{txn.orderInfo}</strong>
                    </div>

                    <div className="dg-amount">
                        <span>Số tiền thanh toán</span>
                        <strong>{formatPrice(txn.amount)}</strong>
                    </div>

                    <div className={`dg-timer ${expired ? "expired" : ""}`}>
                        {expired ? (
                            "Giao dịch đã hết hạn"
                        ) : (
                            <>
                                Giao dịch hết hạn sau{" "}
                                <b>
                                    {String(Math.floor(secondsLeft / 60)).padStart(2, "0")}:
                                    {String(secondsLeft % 60).padStart(2, "0")}
                                </b>
                            </>
                        )}
                    </div>

                    <button
                        type="button"
                        className="dg-cancel"
                        onClick={() => submit("CANCEL")}
                        disabled={disabled}
                    >
                        <ArrowLeft size={16} />
                        Hủy giao dịch và quay lại cửa hàng
                    </button>

                </aside>


                {/* ================= THANH TOÁN ================= */}

                <section className="dg-pay">

                    {alreadyHandled && (
                        <div className="dg-error">
                            Giao dịch này đã được xử lý. Vui lòng quay lại cửa hàng.
                        </div>
                    )}

                    <div className="dg-tabs" role="tablist">
                        <button
                            type="button"
                            role="tab"
                            aria-selected={tab === "QR"}
                            className={tab === "QR" ? "active" : ""}
                            onClick={() => { setTab("QR"); setError(""); }}
                            disabled={processing}
                        >
                            <QrCode size={17} />
                            Quét mã QR
                        </button>
                        <button
                            type="button"
                            role="tab"
                            aria-selected={tab === "ATM"}
                            className={tab === "ATM" ? "active" : ""}
                            onClick={() => { setTab("ATM"); setStep("CHOOSE"); setError(""); }}
                            disabled={processing}
                        >
                            <CreditCard size={17} />
                            Thẻ ATM / Tài khoản ngân hàng
                        </button>
                    </div>


                    {/* ---------- QR ---------- */}

                    {tab === "QR" && (

                        <div className="dg-qr-box">

                            <FakeQr seed={txn.ref} />

                            <ol className="dg-steps">
                                <li>Mở ứng dụng ngân hàng hoặc ví điện tử bất kỳ</li>
                                <li>Chọn <b>Quét mã QR</b> và quét mã bên cạnh</li>
                                <li>Kiểm tra số tiền <b>{formatPrice(txn.amount)}</b> và xác nhận</li>
                            </ol>

                            <button
                                type="button"
                                className="dg-primary"
                                onClick={() => submit("SUCCESS", "VIETQR")}
                                disabled={disabled}
                            >
                                {processing
                                    ? <Loader2 size={17} className="dg-spin" />
                                    : <Smartphone size={17} />}
                                Mô phỏng: đã quét mã và xác nhận trên app
                            </button>

                        </div>

                    )}


                    {/* ---------- ATM: CHỌN NGÂN HÀNG ---------- */}

                    {tab === "ATM" && step === "CHOOSE" && (

                        <div>
                            <p className="dg-hint">Chọn ngân hàng của bạn</p>

                            <div className="dg-banks">
                                {BANKS.map(item => (
                                    <button
                                        type="button"
                                        key={item.code}
                                        className="dg-bank"
                                        onClick={() => {
                                            setBank(item);
                                            setStep("CARD");
                                            setError("");
                                        }}
                                        disabled={disabled}
                                    >
                                        <span className="dg-bank-code">{item.code}</span>
                                        <span>{item.name}</span>
                                    </button>
                                ))}
                            </div>
                        </div>

                    )}


                    {/* ---------- ATM: NHẬP THẺ ---------- */}

                    {tab === "ATM" && step === "CARD" && (

                        <form className="dg-form" onSubmit={handleCardContinue}>

                            <div className="dg-form-title">
                                <span className="dg-bank-code">{bank?.code}</span>
                                Thanh toán qua thẻ {bank?.name}
                            </div>

                            <label>
                                Số thẻ
                                <input
                                    value={card.number}
                                    onChange={e => setCard({ ...card, number: e.target.value })}
                                    inputMode="numeric"
                                    autoComplete="off"
                                />
                            </label>

                            <label>
                                Tên chủ thẻ (không dấu)
                                <input
                                    value={card.holder}
                                    onChange={e => setCard({ ...card, holder: e.target.value.toUpperCase() })}
                                    autoComplete="off"
                                />
                            </label>

                            <label>
                                Ngày phát hành (MM/YY)
                                <input
                                    value={card.issued}
                                    onChange={e => setCard({ ...card, issued: e.target.value })}
                                    autoComplete="off"
                                />
                            </label>

                            <p className="dg-note">
                                Thẻ thử nghiệm đã được điền sẵn. Đây là cổng giả lập,
                                không nhập thông tin thẻ thật.
                            </p>

                            <div className="dg-form-actions">
                                <button
                                    type="button"
                                    className="dg-secondary"
                                    onClick={() => { setStep("CHOOSE"); setError(""); }}
                                    disabled={processing}
                                >
                                    Chọn ngân hàng khác
                                </button>
                                <button type="submit" className="dg-primary" disabled={disabled}>
                                    Tiếp tục
                                </button>
                            </div>

                        </form>

                    )}


                    {/* ---------- ATM: OTP ---------- */}

                    {tab === "ATM" && step === "OTP" && (

                        <form className="dg-form" onSubmit={handleOtpConfirm}>

                            <div className="dg-form-title">
                                <Lock size={17} />
                                Xác thực OTP
                            </div>

                            <p className="dg-hint">
                                Mã OTP đã được gửi tới số điện thoại đăng ký với {bank?.name}.
                                <br />
                                <b>OTP thử nghiệm: {TEST_OTP}</b>
                            </p>

                            <label>
                                Mã OTP
                                <input
                                    value={otp}
                                    onChange={e => setOtp(e.target.value)}
                                    inputMode="numeric"
                                    maxLength={6}
                                    autoFocus
                                />
                            </label>

                            <div className="dg-form-actions">
                                <button
                                    type="button"
                                    className="dg-secondary"
                                    onClick={() => { setStep("CARD"); setError(""); }}
                                    disabled={processing}
                                >
                                    Quay lại
                                </button>
                                <button type="submit" className="dg-primary" disabled={disabled}>
                                    {processing && <Loader2 size={17} className="dg-spin" />}
                                    Xác nhận thanh toán
                                </button>
                            </div>

                        </form>

                    )}


                    {error && <div className="dg-error">{error}</div>}


                    {/* ---------- TÙY CHỌN KIỂM THỬ ---------- */}

                    <details className="dg-testing">
                        <summary>Tùy chọn kiểm thử (mô phỏng sự cố)</summary>

                        <label>
                            <input
                                type="checkbox"
                                checked={!sendIpn}
                                onChange={e => setSendIpn(!e.target.checked)}
                            />
                            Không gửi IPN cho cửa hàng (mô phỏng lỗi mạng giữa cổng và cửa hàng)
                        </label>

                        <label>
                            <input
                                type="checkbox"
                                checked={noReturn}
                                onChange={e => setNoReturn(e.target.checked)}
                            />
                            Không quay về cửa hàng sau khi thanh toán (mô phỏng khách đóng tab)
                        </label>

                        <p>
                            Bật cả hai để thấy cửa hàng vẫn tự phát hiện đơn đã thanh toán
                            nhờ đối soát khi mở lại đơn hàng.
                        </p>
                    </details>

                </section>

            </main>

            <footer className="dg-footer">
                <Lock size={13} />
                Kết nối được bảo vệ · Cổng thanh toán giả lập phục vụ demo SmartSales
            </footer>

        </div>

    );

}

export default DemoGateway;
