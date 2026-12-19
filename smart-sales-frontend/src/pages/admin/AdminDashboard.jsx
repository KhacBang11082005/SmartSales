import {
    AlertTriangle,
    ArrowDownRight,
    ArrowUpRight,
    Boxes,
    ClipboardList,
    LoaderCircle,
    PackageX,
    ShoppingCart,
    TrendingUp,
    Users,
    Wallet,
    XCircle
} from "lucide-react";

import {
    useEffect,
    useState
} from "react";

import { Link } from "react-router-dom";

import {
    getDashboardOverview,
    getTopSellingProducts
} from "../../services/statisticsApi";

import "./AdminDashboard.css";


/* =========================================================
   FORMAT
========================================================= */

const numberFormat = new Intl.NumberFormat("vi-VN");

function formatPrice(value) {
    return numberFormat.format(Number(value) || 0) + " ₫";
}

function formatNumber(value) {
    return numberFormat.format(Number(value) || 0);
}

// 12.500.000 → "12,5 tr" (dùng cho trục biểu đồ)
function formatCompact(value) {

    const n = Number(value) || 0;

    const fmt = (x) =>
        new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 1 }).format(x);

    if (n >= 1e9) return fmt(n / 1e9) + " tỷ";
    if (n >= 1e6) return fmt(n / 1e6) + " tr";
    if (n >= 1e3) return fmt(n / 1e3) + " k";

    return fmt(n);
}

function formatDay(isoDate) {
    const [, m, d] = isoDate.split("-");
    return `${d}/${m}`;
}

function formatDateTime(value) {

    if (!value) return "";

    return new Date(value).toLocaleString("vi-VN", {
        hour: "2-digit",
        minute: "2-digit",
        day: "2-digit",
        month: "2-digit"
    });
}

// % thay đổi so với kỳ trước; null nếu kỳ trước = 0
function percentChange(current, previous) {

    const cur = Number(current) || 0;
    const prev = Number(previous) || 0;

    if (prev === 0) return null;

    return ((cur - prev) / prev) * 100;
}


const ORDER_STATUSES = [
    { key: "pendingOrders", status: "PENDING", label: "Chờ xác nhận" },
    { key: "confirmedOrders", status: "CONFIRMED", label: "Đã xác nhận" },
    { key: "processingOrders", status: "PROCESSING", label: "Đang xử lý" },
    { key: "completedOrders", status: "COMPLETED", label: "Hoàn thành" },
    { key: "cancelledOrders", status: "CANCELLED", label: "Đã hủy" }
];

const STATUS_LABEL = Object.fromEntries(
    ORDER_STATUSES.map((s) => [s.status, s.label])
);


/* =========================================================
   THẺ CHỈ SỐ
========================================================= */

function Delta({ current, previous }) {

    const change = percentChange(current, previous);

    if (change === null) {
        return (
            <span className="dash-delta neutral">
                Chưa có dữ liệu cùng kỳ tháng trước
            </span>
        );
    }

    const up = change >= 0;

    return (
        <span className={up ? "dash-delta up" : "dash-delta down"}>

            {up
                ? <ArrowUpRight size={15} aria-hidden="true" />
                : <ArrowDownRight size={15} aria-hidden="true" />
            }

            <strong>
                {up ? "+" : "−"}
                {Math.abs(change).toLocaleString("vi-VN", { maximumFractionDigits: 1 })}%
            </strong>

            <span>so với cùng kỳ tháng trước</span>

        </span>
    );
}


function KpiCard({ icon, tone, label, value, children, to }) {

    const content = (
        <>
            <div className="dash-kpi-top">
                <span className="dash-kpi-label">{label}</span>
                <span className={`dash-kpi-icon ${tone}`}>{icon}</span>
            </div>

            <strong className="dash-kpi-value">{value}</strong>

            <div className="dash-kpi-foot">{children}</div>
        </>
    );

    return to
        ? <Link to={to} className="dash-card dash-kpi is-link">{content}</Link>
        : <div className="dash-card dash-kpi">{content}</div>;
}


/* =========================================================
   BIỂU ĐỒ DOANH THU 30 NGÀY (cột)
========================================================= */

