import {
    AlertTriangle,
    ArrowDownRight,
    ArrowUpRight,
    LoaderCircle,
    PackageX,
    Sparkles
} from "lucide-react";

import {
    useEffect,
    useState
} from "react";

import { Link } from "react-router-dom";

import { getSalesForecast } from "../../services/statisticsApi";

import {
    formatCompact,
    formatMonth,
    formatNumber,
    formatPrice,
    percentChange
} from "./dashboardFormat";


const URGENCY = {
    OUT_OF_STOCK: {
        label: "Hết hàng",
        tone: "critical",
        icon: <PackageX size={13} aria-hidden="true" />
    },
    URGENT: {
        label: "Gấp",
        tone: "critical",
        icon: <AlertTriangle size={13} aria-hidden="true" />
    },
    SOON: {
        label: "Sắp thiếu",
        tone: "warning",
        icon: null
    }
};

// Bán chậm (< 1 cái/ngày) thì hiển thị theo tháng cho dễ đọc
function formatRate(perDay) {

    if (perDay >= 1) {
        return `${perDay.toLocaleString("vi-VN", { maximumFractionDigits: 1 })}/ngày`;
    }

    return `${Math.max(1, Math.round(perDay * 30))}/tháng`;
}

const KIND_LABEL = {
    ACTUAL: "thực tế",
    CURRENT: "đang diễn ra",
    FORECAST: "dự báo"
};


/* =========================================================
   BIỂU ĐỒ THÁNG: thực tế · tháng này (ước tính) · tháng tới (dự báo)
========================================================= */

function ForecastChart({ months }) {

    const top = Math.max(
        ...months.map((m) =>
            Math.max(
                Number(m.revenue) || 0,
                Number(m.estimate) || 0,
                Number(m.high) || 0
            )
        ),
        0
    );

    const pct = (v) => (top > 0 ? ((Number(v) || 0) / top) * 100 : 0);

    return (
        <div className="fc-chart">

            <ul className="fc-bars">

                {months.map((m) => {

                    const shown = m.kind === "CURRENT" ? m.estimate : m.revenue;

                    const label =
                        `Tháng ${formatMonth(m.month)} (${KIND_LABEL[m.kind]}): ` +
                        (m.kind === "CURRENT"
                            ? `đã bán ${formatPrice(m.revenue)}, ước tính ${formatPrice(m.estimate)}`
                            : m.kind === "FORECAST"
                                ? `${formatPrice(m.revenue)}, khoảng ${formatPrice(m.low)} – ${formatPrice(m.high)}`
                                : formatPrice(m.revenue));

                    return (
                        <li
                            key={m.month}
                            className={`fc-slot ${m.kind.toLowerCase()}`}
                            aria-label={label}
                            title={label}
                        >

                            <div className="fc-plot">

                                {m.kind === "FORECAST" && (
                                    <span
                                        className="fc-range"
                                        style={{
                                            bottom: `${pct(m.low)}%`,
                                            height: `${pct(m.high) - pct(m.low)}%`
                                        }}
                                        aria-hidden="true"
                                    />
                                )}

                                <span
                                    className="fc-value"
                                    style={{
                                        bottom: `calc(${Math.max(
                                            pct(shown),
                                            m.kind === "FORECAST" ? pct(m.high) : 0
                                        )}% + 4px)`
                                    }}
                                    aria-hidden="true"
                                >
                                    {formatCompact(shown)}
                                </span>

                                <span
                                    className="fc-bar"
                                    style={{ height: `${pct(shown)}%` }}
                                    aria-hidden="true"
                                >
                                    {m.kind === "CURRENT" && Number(m.estimate) > 0 && (
                                        <span
                                            className="fc-bar-done"
                                            style={{
                                                height: `${((Number(m.revenue) || 0) / Number(m.estimate)) * 100}%`
                                            }}
                                        />
                                    )}
                                </span>

                            </div>

                            <span className="fc-month" aria-hidden="true">
                                {formatMonth(m.month).replace(/\/\d\d(\d\d)$/, "/$1")}
                            </span>

                        </li>
                    );
                })}

            </ul>

            <div className="fc-legend" aria-hidden="true">
                <span><i className="fc-key actual" />Thực tế</span>
                <span><i className="fc-key current" />Tháng này (phần mờ là ước tính)</span>
                <span><i className="fc-key forecast" />Dự báo · khoảng ~80%</span>
            </div>

        </div>
    );
}


/* =========================================================
   THẺ DỰ BÁO DOANH THU
========================================================= */

