
import { Link } from "react-router-dom";
import { useEffect, useState, useRef } from "react";

import {
    ArrowRight,
    Headphones,
    Laptop,
    Smartphone,
    ShoppingBag,
    Tv,
    Camera,
    Tablet,
    Watch,
    Package,
    Sparkles,
    ShieldCheck,
    Truck,
    Flame
} from "lucide-react";

import "./Home.css";

import { getProducts } from "../../services/productApi";
import { getCategories } from "../../services/categoryApi";
import { getTopSellingProducts } from "../../services/statisticsApi";


/* =========================================================
   ICON DANH MỤC
========================================================= */

/*
 * Giữ icon cũ cho các danh mục hiện tại.
 * Các danh mục mới thêm từ Admin sẽ tự động được
 * chọn icon phù hợp theo tên.
 */


/* =========================================================
   XỬ LÝ URL ẢNH SẢN PHẨM
========================================================= */

/*
 * Backend lưu:
 *
 * /uploads/abc.jpg
 *
 * Frontend cần chuyển thành:
 *
 * http://localhost:8080/uploads/abc.jpg
 */

function getImageUrl(imageUrl) {

    if (!imageUrl) {
        return "";
    }

    // Nếu đã là URL đầy đủ thì giữ nguyên
    if (
        imageUrl.startsWith("http://") ||
        imageUrl.startsWith("https://")
    ) {
        return imageUrl;
    }

    // Nếu là ảnh upload từ Backend
    return `http://localhost:8080${imageUrl}`;
    }


/* =========================================================
   TỰ ĐỘNG CHỌN ICON DANH MỤC
========================================================= */

const getCategoryIcon = (name) => {

    if (!name) {
        return Package;
    }

    const categoryName = name.toLowerCase();


    /* Điện thoại */
    if (
        categoryName.includes("điện thoại") ||
        categoryName.includes("smartphone") ||
        categoryName.includes("phone")
    ) {
        return Smartphone;
    }


    /* Laptop */
    if (
        categoryName.includes("laptop") ||
        categoryName.includes("máy tính xách tay")
    ) {
        return Laptop;
    }


    /* Tai nghe */
    if (
        categoryName.includes("tai nghe") ||
        categoryName.includes("headphone") ||
        categoryName.includes("earphone") ||
        categoryName.includes("earbuds")
    ) {
        return Headphones;
    }


    /* Phụ kiện */
    if (
        categoryName.includes("phụ kiện") ||
        categoryName.includes("accessory")
    ) {
        return ShoppingBag;
    }


    /* Tivi */
    if (
        categoryName.includes("tivi") ||
        categoryName.includes("tv")
    ) {
        return Tv;
    }


    /* Camera */
    if (
        categoryName.includes("camera") ||
        categoryName.includes("máy ảnh")
    ) {
        return Camera;
    }


    /* Máy tính bảng */
    if (
        categoryName.includes("tablet") ||
        categoryName.includes("máy tính bảng")
    ) {
        return Tablet;
    }


    /* Đồng hồ */
    if (
        categoryName.includes("đồng hồ") ||
        categoryName.includes("smartwatch")
    ) {
        return Watch;
    }


    /* Không xác định */
    return Package;
};


/* =========================================================
   FORMAT GIÁ
========================================================= */

function formatPrice(price) {

    if (price === null || price === undefined) {
        return "Liên hệ";
    }

    return new Intl.NumberFormat("vi-VN").format(price) + " ₫";

}


/* =========================================================
   HOME
========================================================= */

