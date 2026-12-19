import {
    Outlet,
    Link,
    useNavigate,
    useLocation,
    useSearchParams
} from "react-router-dom";

import { useEffect, useRef, useState } from "react";
import { getCategories } from "../services/categoryApi";

import {
    ShoppingCart,
    User,
    LogOut,
    Menu,
    Search,
    ChevronDown,
    Package,
    CircleUserRound,
    Star

} from "lucide-react";

import "./CustomerLayout.css";
import CustomerChatWidget from "../components/chat/CustomerChatWidget";
import useScrollReveal from "../hooks/useScrollReveal";
import logo from "../assets/logo.png";

import { useAuth } from "../context/AuthContext";
import { useCart } from "../context/CartContext";


function CustomerLayout() {

    const {
        user,
        isLoggedIn,
        logout
    } = useAuth();


    const {
        cartItems
    } = useCart();


    const navigate = useNavigate();

    const location = useLocation();

    const mainRef = useRef(null);

    useScrollReveal(mainRef, location.pathname);

    const [categories, setCategories] = useState([]);


    // ==========================================
    // TÌM KIẾM SẢN PHẨM THEO TÊN
    // ==========================================
    //
    // Enter → /products?q=<từ khóa>
    // Đang ở trang /products thì giữ các bộ lọc
    // khác (danh mục, giá, sắp xếp).
    //
    // ==========================================

    const [searchParams] = useSearchParams();

    const isProductsPage = location.pathname === "/products";

    const urlKeyword = isProductsPage ? searchParams.get("q") || "" : "";

    const [searchText, setSearchText] = useState(urlKeyword);

    // URL đổi (Back, Xóa bộ lọc...) → cập nhật lại ô tìm kiếm
    const [syncedKeyword, setSyncedKeyword] = useState(urlKeyword);

    if (syncedKeyword !== urlKeyword) {
        setSyncedKeyword(urlKeyword);
        setSearchText(urlKeyword);
    }

    const handleSearchSubmit = (event) => {

        event.preventDefault();

        const keyword = searchText.trim();

        const next = isProductsPage
            ? new URLSearchParams(searchParams)
            : new URLSearchParams();

        if (keyword) {
            next.set("q", keyword);
        } else {
            next.delete("q");
        }

        const query = next.toString();

        navigate(query ? `/products?${query}` : "/products");
    };


    // ==========================================
    // TÍNH TỔNG SỐ LƯỢNG SẢN PHẨM TRONG GIỎ
    // ==========================================
    //
    // Ví dụ:
    //
    // Sony × 14
    // Dell × 10
    //
    // Badge = 24
    //
    // Nếu giỏ hàng trống:
    // Badge không hiển thị
    //
    // ==========================================

    const cartCount = cartItems.reduce(
        (total, item) => {
            return total + Number(item.quantity || 0);
        },
        0
    );


    // ==========================================
    // LẤY DANH MỤC
    // ==========================================

    useEffect(() => {

        const fetchCategories = async () => {

            try {

                const data =
                    await getCategories();


                console.log(
                    "📂 CATEGORIES FROM API:",
                    data
                );


                setCategories(
                    Array.isArray(data)
                        ? data
                        : []
                );

            } catch (error) {

                console.error(
                    "❌ Không thể lấy danh mục:",
                    error
                );

            }

        };


        fetchCategories();

    }, []);


    // ==========================================
    // DEBUG CART
    // ==========================================

    useEffect(() => {

        console.log(
            "🛒 CART HEADER:",
            cartItems
        );

        console.log(
            "🛒 TỔNG SỐ LƯỢNG:",
            cartCount
        );

    }, [
        cartItems,
        cartCount
    ]);


    // ==========================================
    // ĐĂNG XUẤT
    // ==========================================

    const handleLogout = () => {

        logout();

        navigate("/");

    };


    return (

        <div className="customer-layout">


            {/* ==================================
                HEADER
            ================================== */}

            <header className="customer-header">


                {/* ==================================
                    LOGO
                ================================== */}

                <Link
                    to="/"
                    className="logo"
                >

                    <img
                        src={logo}
                        alt="Smart Sales"
                    />

                </Link>


                {/* ==================================
                    CATEGORY
                ================================== */}

                <div className="category-menu">

                    <button
                        type="button"
                        className="category-btn"
                    >

                        <Menu size={19} />

                        <span>
                            Danh mục
                        </span>

                        <ChevronDown
                            size={16}
                            className="category-arrow"
                        />

                    </button>


                    <div className="category-dropdown">

                        {categories.map(
                            category => (

                                <Link
                                    key={category.id}
                                    to={`/products?category=${encodeURIComponent(
                                        category.name
                                    )}`}
                                >

                                    {category.name}

                                </Link>

                            )
                        )}

                    </div>

                </div>


                {/* ==================================
                    SEARCH
                ================================== */}

                <form
                    className="header-search"
                    role="search"
                    onSubmit={handleSearchSubmit}
                >

                    <Search size={19} />

                    <input
                        type="search"
                        placeholder="Tìm kiếm sản phẩm..."
                        aria-label="Tìm kiếm sản phẩm"
                        value={searchText}
                        onChange={(event) =>
                            setSearchText(event.target.value)
                        }
                    />

                </form>


                {/* ==================================
                    HEADER ACTIONS
                ================================== */}

                <div className="header-actions">


                    {/* ==================================
                        GIỎ HÀNG
                    ================================== */}

                    <Link
                        to="/cart"
                        className="cart-btn"
                        aria-label={
                            cartCount > 0
                                ? `Giỏ hàng, ${cartCount} sản phẩm`
                                : "Giỏ hàng"
                        }
                    >

                        <ShoppingCart
                            size={21}
                        />


                        {/* ==================================
                            BADGE SỐ LƯỢNG

                            Badge chỉ xuất hiện khi
                            giỏ hàng có sản phẩm.

                            Ví dụ:

                            Sony × 14
                            Dell × 10

                            → Badge = 24
                        ================================== */}

                        {cartCount > 0 && (

                            <span className="cart-badge">

                                {cartCount > 99
                                    ? "99+"
                                    : cartCount
                                }

                            </span>

                        )}

                    </Link>


                    {/* ==================================
                        CHƯA ĐĂNG NHẬP
                    ================================== */}

                    {!isLoggedIn ? (

                        <Link
                            to="/login"
                            className="login-btn"
                        >

                            <User size={19} />

                            <span>
                                Đăng nhập
                            </span>

                        </Link>

                    ) : (

                        /* ==================================
                           USER ĐÃ ĐĂNG NHẬP
                        ================================== */

                        <div className="user-area">


                            {/* USER INFO */}

                            <div className="user-info">

                                <User size={19} />

                                <span>

                                    {user?.name ||
                                        user?.fullName ||
                                        user?.username ||
                                        "Tài khoản"}

                                </span>

                                <ChevronDown
                                    size={16}
                                    className="user-arrow"
                                />

                            </div>


                            {/* USER DROPDOWN */}

                            <div className="user-dropdown">


                                {/* THÔNG TIN TÀI KHOẢN */}

                                <Link
                                    to="/account"
                                    className="user-dropdown-item"
                                >

                                    <CircleUserRound
                                        size={18}
                                    />

                                    <span>
                                        Thông tin tài khoản
                                    </span>

                                </Link>

                                <Link
                                    to="/reviews"
                                    className="user-dropdown-item"
                                >
                                    <Star size={18} />

                                    <span>
                                        Đánh giá sản phẩm
                                    </span>
                                </Link>

                                {/* XEM ĐƠN HÀNG */}

                                <Link
                                    to="/orders"
                                    className="user-dropdown-item"
                                >

                                    <Package
                                        size={18}
                                    />

                                    <span>
                                        Xem đơn hàng
                                    </span>

                                </Link>


                                {/* ĐƯỜNG KẺ */}

                                <div className="user-dropdown-divider" />


                                {/* ĐĂNG XUẤT */}

                                <button
                                    type="button"
                                    className="user-dropdown-item logout-dropdown-item"
                                    onClick={handleLogout}
                                >

                                    <LogOut
                                        size={18}
                                    />

                                    <span>
                                        Đăng xuất
                                    </span>

                                </button>

                            </div>

                        </div>

                    )}

                </div>

            </header>


            {/* ==================================
                MAIN
            ================================== */}

            <main
                key={location.pathname}
                ref={mainRef}
                className="customer-main"
            >

                <Outlet />

            </main>


            {/* ==================================
                FOOTER
            ================================== */}

            <footer className="customer-footer">

                <div className="footer-inner">

                    <div className="footer-brand">

                        <h3>
                            Smart <span>Sales</span>
                        </h3>

                        <p>
                            Hệ thống bán hàng thông minh.
                            Sản phẩm chính hãng, giá tốt,
                            giao hàng nhanh.
                        </p>

                    </div>


                    <div className="footer-column">

                        <h4>Mua sắm</h4>

                        <Link to="/products">
                            Tất cả sản phẩm
                        </Link>

                        <Link to="/cart">
                            Giỏ hàng
                        </Link>

                    </div>


                    <div className="footer-column">

                        <h4>Tài khoản</h4>

                        <Link to="/account">
                            Thông tin cá nhân
                        </Link>

                        <Link to="/orders">
                            Đơn hàng của tôi
                        </Link>

                        <Link to="/reviews">
                            Đánh giá của tôi
                        </Link>

                    </div>


                    <div className="footer-column">

                        <h4>Hỗ trợ</h4>

                        <p>
                            Chat trực tuyến với nhân viên
                            ở góc phải màn hình.
                        </p>

                    </div>

                </div>


                <div className="footer-bottom">

                    © 2026 Smart Sales. All rights reserved.

                </div>

            </footer>

            {/* ==================================
                CHAT HỖ TRỢ KHÁCH HÀNG

                Chỉ hiển thị khi khách hàng
                đã đăng nhập.
            ================================== */}

            {isLoggedIn && (
                <CustomerChatWidget />
            )}
        </div>

    );

}


export default CustomerLayout;