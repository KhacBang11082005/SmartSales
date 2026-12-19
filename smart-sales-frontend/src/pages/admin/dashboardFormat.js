// Định dạng số liệu dùng chung cho Dashboard

const numberFormat = new Intl.NumberFormat("vi-VN");

export function formatPrice(value) {
    return numberFormat.format(Number(value) || 0) + " ₫";
}

export function formatNumber(value) {
    return numberFormat.format(Number(value) || 0);
}

// 12.500.000 → "12,5 tr" (dùng cho trục biểu đồ)
export function formatCompact(value) {

    const n = Number(value) || 0;

    const fmt = (x) =>
        new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 1 }).format(x);

    if (n >= 1e9) return fmt(n / 1e9) + " tỷ";
    if (n >= 1e6) return fmt(n / 1e6) + " tr";
    if (n >= 1e3) return fmt(n / 1e3) + " k";

    return fmt(n);
}

// "2027-01" → "01/2027"
export function formatMonth(yearMonth) {
    const [y, m] = String(yearMonth).split("-");
    return `${m}/${y}`;
}

// % thay đổi so với kỳ trước; null nếu kỳ trước = 0
export function percentChange(current, previous) {

    const cur = Number(current) || 0;
    const prev = Number(previous) || 0;

    if (prev === 0) return null;

    return ((cur - prev) / prev) * 100;
}
