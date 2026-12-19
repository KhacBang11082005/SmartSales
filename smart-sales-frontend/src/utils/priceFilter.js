// =========================================================
// LỌC SẢN PHẨM THEO GIÁ / TÊN (dùng chung khách hàng + admin)
// =========================================================

// Các khoảng giá chọn nhanh. max = null nghĩa là không giới hạn trên.
export const PRICE_PRESETS = [
    { label: "Dưới 1 triệu", min: null, max: 1000000 },
    { label: "1 – 5 triệu", min: 1000000, max: 5000000 },
    { label: "5 – 10 triệu", min: 5000000, max: 10000000 },
    { label: "10 – 20 triệu", min: 10000000, max: 20000000 },
    { label: "Trên 20 triệu", min: 20000000, max: null }
];


// "15.990.000" / "15990000" → 15990000; rỗng hoặc không hợp lệ → null
export function parsePrice(value) {

    const digits = String(value ?? "").replace(/\D/g, "");

    return digits ? Number(digits) : null;
}


// 15990000 → "15.990.000" (để hiển thị trong ô nhập)
export function formatPriceInput(value) {

    const number = parsePrice(value);

    return number === null
        ? ""
        : new Intl.NumberFormat("vi-VN").format(number);
}


// Sản phẩm có nằm trong khoảng [min, max] không (null = bỏ qua cận đó)
export function isInPriceRange(price, min, max) {

    const value = Number(price);

    if (!Number.isFinite(value)) {
        return min === null && max === null;
    }

    if (min !== null && value < min) return false;
    if (max !== null && value > max) return false;

    return true;
}


// Bỏ dấu tiếng Việt để "dien thoai" vẫn khớp "Điện thoại"
export function normalizeText(text) {

    return String(text ?? "")
        .normalize("NFD")
        .replace(/[̀-ͯ]/g, "")
        .replace(/đ/g, "d")
        .replace(/Đ/g, "D")
        .toLowerCase()
        .trim();
}


// Tìm preset khớp đúng với khoảng giá hiện tại (để tô sáng nút)
export function findActivePreset(min, max) {

    return PRICE_PRESETS.findIndex(
        (preset) => preset.min === min && preset.max === max
    );
}