function Home() {

    const [products, setProducts] = useState([]);

    const [categories, setCategories] = useState([]);

    const [loading, setLoading] = useState(true);

    const [error, setError] = useState("");


    /* =====================================================
       SẢN PHẨM BÁN CHẠY
    ===================================================== */

    const [topSellingProducts, setTopSellingProducts] =
        useState([]);


    /* =====================================================
       ĐIỀU KHIỂN KÉO DANH MỤC
    ===================================================== */

    const categoryGridRef = useRef(null);

    const isDragging = useRef(false);

    const startX = useRef(0);

    const scrollLeft = useRef(0);

    const hasDragged = useRef(false);


    /* =====================================================
       LẤY DỮ LIỆU TRANG CHỦ
    ===================================================== */

    useEffect(() => {

        const fetchHomeData = async () => {

            try {

                setLoading(true);

                setError("");


                /* =========================
                   LẤY SẢN PHẨM
                ========================= */

                const productData =
                    await getProducts();

                console.log(
                    "📦 Sản phẩm trang chủ:",
                    productData
                );


                let loadedProducts = [];


                if (Array.isArray(productData)) {

                    loadedProducts = productData;

                } else if (
                    Array.isArray(productData?.content)
                ) {

                    loadedProducts =
                        productData.content;

                }


                setProducts(loadedProducts);


                /* =========================
                   LẤY DANH MỤC
                ========================= */

                const categoryData =
                    await getCategories();

                console.log(
                    "📂 Danh mục trang chủ:",
                    categoryData
                );


                if (Array.isArray(categoryData)) {

                    setCategories(categoryData);

                } else if (
                    Array.isArray(categoryData?.content)
                ) {

                    setCategories(
                        categoryData.content
                    );

                } else {

                    setCategories([]);

                }


                /* =================================================
                   LẤY SẢN PHẨM BÁN CHẠY
                ================================================= */

                try {

                    const topSellingData =
                        await getTopSellingProducts();

                    console.log(
                        "🔥 Sản phẩm bán chạy:",
                        topSellingData
                    );


                    if (Array.isArray(topSellingData)) {

                        setTopSellingProducts(
                            topSellingData
                        );

                    } else if (
                        Array.isArray(
                            topSellingData?.content
                        )
                    ) {

                        setTopSellingProducts(
                            topSellingData.content
                        );

                    } else {

                        setTopSellingProducts([]);

                    }

                } catch (topSellingError) {

                    /*
                     * Nếu API bán chạy lỗi thì KHÔNG
                     * làm ảnh hưởng đến trang Home.
                     *
                     * Các sản phẩm bình thường vẫn
                     * hiển thị như cũ.
                     */

                    console.error(
                        "❌ Không lấy được sản phẩm bán chạy:",
                        topSellingError
                    );

                    setTopSellingProducts([]);

                }


            } catch (error) {

                console.error(
                    "❌ Không lấy được dữ liệu trang chủ:",
                    error
                );

                setError(
                    "Không thể tải dữ liệu trang chủ."
                );

            } finally {

                setLoading(false);

            }

        };


        fetchHomeData();

    }, []);


    /* =====================================================
       GHÉP THÔNG TIN SẢN PHẨM BÁN CHẠY
    ===================================================== */

    /*
     * API thống kê chỉ trả:
     *
     * productId
     * productName
     * totalQuantitySold
     *
     * Trong khi giao diện cần:
     *
     * imageUrl
     * price
     * category
     * description
     *
     * Vì vậy lấy productId từ thống kê rồi
     * tìm sản phẩm tương ứng trong products.
     */

    const bestSellingProducts =
        topSellingProducts
            .map((item) => {

                const product =
                    products.find(
                        (p) =>
                            Number(p.id) ===
                            Number(item.productId)
                    );


                /*
                 * Nếu sản phẩm trong thống kê
                 * không còn tồn tại trong danh sách
                 * sản phẩm hiện tại thì bỏ qua.
                 */

                if (!product) {
                    return null;
                }


                return {

                    ...product,

                    /*
                     * Số lượng thực tế đã bán
                     */

                    totalQuantitySold:
                        item.totalQuantitySold ??
                        item.quantitySold ??
                        item.totalSold ??
                        0

                };

            })
            .filter(Boolean);


    /* =====================================================
       SẢN PHẨM HIỂN THỊ TRÊN BANNER

       Ưu tiên 3 sản phẩm bán chạy có ảnh.
       Chưa có dữ liệu bán chạy thì lấy 3 sản phẩm
       giá cao nhất (thường là sản phẩm nổi bật).
    ===================================================== */

    const hasImage = (product) =>
        Boolean(product.imageUrl || product.image_url);

    const heroProducts = (
        bestSellingProducts.filter(hasImage).length >= 3
            ? bestSellingProducts.filter(hasImage)
            : [...products]
                .filter(hasImage)
                .sort((a, b) => Number(b.price) - Number(a.price))
    ).slice(0, 3);


    /* =====================================================
       BẮT ĐẦU KÉO DANH MỤC
    ===================================================== */

    const handleMouseDown = (e) => {

        if (!categoryGridRef.current) {
            return;
        }

        isDragging.current = true;

        hasDragged.current = false;

        startX.current =
            e.pageX -
            categoryGridRef.current.offsetLeft;

        scrollLeft.current =
            categoryGridRef.current.scrollLeft;

        // Chưa thêm class "dragging" ở đây: class này tắt
        // pointer-events của thẻ danh mục, nếu thêm ngay khi
        // nhấn chuột thì click thường sẽ không tới được link.

    };


    /* =====================================================
       DI CHUYỂN DANH MỤC KHI KÉO
    ===================================================== */

    const handleMouseMove = (e) => {

        if (
            !isDragging.current ||
            !categoryGridRef.current
        ) {
            return;
        }

        e.preventDefault();

        const x =
            e.pageX -
            categoryGridRef.current.offsetLeft;

        const walk =
            x -
            startX.current;


        if (Math.abs(walk) > 5) {

            hasDragged.current = true;

            // Chỉ khi kéo thật mới chuyển sang trạng thái kéo
            categoryGridRef.current.classList.add(
                "dragging"
            );

        }


        categoryGridRef.current.scrollLeft =
            scrollLeft.current -
            walk;

    };


    /* =====================================================
       KẾT THÚC KÉO
    ===================================================== */

    const handleMouseUp = () => {

        isDragging.current = false;

        if (categoryGridRef.current) {

            categoryGridRef.current.classList.remove(
                "dragging"
            );

        }

    };


    /* =====================================================
       RỜI KHỎI VÙNG DANH MỤC
    ===================================================== */

    const handleMouseLeave = () => {

        isDragging.current = false;

        if (categoryGridRef.current) {

            categoryGridRef.current.classList.remove(
                "dragging"
            );

        }

    };


    /* =====================================================
       NGĂN CLICK KHI VỪA KÉO
    ===================================================== */

    const handleCategoryClick = (e) => {

        if (hasDragged.current) {

            e.preventDefault();

            e.stopPropagation();

            hasDragged.current = false;

        }

    };


    return (

        <div className="home">


            {/* =================================================
                HERO
            ================================================= */}

            <section className="hero">

                <div className="hero-grid-pattern" aria-hidden="true" />

                <div className="hero-content">

                    <span className="hero-label">
                        <Sparkles size={14} />
                        SMART SHOPPING
                    </span>


                    <h1>

                        Mua sắm thông minh.
                        <br />

                        <span className="hero-highlight">
                            Lựa chọn dễ dàng.
                        </span>

                    </h1>


                    <p>

                        Khám phá những sản phẩm công nghệ chất lượng
                        với trải nghiệm mua sắm hiện đại,
                        nhanh chóng và thuận tiện.

                    </p>


                    <div className="hero-actions">

                        <Link
                            to="/products"
                            className="hero-button"
                        >

                            Mua sắm ngay

                            <ArrowRight size={20} />

                        </Link>


                        <a
                            href="#home-categories"
                            className="hero-button-ghost"
                        >
                            Xem danh mục
                        </a>

                    </div>


                    <ul className="hero-features">

                        <li>
                            <ShieldCheck size={18} />
                            Hàng chính hãng
                        </li>

                        <li>
                            <Truck size={18} />
                            Giao hàng nhanh
                        </li>

                        <li>
                            <Headphones size={18} />
                            Tư vấn tận tình
                        </li>

                    </ul>


                    {products.length > 0 && (

                        <div className="hero-stats">

                            <div>
                                <strong>{products.length}+</strong>
                                <span>Sản phẩm</span>
                            </div>

                            <div>
                                <strong>{categories.length}</strong>
                                <span>Danh mục</span>
                            </div>

                        </div>

                    )}

                </div>


                {/* SẢN PHẨM NỔI BẬT BÊN PHẢI */}

                {heroProducts.length > 0 && (

                    <div className="hero-showcase">

                        {heroProducts.map((product, index) => (

                            <Link
                                key={product.id}
                                to={`/products/${product.id}`}
                                className={`hero-card hero-card-${index + 1}`}
                            >

                                {index === 0 && (
                                    <span className="hero-card-badge">
                                        <Flame size={13} />
                                        {bestSellingProducts.length > 0
                                            ? "Bán chạy"
                                            : "Nổi bật"}
                                    </span>
                                )}

                                <div className="hero-card-image">
                                    <img
                                        src={getImageUrl(
                                            product.imageUrl ||
                                            product.image_url
                                        )}
                                        alt={product.name}
                                    />
                                </div>

                                <div className="hero-card-info">
                                    <span className="hero-card-name">
                                        {product.name}
                                    </span>

                                    <span className="hero-card-price">
                                        {formatPrice(product.price)}
                                    </span>
                                </div>

                            </Link>

                        ))}

                    </div>

                )}

            </section>


            {/* =================================================
                CATEGORY
            ================================================= */}

            <section
                className="category-section"
                id="home-categories"
            >

                <div className="section-header">

                    <div>

                        <span className="section-label">
                            DANH MỤC
                        </span>


                        <h2>
                            Khám phá danh mục
                        </h2>

                    </div>

                </div>


                {/* =================================================
                    CATEGORY SLIDER
                ================================================= */}

                <div
                    className="category-grid"
                    ref={categoryGridRef}
                    onMouseDown={handleMouseDown}
                    onMouseMove={handleMouseMove}
                    onMouseUp={handleMouseUp}
                    onMouseLeave={handleMouseLeave}
                >

                    {categories.map((category) => {

                        const categoryName =
                            category.name ||
                            category.categoryName ||
                            "Danh mục";


                        const Icon =
                            getCategoryIcon(
                                categoryName
                            );


                        return (

                            <Link
                                key={category.id}
                                to={`/products?category=${encodeURIComponent(
                                    categoryName
                                )}`}
                                className="category-card"
                                onClick={handleCategoryClick}
                            >

                                <div className="category-icon">

                                    <Icon size={30} />

                                </div>


                                <h3>

                                    {categoryName}

                                </h3>


                                <span>

                                    Khám phá ngay

                                </span>

                            </Link>

                        );

                    })}

                </div>

            </section>


            {/* =================================================
                BEST SELLING PRODUCTS
            ================================================= */}

            {!loading &&
                bestSellingProducts.length > 0 && (

                    <section className="product-section">

                        <div className="section-header">

                            <div>

                                <span className="section-label">
                                    BÁN CHẠY
                                </span>


                                <h2>
                                    Sản phẩm bán chạy nhất
                                </h2>

                            </div>


                            <Link to="/products?sort=top-selling">

                                Xem tất cả

                                <ArrowRight size={18} />

                            </Link>

                        </div>


                        {/* =================================================
                            BEST SELLING PRODUCT GRID
                        ================================================= */}

                        <div className="product-grid">

                            {bestSellingProducts.map(
                                (product, index) => (

                                    <Link
                                        to={`/products/${product.id}`}
                                        className="product-card best-selling-card"
                                        key={product.id}
                                    >


                                        {/* =========================
                                            THỨ HẠNG
                                        ========================= */}

                                        <div className="best-selling-rank">

                                            #{index + 1}

                                        </div>


                                        {/* =========================
                                            IMAGE
                                        ========================= */}

                                        <div className="product-image">

                                            {product.imageUrl ? (

                                                <img
                                                    src={getImageUrl(
                                                        product.imageUrl
                                                    )}
                                                    alt={product.name}
                                                    style={{
                                                        width: "100%",
                                                        height: "100%",
                                                        objectFit:
                                                            "contain"
                                                    }}
                                                />

                                            ) : product.image_url ? (

                                                <img
                                                    src={getImageUrl(
                                                        product.image_url
                                                    )}
                                                    alt={product.name}
                                                    style={{
                                                        width: "100%",
                                                        height: "100%",
                                                        objectFit:
                                                            "contain"
                                                    }}
                                                />

                                            ) : (

                                                <ShoppingBag
                                                    size={55}
                                                />

                                            )}

                                        </div>


                                        {/* =========================
                                            PRODUCT INFO
                                        ========================= */}

                                        <div
                                            className="product-info"
                                            style={{
                                                padding: "20px"
                                            }}
                                        >


                                            {/* CATEGORY */}

                                            <span className="product-category">

                                                {product.category?.name
                                                    ||
                                                    product.categoryName
                                                    ||
                                                    (
                                                        product.category_id
                                                            ? `Danh mục #${product.category_id}`
                                                            : "Sản phẩm"
                                                    )
                                                }

                                            </span>


                                            {/* NAME */}

                                            <h3>

                                                {product.name}

                                            </h3>


                                            {/* DESCRIPTION */}

                                            <p className="product-description">

                                                {product.description
                                                    ||
                                                    "Sản phẩm chất lượng cao tại Smart Sales."
                                                }

                                            </p>


                                            {/* SOLD */}

                                            <div className="best-selling-sold">

                                                <ShoppingBag
                                                    size={15}
                                                />

                                                <span>

                                                    Đã bán{" "}

                                                    {
                                                        product.totalQuantitySold
                                                    }

                                                    {" "}sản phẩm

                                                </span>

                                            </div>


                                            {/* PRICE */}

                                            <div
                                                className="product-bottom"
                                                style={{
                                                    display: "flex",
                                                    alignItems:
                                                        "center",
                                                    justifyContent:
                                                        "space-between",
                                                    marginTop: "15px"
                                                }}
                                            >

                                                <strong>

                                                    {formatPrice(
                                                        product.price
                                                    )}

                                                </strong>


                                                <span
                                                    style={{
                                                        width: "40px",
                                                        height: "40px",
                                                        display: "flex",
                                                        alignItems:
                                                            "center",
                                                        justifyContent:
                                                            "center",
                                                        borderRadius:
                                                            "10px",
                                                        background:
                                                            "var(--gradient-primary)",
                                                        color:
                                                            "white"
                                                    }}
                                                >

                                                    <ShoppingBag
                                                        size={18}
                                                    />

                                                </span>

                                            </div>

                                        </div>

                                    </Link>

                                )
                            )}

                        </div>

                    </section>

                )}


            {/* =================================================
                PRODUCTS
            ================================================= */}

            <section className="product-section">

                <div className="section-header">

                    <div>

                        <span className="section-label">
                            SẢN PHẨM
                        </span>


                        <h2>
                            Tất cả sản phẩm
                        </h2>

                    </div>


                    <Link to="/products">

                        Xem tất cả

                        <ArrowRight size={18} />

                    </Link>

                </div>


                {/* =================================================
                    LOADING
                ================================================= */}

                {loading && (

                    <div
                        style={{
                            textAlign: "center",
                            padding: "60px 20px",
                            color: "#64748b"
                        }}
                    >

                        Đang tải sản phẩm...

                    </div>

                )}


                {/* =================================================
                    ERROR
                ================================================= */}

                {!loading && error && (

                    <div
                        style={{
                            textAlign: "center",
                            padding: "60px 20px",
                            color: "#dc2626"
                        }}
                    >

                        {error}

                    </div>

                )}


                {/* =================================================
                    KHÔNG CÓ SẢN PHẨM
                ================================================= */}

                {!loading &&
                    !error &&
                    products.length === 0 && (

                        <div
                            style={{
                                textAlign: "center",
                                padding: "60px 20px",
                                color: "#64748b"
                            }}
                        >

                            Chưa có sản phẩm nào.

                        </div>

                    )}


                {/* =================================================
                    PRODUCT GRID
                ================================================= */}

                {!loading &&
                    !error &&
                    products.length > 0 && (

                        <div className="product-grid">

                            {products.map((product) => (

                                <Link
                                    to={`/products/${product.id}`}
                                    className="product-card"
                                    key={product.id}
                                >


                                    {/* =========================
                                        IMAGE
                                    ========================= */}

                                    <div className="product-image">

                                        {product.imageUrl ? (

                                            <img
                                                src={getImageUrl(
                                                    product.imageUrl
                                                )}
                                                alt={product.name}
                                                style={{
                                                    width: "100%",
                                                    height: "100%",
                                                    objectFit:
                                                        "contain"
                                                }}
                                            />

                                        ) : product.image_url ? (

                                            <img
                                                src={getImageUrl(
                                                    product.image_url
                                                )}
                                                alt={product.name}
                                                style={{
                                                    width: "100%",
                                                    height: "100%",
                                                    objectFit:
                                                        "contain"
                                                }}
                                            />

                                        ) : (

                                            <ShoppingBag
                                                size={55}
                                            />

                                        )}

                                    </div>


                                    {/* =========================
                                        PRODUCT INFO
                                    ========================= */}

                                    <div
                                        className="product-info"
                                        style={{
                                            padding: "20px"
                                        }}
                                    >


                                        {/* CATEGORY */}

                                        <span className="product-category">

                                            {product.category?.name
                                                ||
                                                product.categoryName
                                                ||
                                                (
                                                    product.category_id
                                                        ? `Danh mục #${product.category_id}`
                                                        : "Sản phẩm"
                                                )
                                            }

                                        </span>


                                        {/* NAME */}

                                        <h3>

                                            {product.name}

                                        </h3>


                                        {/* DESCRIPTION */}

                                        <p className="product-description">

                                            {product.description
                                                ||
                                                "Sản phẩm chất lượng cao tại Smart Sales."
                                            }

                                        </p>


                                        {/* PRICE */}

                                        <div
                                            className="product-bottom"
                                            style={{
                                                display: "flex",
                                                alignItems:
                                                    "center",
                                                justifyContent:
                                                    "space-between",
                                                marginTop: "20px"
                                            }}
                                        >

                                            <strong>

                                                {formatPrice(
                                                    product.price
                                                )}

                                            </strong>


                                            <span
                                                style={{
                                                    width: "40px",
                                                    height: "40px",
                                                    display: "flex",
                                                    alignItems:
                                                        "center",
                                                    justifyContent:
                                                        "center",
                                                    borderRadius:
                                                        "10px",
                                                    background:
                                                        "var(--gradient-primary)",
                                                    color:
                                                        "white"
                                                }}
                                            >

                                                <ShoppingBag
                                                    size={18}
                                                />

                                            </span>

                                        </div>

                                    </div>

                                </Link>

                            ))}

                        </div>

                    )}

            </section>

        </div>

    );

}


export default Home;