function RevenueForecastCard({ data }) {

    const change = data.enoughData
        ? percentChange(data.nextMonthForecast, data.currentMonthEstimate)
        : null;

    return (
        <div className="dash-card fc-card">

            <div className="dash-card-head">
                <div>
                    <h2>Dự báo doanh thu tháng {formatMonth(data.nextMonth)}</h2>
                    <p>Từ doanh thu đơn hoàn thành các tháng trước</p>
                </div>
            </div>

            {data.enoughData ? (

                <div className="fc-headline">

                    <strong className="dash-kpi-value">
                        {formatPrice(data.nextMonthForecast)}
                    </strong>

                    <span className="fc-range-text">
                        Khả năng cao trong khoảng{" "}
                        <strong>{formatCompact(data.nextMonthLow)} ₫</strong>
                        {" – "}
                        <strong>{formatCompact(data.nextMonthHigh)} ₫</strong>
                    </span>

                    {change !== null && (
                        <span className={change >= 0 ? "dash-delta up" : "dash-delta down"}>
                            {change >= 0
                                ? <ArrowUpRight size={15} aria-hidden="true" />
                                : <ArrowDownRight size={15} aria-hidden="true" />
                            }
                            <strong>
                                {change >= 0 ? "+" : "−"}
                                {Math.abs(change).toLocaleString("vi-VN", { maximumFractionDigits: 1 })}%
                            </strong>
                            <span>so với ước tính tháng này</span>
                        </span>
                    )}

                </div>

            ) : (

                <div className="fc-notice">
                    Chưa đủ dữ liệu để dự báo tháng tới: cần ít nhất{" "}
                    <strong>{data.minMonths} tháng</strong> bán hàng trọn vẹn
                    (hiện có {data.completeMonths}).
                </div>

            )}

            <ForecastChart months={data.months} />

            <div className="dash-card-foot">
                <span>
                    Tháng này: đã bán <strong>{formatPrice(data.currentMonthToDate)}</strong>
                </span>
                <span>
                    Ước tính cả tháng <strong>{formatPrice(data.currentMonthEstimate)}</strong>
                </span>
            </div>

        </div>
    );
}


/* =========================================================
   THẺ GỢI Ý NHẬP HÀNG
========================================================= */

function RestockCard({ data, basePath }) {

    const rows = data.restock;

    return (
        <div className="dash-card fc-card">

            <div className="dash-card-head">
                <div>
                    <h2>Gợi ý nhập hàng</h2>
                    <p>
                        Đủ bán {data.coverDays} ngày tới, theo tốc độ bán gần đây
                    </p>
                </div>
                <Link to={`${basePath}/products`} className="dash-text-btn">
                    Sản phẩm →
                </Link>
            </div>

            {!data.restockEnoughData ? (

                <div className="dash-empty">
                    Cần ít nhất {data.restockMinDays} ngày bán hàng để tính tốc độ bán.
                </div>

            ) : rows.length === 0 ? (

                <div className="dash-empty">
                    Tồn kho hiện tại đủ bán cho {data.coverDays} ngày tới.
                </div>

            ) : (

                <div className="dash-table-scroll">
                    <table className="dash-table fc-restock">
                        <thead>
                            <tr>
                                <th>Sản phẩm</th>
                                <th className="num">Tốc độ bán</th>
                                <th className="num">Còn</th>
                                <th className="num">Nên nhập</th>
                            </tr>
                        </thead>
                        <tbody>
                            {rows.map((p) => {

                                const urgency = URGENCY[p.urgency] || URGENCY.SOON;

                                return (
                                    <tr key={p.productId}>
                                        <td>
                                            <span className="dash-cell-title">{p.productName}</span>
                                            <small>
                                                {p.categoryName ? `${p.categoryName} · ` : ""}
                                                dự báo bán {formatNumber(p.forecastNext30Days)} / 30 ngày
                                            </small>
                                        </td>
                                        <td className="num">
                                            {formatRate(p.dailyRate)}
                                        </td>
                                        <td className="num">
                                            <span className={`dash-chip ${urgency.tone}`}>
                                                {urgency.icon}
                                                {p.stock <= 0
                                                    ? urgency.label
                                                    : `${formatNumber(p.stock)} · ~${p.daysOfStockLeft} ngày`}
                                            </span>
                                        </td>
                                        <td className="num">
                                            <strong className="fc-suggest">
                                                +{formatNumber(p.suggestedQuantity)}
                                            </strong>
                                        </td>
                                    </tr>
                                );
                            })}
                        </tbody>
                    </table>
                </div>

            )}

        </div>
    );
}


/* =========================================================
   SECTION
========================================================= */

function DashboardForecast({ basePath = "/admin" }) {

    const [data, setData] = useState(null);

    const [error, setError] = useState(false);


    useEffect(() => {

        let cancelled = false;

        getSalesForecast()
            .then((result) => {
                if (!cancelled) setData(result);
            })
            .catch((err) => {
                console.error("❌ Forecast error:", err);
                if (!cancelled) setError(true);
            });

        return () => {
            cancelled = true;
        };

    }, []);


    return (
        <section className="dash-section" aria-labelledby="dash-forecast-title">

            <div className="dash-section-head">
                <h2 id="dash-forecast-title">
                    <Sparkles size={18} aria-hidden="true" className="fc-title-icon" />
                    Dự báo &amp; gợi ý nhập hàng
                </h2>
                {data && (
                    <span className="fc-method">Mô hình: {data.method}</span>
                )}
            </div>

            {error ? (

                <div className="dash-card dash-empty">
                    Không thể tải dự báo lúc này.
                </div>

            ) : !data ? (

                <div className="dash-card fc-loading">
                    <LoaderCircle size={22} className="admin-loading-icon" />
                    <span>Đang tính dự báo...</span>
                </div>

            ) : (

                <div className="dash-row one-one">
                    <RevenueForecastCard data={data} />
                    <RestockCard data={data} basePath={basePath} />
                </div>

            )}

        </section>
    );
}


export default DashboardForecast;