function RevenueChart({ data }) {

    const [active, setActive] = useState(null);

    const [showTable, setShowTable] = useState(false);

    const max = Math.max(...data.map((d) => Number(d.revenue) || 0), 0);

    // Làm tròn trục lên mốc đẹp (1, 2, 5 × 10^n)
    const niceMax = (() => {
        if (max <= 0) return 1;
        const pow = 10 ** Math.floor(Math.log10(max));
        const step = [1, 2, 5, 10].find((s) => s * pow >= max);
        return step * pow;
    })();

    const ticks = [niceMax, niceMax / 2, 0];

    const total = data.reduce((sum, d) => sum + (Number(d.revenue) || 0), 0);

    const totalOrders = data.reduce((sum, d) => sum + (Number(d.orders) || 0), 0);

    const activeItem = active !== null ? data[active] : null;

    return (
        <div className="dash-card dash-revenue">

            <div className="dash-card-head">

                <div>
                    <h2>Doanh thu 30 ngày qua</h2>
                    <p>
                        <strong>{formatPrice(total)}</strong>
                        {" "}từ {formatNumber(totalOrders)} đơn hoàn thành
                    </p>
                </div>

                <button
                    type="button"
                    className="dash-text-btn"
                    onClick={() => setShowTable((v) => !v)}
                    aria-expanded={showTable}
                >
                    {showTable ? "Xem biểu đồ" : "Xem dạng bảng"}
                </button>

            </div>

            {showTable ? (

                <div className="dash-table-scroll">
                    <table className="dash-table">
                        <thead>
                            <tr>
                                <th>Ngày</th>
                                <th className="num">Đơn hoàn thành</th>
                                <th className="num">Doanh thu</th>
                            </tr>
                        </thead>
                        <tbody>
                            {[...data].reverse().map((d) => (
                                <tr key={d.date}>
                                    <td>{formatDay(d.date)}</td>
                                    <td className="num">{formatNumber(d.orders)}</td>
                                    <td className="num">{formatPrice(d.revenue)}</td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>

            ) : (

                <div className="dash-chart">

                    <div className="dash-chart-axis" aria-hidden="true">
                        {ticks.map((t) => (
                            <span key={t}>{max > 0 || t === 0 ? formatCompact(t) : ""}</span>
                        ))}
                    </div>

                    <div
                        className="dash-chart-plot"
                        onMouseLeave={() => setActive(null)}
                    >

                        <div className="dash-chart-grid" aria-hidden="true">
                            {ticks.map((t) => <span key={t} />)}
                        </div>

                        <div className="dash-chart-bars" role="list">

                            {data.map((d, i) => {

                                const value = Number(d.revenue) || 0;

                                const height = (value / niceMax) * 100;

                                return (
                                    <div
                                        key={d.date}
                                        role="listitem"
                                        tabIndex={0}
                                        className={
                                            active === i
                                                ? "dash-bar-slot active"
                                                : "dash-bar-slot"
                                        }
                                        aria-label={`${formatDay(d.date)}: ${formatPrice(value)}, ${d.orders} đơn`}
                                        onMouseEnter={() => setActive(i)}
                                        onFocus={() => setActive(i)}
                                        onBlur={() => setActive(null)}
                                    >
                                        <span
                                            className={value > 0 ? "dash-bar" : "dash-bar empty"}
                                            style={{ height: value > 0 ? `max(${height}%, 3px)` : undefined }}
                                        />
                                    </div>
                                );
                            })}

                        </div>

                        {max <= 0 && (
                            <div className="dash-chart-empty">
                                Chưa có doanh thu trong 30 ngày qua
                            </div>
                        )}

                        {activeItem && max > 0 && (
                            <div
                                className="dash-tooltip"
                                style={(() => {
                                    const x = (active + 0.5) / data.length;
                                    const h = ((Number(activeItem.revenue) || 0) / niceMax) * 100;
                                    // Ở sát mép thì lệch tooltip vào trong
                                    const shift = x < 0.15 ? -15 : x > 0.85 ? -85 : -50;
                                    return {
                                        left: `${x * 100}%`,
                                        bottom: `calc(${Math.min(h, 100)}% + 8px)`,
                                        transform: `translateX(${shift}%)`
                                    };
                                })()}
                                role="status"
                            >
                                <strong>{formatPrice(activeItem.revenue)}</strong>
                                <span>
                                    {formatDay(activeItem.date)} · {formatNumber(activeItem.orders)} đơn
                                </span>
                            </div>
                        )}

                    </div>

                    <div className="dash-chart-x" aria-hidden="true">
                        {data.map((d, i) => (
                            <span
                                key={d.date}
                                className={
                                    i % 10 === 0 || i === data.length - 1
                                        ? ""
                                        : "minor"
                                }
                            >
                                {i % 5 === 0 || i === data.length - 1
                                    ? formatDay(d.date)
                                    : ""}
                            </span>
                        ))}
                    </div>

                </div>

            )}

        </div>
    );
}


/* =========================================================
   DANH SÁCH THANH NGANG (trạng thái đơn, tồn kho danh mục)
========================================================= */

function MeterList({ rows, max, compact = false }) {

    return (
        <ul className={compact ? "dash-meters compact" : "dash-meters"}>
            {rows.map((row) => (
                <li key={row.label} className={row.muted ? "muted" : ""}>
                    <span className="dash-meter-name">{row.label}</span>
                    <span className="dash-meter-track">
                        <span
                            className="dash-meter-fill"
                            style={{
                                width: max > 0 && row.value > 0
                                    ? `max(${(row.value / max) * 100}%, 4px)`
                                    : 0
                            }}
                        />
                    </span>
                    <span className="dash-meter-value">
                        <strong>{formatNumber(row.value)}</strong>
                        {row.sub && <small>{row.sub}</small>}
                    </span>
                </li>
            ))}
        </ul>
    );
}


/* =========================================================
   DASHBOARD
========================================================= */

function AdminDashboard({
    basePath = "/admin",
    title = "Tổng quan hệ thống",
    subtitle = "Theo dõi hoạt động kinh doanh của Smart Sales."
}) {

    const [overview, setOverview] = useState(null);

    const [topProducts, setTopProducts] = useState([]);

    const [loading, setLoading] = useState(true);

    const [error, setError] = useState("");


    useEffect(() => {

        let cancelled = false;

        Promise.all([
            getDashboardOverview(),
            getTopSellingProducts()
        ])
            .then(([overviewData, topData]) => {
                if (cancelled) return;
                setOverview(overviewData);
                setTopProducts(Array.isArray(topData) ? topData : []);
            })
            .catch((err) => {
                console.error("❌ Dashboard error:", err);
                if (!cancelled) setError("Không thể tải dữ liệu Dashboard.");
            })
            .finally(() => {
                if (!cancelled) setLoading(false);
            });

        return () => {
            cancelled = true;
        };

    }, []);


    if (loading) {
        return (
            <div className="admin-loading">
                <LoaderCircle size={30} className="admin-loading-icon" />
                <span>Đang tải Dashboard...</span>
            </div>
        );
    }


    if (error || !overview) {
        return (
            <div className="admin-error">
                <XCircle size={24} />
                <div>
                    <strong>Có lỗi xảy ra</strong>
                    <p>{error || "Không có dữ liệu."}</p>
                </div>
            </div>
        );
    }


    const o = overview;

    const ordersToHandle =
        o.pendingOrders + o.confirmedOrders + o.processingOrders;

    const totalOrders = ORDER_STATUSES.reduce((sum, s) => sum + (o[s.key] || 0), 0);

    const statusRows = ORDER_STATUSES.map((s) => ({
        label: s.label,
        value: o[s.key] || 0,
        sub: totalOrders > 0
            ? `${Math.round(((o[s.key] || 0) / totalOrders) * 100)}%`
            : null,
        muted: s.status === "CANCELLED"
    }));

    const categoryRows = o.stockByCategory.map((c) => ({
        label: c.categoryName,
        value: c.quantity,
        sub: formatCompact(c.value) + " ₫"
    }));

    const maxCategoryQty = Math.max(...categoryRows.map((r) => r.value), 0);

    const today = new Date().toLocaleDateString("vi-VN", {
        weekday: "long",
        day: "2-digit",
        month: "2-digit",
        year: "numeric"
    });


    return (

        <div className="admin-dashboard">


            {/* ================= HEADER ================= */}

            <div className="dash-header">
                <div>
                    <h1>{title}</h1>
                    <p>{subtitle}</p>
                </div>
                <span className="dash-date">{today}</span>
            </div>


            {/* ================= KPI ================= */}

            <div className="dash-kpi-grid">

                <KpiCard
                    icon={<TrendingUp size={20} />}
                    tone="blue"
                    label="Doanh thu tháng này"
                    value={formatPrice(o.revenueThisMonth)}
                >
                    <Delta
                        current={o.revenueThisMonth}
                        previous={o.revenueLastMonthSamePeriod}
                    />
                </KpiCard>

                <KpiCard
                    icon={<ShoppingCart size={20} />}
                    tone="violet"
                    label="Đơn hàng tháng này"
                    value={formatNumber(o.ordersThisMonth)}
                >
                    <Delta
                        current={o.ordersThisMonth}
                        previous={o.ordersLastMonthSamePeriod}
                    />
                    <span className="dash-kpi-note">
                        Hôm nay: <strong>{formatNumber(o.ordersToday)}</strong> đơn
                    </span>
                </KpiCard>

                <KpiCard
                    icon={<ClipboardList size={20} />}
                    tone="amber"
                    label="Đơn cần xử lý"
                    value={formatNumber(ordersToHandle)}
                    to={`${basePath}/orders`}
                >
                    <span className="dash-kpi-note">
                        <strong>{formatNumber(o.pendingOrders)}</strong> chờ xác nhận ·{" "}
                        <strong>{formatNumber(o.processingOrders)}</strong> đang xử lý
                    </span>
                </KpiCard>

                <KpiCard
                    icon={<Users size={20} />}
                    tone="teal"
                    label="Khách hàng"
                    value={formatNumber(o.totalCustomers)}
                    to={`${basePath}/customers`}
                >
                    <span className="dash-kpi-note">
                        <strong>+{formatNumber(o.newCustomersThisMonth)}</strong> khách mới tháng này
                    </span>
                </KpiCard>

            </div>


            {/* ================= DOANH THU + TRẠNG THÁI ĐƠN ================= */}

            <div className="dash-row two-one">

                <RevenueChart data={o.dailyRevenue} />

                <div className="dash-card">

                    <div className="dash-card-head">
                        <div>
                            <h2>Trạng thái đơn hàng</h2>
                            <p>{formatNumber(totalOrders)} đơn từ trước đến nay</p>
                        </div>
                    </div>

                    <MeterList
                        compact
                        rows={statusRows}
                        max={Math.max(...statusRows.map((r) => r.value), 0)}
                    />

                    <div className="dash-card-foot">
                        <span>Tổng doanh thu đã hoàn thành</span>
                        <strong>{formatPrice(o.revenueAllTime)}</strong>
                    </div>

                </div>

            </div>


            {/* ================= TỒN KHO ================= */}

            <section className="dash-section" aria-labelledby="dash-stock-title">

                <div className="dash-section-head">
                    <h2 id="dash-stock-title">Tồn kho</h2>
                    <Link to={`${basePath}/products`} className="dash-text-btn">
                        Quản lý sản phẩm →
                    </Link>
                </div>

                <div className="dash-stock-grid">

                    <div className="dash-card dash-stock-stat">
                        <span className="dash-kpi-icon blue"><Boxes size={18} /></span>
                        <div>
                            <span>Tổng số lượng tồn</span>
                            <strong>{formatNumber(o.totalStockQuantity)}</strong>
                            <small>{formatNumber(o.totalProducts)} sản phẩm</small>
                        </div>
                    </div>

                    <div className="dash-card dash-stock-stat">
                        <span className="dash-kpi-icon teal"><Wallet size={18} /></span>
                        <div>
                            <span>Giá trị tồn kho</span>
                            <strong title={formatPrice(o.inventoryValue)}>
                                {formatCompact(o.inventoryValue)} ₫
                            </strong>
                            <small>{formatPrice(o.inventoryValue)} · theo giá bán</small>
                        </div>
                    </div>

                    <div className="dash-card dash-stock-stat">
                        <span className="dash-kpi-icon critical"><PackageX size={18} /></span>
                        <div>
                            <span>Hết hàng</span>
                            <strong>{formatNumber(o.outOfStockProducts)}</strong>
                            <small>sản phẩm đang bán</small>
                        </div>
                    </div>

                    <div className="dash-card dash-stock-stat">
                        <span className="dash-kpi-icon warning"><AlertTriangle size={18} /></span>
                        <div>
                            <span>Sắp hết hàng</span>
                            <strong>{formatNumber(o.lowStockProducts)}</strong>
                            <small>còn ≤ {o.lowStockThreshold} sản phẩm</small>
                        </div>
                    </div>

                </div>

                <div className="dash-row one-one">

                    <div className="dash-card">

                        <div className="dash-card-head">
                            <div>
                                <h2>Cần nhập thêm hàng</h2>
                                <p>Sản phẩm đang bán còn ≤ {o.lowStockThreshold} cái</p>
                            </div>
                        </div>

                        {o.lowStockList.length === 0 ? (

                            <div className="dash-empty">
                                Tất cả sản phẩm đều còn đủ hàng.
                            </div>

                        ) : (

                            <div className="dash-table-scroll">
                                <table className="dash-table">
                                    <thead>
                                        <tr>
                                            <th>Sản phẩm</th>
                                            <th className="num">Còn lại</th>
                                            <th>Tình trạng</th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {o.lowStockList.map((p) => (
                                            <tr key={p.id}>
                                                <td>
                                                    <span className="dash-cell-title">{p.name}</span>
                                                    <small>{p.categoryName}</small>
                                                </td>
                                                <td className="num">
                                                    <strong>{formatNumber(p.quantity)}</strong>
                                                </td>
                                                <td>
                                                    {p.quantity <= 0 ? (
                                                        <span className="dash-chip critical">
                                                            <PackageX size={13} aria-hidden="true" />
                                                            Hết hàng
                                                        </span>
                                                    ) : (
                                                        <span className="dash-chip warning">
                                                            <AlertTriangle size={13} aria-hidden="true" />
                                                            Sắp hết
                                                        </span>
                                                    )}
                                                </td>
                                            </tr>
                                        ))}
                                    </tbody>
                                </table>
                            </div>

                        )}

                    </div>

                    <div className="dash-card">

                        <div className="dash-card-head">
                            <div>
                                <h2>Tồn kho theo danh mục</h2>
                                <p>Số lượng còn trong kho · giá trị</p>
                            </div>
                        </div>

                        {categoryRows.length === 0 ? (
                            <div className="dash-empty">Chưa có sản phẩm.</div>
                        ) : (
                            <MeterList rows={categoryRows} max={maxCategoryQty} />
                        )}

                    </div>

                </div>

            </section>


            {/* ================= BÁN CHẠY + ĐƠN GẦN ĐÂY ================= */}

            <div className="dash-row one-one">

                <div className="dash-card">

                    <div className="dash-card-head">
                        <div>
                            <h2>Top sản phẩm bán chạy</h2>
                            <p>Theo số lượng đã bán (đơn hoàn thành)</p>
                        </div>
                    </div>

                    {topProducts.length === 0 ? (

                        <div className="dash-empty">Chưa có dữ liệu sản phẩm bán chạy.</div>

                    ) : (

                        <ol className="dash-top-list">
                            {topProducts.map((p, index) => (
                                <li key={p.productId || index}>
                                    <span className="dash-rank">{index + 1}</span>
                                    <span className="dash-top-info">
                                        <span className="dash-cell-title">{p.productName}</span>
                                        <small>Đã bán {formatNumber(p.totalQuantitySold)}</small>
                                    </span>
                                    <strong>{formatPrice(p.totalRevenue)}</strong>
                                </li>
                            ))}
                        </ol>

                    )}

                </div>

                <div className="dash-card">

                    <div className="dash-card-head">
                        <div>
                            <h2>Đơn hàng gần đây</h2>
                            <p>{o.recentOrders.length} đơn mới nhất</p>
                        </div>
                        <Link to={`${basePath}/orders`} className="dash-text-btn">
                            Xem tất cả →
                        </Link>
                    </div>

                    {o.recentOrders.length === 0 ? (

                        <div className="dash-empty">Chưa có đơn hàng.</div>

                    ) : (

                        <div className="dash-table-scroll no-limit">
                            <table className="dash-table dash-recent">
                                <thead>
                                    <tr>
                                        <th>Đơn</th>
                                        <th className="dash-col-customer">Khách hàng</th>
                                        <th className="num">Tổng tiền</th>
                                        <th>Trạng thái</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {o.recentOrders.map((order) => (
                                        <tr key={order.id}>
                                            <td>
                                                <span className="dash-cell-title">#{order.id}</span>
                                                <small>{formatDateTime(order.orderDate)}</small>
                                            </td>
                                            <td className="dash-col-customer">{order.customerName}</td>
                                            <td className="num">{formatPrice(order.totalAmount)}</td>
                                            <td>
                                                <span className={`dash-status ${String(order.status).toLowerCase()}`}>
                                                    {STATUS_LABEL[order.status] || order.status}
                                                </span>
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>

                    )}

                </div>

            </div>

        </div>

    );

}


export default AdminDashboard;
