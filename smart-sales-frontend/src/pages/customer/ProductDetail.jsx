import {
    useEffect,
    useRef,
    useState
} from "react";

import {
    Link,
    useNavigate,
    useParams
} from "react-router-dom";

import { useAuth } from "../../context/AuthContext";

import {
    ShoppingCart,
    Minus,
    Plus,
    ArrowLeft,
    ChevronLeft,
    ChevronRight,
    X
} from "lucide-react";

import { useCart } from "../../context/CartContext";

import {
    getProductById,
    getProductImages
} from "../../services/productApi";

import "./ProductDetail.css";

import {
    getProductReviews,
    getReviewSummary,
    getRatingDistribution,
    canReviewProduct,
    getMyReview
} from "../../services/reviewApi";


// =========================================================
// FORMAT GIÁ
// =========================================================

function formatPrice(price) {

    return new Intl.NumberFormat("vi-VN")
        .format(price) + " ₫";
}


// =========================================================
// TÁCH THÔNG SỐ KỸ THUẬT
//
// Mỗi dòng dạng "Tên: Giá trị".
// Dòng không có dấu ":" được hiển thị như một ghi chú.
// =========================================================

function parseSpecifications(specifications) {

    if (!specifications) {
        return [];
    }

    return specifications
        .split(/\r?\n/)
        .map(line => line.trim())
        .filter(Boolean)
        .map(line => {

            const separatorIndex =
                line.indexOf(":");

            if (separatorIndex === -1) {
                return {
                    label: "",
                    value: line
                };
            }

            return {
                label:
                    line.slice(0, separatorIndex).trim(),
                value:
                    line.slice(separatorIndex + 1).trim()
            };
        });
}


// =========================================================
// XỬ LÝ URL ẢNH / VIDEO
// =========================================================

function getImageUrl(imageUrl) {

    if (!imageUrl) {
        return "";
    }


    // Nếu đã là URL đầy đủ
    if (
        imageUrl.startsWith("http://") ||
        imageUrl.startsWith("https://")
    ) {
        return imageUrl;
    }


    // Nếu là file upload từ Backend
    return `http://localhost:8080${imageUrl}`;
    }


// =========================================================
// PRODUCT DETAIL
// =========================================================

function ProductDetail() {

    const { id } = useParams();

    const navigate = useNavigate();

    const { addToCart } = useCart();

    const { isLoggedIn } = useAuth();


    // =====================================================
    // STATE SẢN PHẨM
    // =====================================================

    const [product, setProduct] =
        useState(null);


    // =====================================================
    // STATE ẢNH
    // =====================================================

    const [productImages, setProductImages] =
        useState([]);


    const [selectedImageIndex, setSelectedImageIndex] =
        useState(0);


    // =====================================================
    // STATE CHUNG
    // =====================================================

    const [loading, setLoading] =
        useState(true);

    const [error, setError] =
        useState("");


    const [showSuccess, setShowSuccess] =
        useState(false);


    // =====================================================
    // STATE SỐ LƯỢNG
    // =====================================================

    const [quantity, setQuantity] =
        useState(1);

    const [editingQuantity, setEditingQuantity] =
        useState(null);

    const [originalQuantity, setOriginalQuantity] =
        useState(1);


    // =====================================================
    // SWIPE
    // =====================================================

    const touchStartX =
        useRef(null);


    // =====================================================
    // STATE REVIEW
    // =====================================================

    const [reviews, setReviews] =
        useState([]);

    const [reviewSummary, setReviewSummary] =
        useState({
            averageRating: 0,
            reviewCount: 0
        });

    const [ratingDistribution, setRatingDistribution] =
        useState({
            5: 0,
            4: 0,
            3: 0,
            2: 0,
            1: 0
        });

    const [canReview, setCanReview] =
        useState(false);

    const [myReview, setMyReview] =
        useState(null);

    const [reviewLoading, setReviewLoading] =
        useState(false);


    // =====================================================
    // STATE XEM MEDIA REVIEW
    //
    // selectedReviewMedia:
    // - null = không mở
    // - object = media đang được xem
    // =====================================================

    const [selectedReviewMedia, setSelectedReviewMedia] =
        useState(null);


    // =====================================================
    // LOAD REVIEW DATA
    // =====================================================

    const loadReviewData = async () => {

        if (!id) {
            return;
        }


        try {

            setReviewLoading(true);


            // =====================================================
            // CÁC API PUBLIC
            // =====================================================

            const [
                reviewsData,
                summaryData,
                distributionData
            ] = await Promise.all([
                getProductReviews(id),
                getReviewSummary(id),
                getRatingDistribution(id)
            ]);


            setReviews(
                Array.isArray(reviewsData)
                    ? reviewsData
                    : []
            );


            setReviewSummary(
                summaryData || {
                    averageRating: 0,
                    reviewCount: 0
                }
            );


            setRatingDistribution(
                distributionData || {
                    5: 0,
                    4: 0,
                    3: 0,
                    2: 0,
                    1: 0
                }
            );


            // =====================================================
            // CHỈ KIỂM TRA QUYỀN ĐÁNH GIÁ KHI ĐÃ ĐĂNG NHẬP
            // =====================================================

            if (isLoggedIn) {

                try {

                    const canReviewData =
                        await canReviewProduct(id);

                    setCanReview(
                        canReviewData?.canReview === true
                    );

                } catch (error) {

                    console.warn(
                        "Không thể kiểm tra quyền đánh giá:",
                        error
                    );

                    setCanReview(false);
                }


                // =================================================
                // LẤY REVIEW CỦA KHÁCH HÀNG HIỆN TẠI
                // =================================================

                try {

                    const myReviewData =
                        await getMyReview(id);

                    setMyReview(
                        myReviewData || null
                    );

                } catch (error) {

                    console.warn(
                        "Không thể lấy review của khách hàng:",
                        error
                    );

                    setMyReview(null);
                }

            } else {

                setCanReview(false);

                setMyReview(null);
            }

        } catch (error) {

            console.error(
                "LOAD REVIEW ERROR:",
                error
            );


            setReviews([]);

            setReviewSummary({
                averageRating: 0,
                reviewCount: 0
            });

            setRatingDistribution({
                5: 0,
                4: 0,
                3: 0,
                2: 0,
                1: 0
            });

        } finally {

            setReviewLoading(false);

        }
    };


    // =====================================================
    // TỰ ĐỘNG LOAD REVIEW
    // =====================================================

    useEffect(() => {

        loadReviewData();

    }, [id, isLoggedIn]);


    // =====================================================
    // TÍNH PHẦN TRĂM RATING
    // =====================================================

    const getRatingPercent = (rating) => {

        const total =
            reviewSummary.reviewCount || 0;


        if (total === 0) {
            return 0;
        }


        return Math.round(
            (
                (ratingDistribution[rating] || 0)
                / total
            ) * 100
        );
    };


    // =====================================================
    // MỞ ẢNH / VIDEO REVIEW
    // =====================================================

    const handleOpenReviewMedia = (media) => {

        if (!media || !media.fileUrl) {
            return;
        }


        setSelectedReviewMedia(media);
    };


    // =====================================================
    // ĐÓNG ẢNH / VIDEO REVIEW
    // =====================================================

    const handleCloseReviewMedia = () => {

        setSelectedReviewMedia(null);
    };


    // =====================================================
    // NHẤN ESC ĐỂ ĐÓNG MEDIA
    // =====================================================

    useEffect(() => {

        const handleKeyDown = (event) => {

            if (
                event.key === "Escape"
            ) {

                setSelectedReviewMedia(null);
            }
        };


        if (selectedReviewMedia) {

            document.addEventListener(
                "keydown",
                handleKeyDown
            );
        }


        return () => {

            document.removeEventListener(
                "keydown",
                handleKeyDown
            );
        };

    }, [selectedReviewMedia]);


    // =========================================================
    // LẤY SẢN PHẨM + ẢNH
    // =========================================================

    useEffect(() => {

        const fetchData = async () => {

            try {

                setLoading(true);

                setError("");


                // =================================================
                // Lấy thông tin sản phẩm
                // =================================================

                const productData =
                    await getProductById(id);


                console.log(
                    "📦 PRODUCT:",
                    productData
                );


                if (!productData) {

                    setError(
                        "Không tìm thấy sản phẩm."
                    );

                    return;
                }


                setProduct(productData);


                // =================================================
                // Lấy danh sách ảnh riêng
                // =================================================

                try {

                    const images =
                        await getProductImages(id);


                    console.log(
                        "🖼️ PRODUCT IMAGES:",
                        images
                    );


                    if (
                        Array.isArray(images) &&
                        images.length > 0
                    ) {

                        setProductImages(images);

                    } else {

                        if (productData.imageUrl) {

                            setProductImages([
                                {
                                    imageUrl:
                                    productData.imageUrl
                                }
                            ]);

                        } else {

                            setProductImages([]);

                        }
                    }

                } catch (imageError) {

                    console.warn(
                        "⚠️ Không lấy được danh sách ảnh:",
                        imageError
                    );


                    if (productData.imageUrl) {

                        setProductImages([
                            {
                                imageUrl:
                                productData.imageUrl
                            }
                        ]);

                    } else {

                        setProductImages([]);

                    }
                }


                // =================================================
                // RESET
                // =================================================

                setSelectedImageIndex(0);

                setQuantity(1);

                setEditingQuantity(null);

                setOriginalQuantity(1);


            } catch (productError) {

                console.error(
                    "❌ Không thể lấy sản phẩm:",
                    productError
                );


                setError(
                    "Không thể tải thông tin sản phẩm."
                );

            } finally {

                setLoading(false);

            }
        };


        fetchData();

    }, [id]);


    // =========================================================
    // ẢNH TRƯỚC
    // =========================================================

    const handlePreviousImage = () => {

        if (productImages.length <= 1) {
            return;
        }


        setSelectedImageIndex((prev) => {

            if (prev === 0) {

                return productImages.length - 1;

            }

            return prev - 1;
        });
    };


    // =========================================================
    // ẢNH SAU
    // =========================================================

    const handleNextImage = () => {

        if (productImages.length <= 1) {
            return;
        }


        setSelectedImageIndex((prev) => {

            if (
                prev ===
                productImages.length - 1
            ) {

                return 0;

            }

            return prev + 1;
        });
    };


    // =========================================================
    // BẮT ĐẦU SWIPE
    // =========================================================

    const handleTouchStart = (event) => {

        touchStartX.current =
            event.touches[0].clientX;
    };


    // =========================================================
    // KẾT THÚC SWIPE
    // =========================================================

    const handleTouchEnd = (event) => {

        if (
            touchStartX.current === null
        ) {
            return;
        }


        const touchEndX =
            event.changedTouches[0].clientX;


        const difference =
            touchStartX.current -
            touchEndX;


        if (difference > 50) {

            handleNextImage();

        }


        if (difference < -50) {

            handlePreviousImage();

        }


        touchStartX.current = null;
    };


    // =========================================================
    // LOADING
    // =========================================================

    if (loading) {

        return (
            <div className="product-loading">

                Đang tải sản phẩm...

            </div>
        );
    }


    // =========================================================
    // ERROR
    // =========================================================

    if (error || !product) {

        return (
            <div className="product-not-found empty-state">

                <div className="empty-state-icon">
                    <span style={{ fontSize: 40 }}>🔍</span>
                </div>

                <h2>
                    {error ||
                        "Không tìm thấy sản phẩm"}
                </h2>

                <p>
                    Sản phẩm có thể đã ngừng kinh doanh hoặc
                    đường dẫn không còn đúng.
                </p>

                <Link
                    to="/products"
                    className="empty-state-button"
                >

                    <ArrowLeft size={18} />

                    Xem sản phẩm khác

                </Link>

            </div>
        );
    }


    const specifications =
        parseSpecifications(
            product.specifications
        );


    // =========================================================
    // BẮT ĐẦU CHỈNH SỐ LƯỢNG
    // =========================================================

    const handleQuantityFocus = () => {

        setOriginalQuantity(quantity);

        setEditingQuantity(
            String(quantity)
        );
    };


    // =========================================================
    // THAY ĐỔI SỐ LƯỢNG
    // =========================================================

    const handleQuantityChange = (value) => {

        if (!/^\d*$/.test(value)) {
            return;
        }


        setEditingQuantity(value);


        if (value === "") {
            return;
        }


        let newQuantity =
            Number(value);


        if (newQuantity === 0) {
            return;
        }


        if (
            newQuantity >
            Number(product.quantity || 0)
        ) {

            newQuantity =
                Number(product.quantity || 0);


            setEditingQuantity(
                String(newQuantity)
            );
        }


        setQuantity(newQuantity);
    };


    // =========================================================
    // RỜI INPUT
    // =========================================================

    const handleQuantityBlur = (value) => {

        if (value === "") {

            setQuantity(
                originalQuantity
            );

            setEditingQuantity(null);

            return;
        }


        let newQuantity =
            Number(value);


        if (
            !Number.isInteger(newQuantity) ||
            newQuantity < 1
        ) {

            newQuantity =
                originalQuantity;
        }


        if (
            newQuantity >
            Number(product.quantity || 0)
        ) {

            newQuantity =
                Number(product.quantity || 0);
        }


        setQuantity(newQuantity);

        setEditingQuantity(null);
    };


    // =========================================================
    // GIẢM
    // =========================================================

    const handleDecrease = () => {

        setEditingQuantity(null);

        setQuantity((prev) =>
            Math.max(1, prev - 1)
        );
    };


    // =========================================================
    // TĂNG
    // =========================================================

    const handleIncrease = () => {

        setEditingQuantity(null);

        setQuantity((prev) =>
            Math.min(
                Number(product.quantity || 0),
                prev + 1
            )
        );
    };


    // =========================================================
    // THÊM VÀO GIỎ
    // =========================================================

    const handleAddToCart = () => {

        if (!isLoggedIn) {

            navigate("/login", {
                state: {
                    from:
                        `/products/${product.id}`
                }
            });

            return;
        }


        if (product.quantity <= 0) {
            return;
        }


        if (
            quantity < 1 ||
            quantity > product.quantity
        ) {
            return;
        }


        addToCart(
            product,
            quantity
        );


        setShowSuccess(true);


        setTimeout(() => {

            setShowSuccess(false);

        }, 2500);
    };


    // =========================================================
    // MUA NGAY
    // =========================================================

    const handleBuyNow = () => {

        if (!isLoggedIn) {

            navigate("/login", {
                state: {
                    from:
                        `/products/${product.id}`
                }
            });

            return;
        }


        if (
            quantity < 1 ||
            quantity > product.quantity
        ) {
            return;
        }


        addToCart(
            product,
            quantity
        );


        navigate("/cart");
    };


    // =========================================================
    // RENDER
    // =========================================================

    return (

        <div className="product-detail-page">


            {/* =================================================
                THÔNG BÁO THÊM GIỎ
            ================================================= */}

            {showSuccess && (

                <div className="cart-success-toast">

                    <span className="success-icon">
                        ✓
                    </span>

                    <div>

                        <strong>
                            Thêm sản phẩm thành công
                        </strong>

                        <p>
                            Đã thêm {quantity} sản phẩm
                            vào giỏ hàng.
                        </p>

                    </div>

                </div>
            )}


            {/* =================================================
                BREADCRUMB
            ================================================= */}

            <div className="breadcrumb">

                <Link to="/">
                    Trang chủ
                </Link>

                <span>/</span>

                <Link to="/products">
                    Sản phẩm
                </Link>

                <span>/</span>

                <strong>
                    {product.name}
                </strong>

            </div>


            {/* =================================================
                CHI TIẾT SẢN PHẨM
            ================================================= */}

            <section className="product-detail">


                {/* =================================================
                    GALLERY
                ================================================= */}

                <div className="product-gallery">


                    {/* =================================================
                        ẢNH LỚN
                    ================================================= */}

                    <div
                        className="gallery-main"

                        onTouchStart={
                            handleTouchStart
                        }

                        onTouchEnd={
                            handleTouchEnd
                        }
                    >

                        {productImages.length > 0 ? (

                            <>

                                <img
                                    src={getImageUrl(
                                        productImages[
                                            selectedImageIndex
                                            ]?.imageUrl
                                    )}

                                    alt={product.name}

                                    className="gallery-main-image"
                                />


                                {productImages.length > 1 && (

                                    <button
                                        type="button"

                                        className={
                                            "gallery-arrow " +
                                            "gallery-arrow-left"
                                        }

                                        onClick={
                                            handlePreviousImage
                                        }

                                        aria-label="Ảnh trước"
                                    >

                                        <ChevronLeft
                                            size={24}
                                        />

                                    </button>
                                )}


                                {productImages.length > 1 && (

                                    <button
                                        type="button"

                                        className={
                                            "gallery-arrow " +
                                            "gallery-arrow-right"
                                        }

                                        onClick={
                                            handleNextImage
                                        }

                                        aria-label="Ảnh sau"
                                    >

                                        <ChevronRight
                                            size={24}
                                        />

                                    </button>
                                )}

                            </>

                        ) : (

                            <ShoppingCart
                                size={100}
                            />

                        )}

                    </div>


                    {/* =================================================
                        THUMBNAIL
                    ================================================= */}

                    {productImages.length > 1 && (

                        <div className="gallery-thumbnails">

                            {productImages.map(
                                (image, index) => (

                                    <button
                                        type="button"

                                        key={
                                            image.id ||
                                            `${image.imageUrl}-${index}`
                                        }

                                        className={
                                            `gallery-thumbnail ` +
                                            (
                                                selectedImageIndex === index
                                                    ? "active"
                                                    : ""
                                            )
                                        }

                                        onClick={() =>
                                            setSelectedImageIndex(
                                                index
                                            )
                                        }
                                    >

                                        <img
                                            src={getImageUrl(
                                                image.imageUrl
                                            )}

                                            alt={
                                                `Ảnh ${index + 1}`
                                            }
                                        />

                                    </button>
                                )
                            )}

                        </div>
                    )}

                </div>


                {/* =================================================
                    THÔNG TIN
                ================================================= */}

                <div className="detail-info">

                    <span className="detail-category">

                        {product.category?.name}

                    </span>


                    <h1>
                        {product.name}
                    </h1>


                    <div
                        className="detail-rating"
                        onClick={() =>
                            document
                                .querySelector(".product-reviews-section")
                                ?.scrollIntoView({ behavior: "smooth" })
                        }
                        title="Xem đánh giá sản phẩm"
                    >

                        {(reviewSummary.reviewCount || 0) > 0 ? (
                            <>
                                <strong className="detail-rating-number">
                                    {Number(
                                        reviewSummary.averageRating || 0
                                    ).toFixed(1)}
                                </strong>

                                <div className="review-stars">
                                    {[1, 2, 3, 4, 5].map((star) => (
                                        <span
                                            key={star}
                                            className={
                                                star <= Math.round(
                                                    reviewSummary.averageRating || 0
                                                )
                                                    ? "star active"
                                                    : "star"
                                            }
                                        >
                                            ★
                                        </span>
                                    ))}
                                </div>

                                <span>
                                    {reviewSummary.reviewCount} đánh giá
                                </span>
                            </>
                        ) : (
                            <span>
                                Chưa có đánh giá
                            </span>
                        )}

                    </div>


                    <div className="detail-price">

                        {formatPrice(
                            product.price
                        )}

                    </div>


                    <p className="detail-description">

                        {product.description}

                    </p>


                    {/* =================================================
                        TỒN KHO
                    ================================================= */}

                    <div className="product-stock">

                        {product.quantity > 0 ? (

                            <span className="in-stock">

                                ✓ Còn hàng ({product.quantity})

                            </span>

                        ) : (

                            <span className="out-stock">

                                Hết hàng

                            </span>
                        )}

                    </div>


                    {/* =================================================
                        SỐ LƯỢNG
                    ================================================= */}

                    <div className="quantity-section">

                        <span>
                            Số lượng
                        </span>


                        <div className="quantity-control">

                            <button
                                type="button"

                                onClick={
                                    handleDecrease
                                }

                                disabled={
                                    product.quantity <= 0 ||
                                    quantity <= 1
                                }
                            >

                                <Minus size={17} />

                            </button>


                            <input
                                type="text"

                                inputMode="numeric"

                                value={
                                    editingQuantity !== null
                                        ? editingQuantity
                                        : quantity
                                }

                                maxLength={6}

                                onFocus={
                                    handleQuantityFocus
                                }

                                onChange={(e) =>
                                    handleQuantityChange(
                                        e.target.value
                                    )
                                }

                                onBlur={(e) =>
                                    handleQuantityBlur(
                                        e.target.value
                                    )
                                }

                                onKeyDown={(e) => {

                                    const allowedKeys = [
                                        "Backspace",
                                        "Delete",
                                        "ArrowLeft",
                                        "ArrowRight",
                                        "ArrowUp",
                                        "ArrowDown",
                                        "Tab",
                                        "Enter"
                                    ];


                                    if (
                                        !/[0-9]/.test(e.key) &&
                                        !allowedKeys.includes(
                                            e.key
                                        ) &&
                                        !e.ctrlKey &&
                                        !e.metaKey
                                    ) {

                                        e.preventDefault();
                                    }


                                    if (
                                        e.key === "Enter"
                                    ) {

                                        e.currentTarget.blur();
                                    }
                                }}

                                aria-label="Số lượng sản phẩm"
                            />


                            <button
                                type="button"

                                onClick={
                                    handleIncrease
                                }

                                disabled={
                                    product.quantity <= 0 ||
                                    quantity >= product.quantity
                                }
                            >

                                <Plus size={17} />

                            </button>

                        </div>

                    </div>


                    {/* =================================================
                        THÊM GIỎ
                    ================================================= */}

                    <button
                        type="button"

                        className="add-cart-button"

                        disabled={
                            product.quantity <= 0
                        }

                        onClick={
                            handleAddToCart
                        }
                    >

                        <ShoppingCart size={20} />

                        {product.quantity > 0
                            ? "Thêm vào giỏ hàng"
                            : "Hết hàng"
                        }

                    </button>


                    {/* =================================================
                        MUA NGAY
                    ================================================= */}

                    <button
                        type="button"

                        className="buy-now-button"

                        disabled={
                            product.quantity <= 0
                        }

                        onClick={
                            handleBuyNow
                        }
                    >

                        Mua ngay

                    </button>

                </div>

            </section>


            {/* =================================================
                THÔNG SỐ KỸ THUẬT
            ================================================= */}

            <section className="product-specs-section">

                <h2>
                    Thông số kỹ thuật
                </h2>

                {specifications.length > 0 ? (

                    <table className="product-specs-table">

                        <tbody>

                            {specifications.map(
                                (spec, index) => (

                                    <tr key={index}>

                                        {spec.label ? (

                                            <>
                                                <th>
                                                    {spec.label}
                                                </th>

                                                <td>
                                                    {spec.value}
                                                </td>
                                            </>

                                        ) : (

                                            <td colSpan="2">
                                                {spec.value}
                                            </td>

                                        )}

                                    </tr>

                                )
                            )}

                        </tbody>

                    </table>

                ) : (

                    <p>
                        Chưa có thông số kỹ thuật
                        cho sản phẩm này.
                    </p>

                )}

            </section>


            {/* =========================================================
                ĐÁNH GIÁ SẢN PHẨM
            ========================================================= */}

            <section className="product-reviews-section">

                <div className="product-reviews-header">

                    <h2>
                        Đánh giá sản phẩm
                    </h2>


                    <div className="review-summary">

                        <div className="review-average">

                            <span className="review-average-number">

                                {Number(
                                    reviewSummary.averageRating || 0
                                ).toFixed(1)}

                            </span>


                            <div className="review-stars">

                                {[1, 2, 3, 4, 5].map((star) => (

                                    <span
                                        key={star}

                                        className={
                                            star <= Math.round(
                                                reviewSummary.averageRating || 0
                                            )
                                                ? "star active"
                                                : "star"
                                        }
                                    >

                                        ★

                                    </span>

                                ))}

                            </div>


                            <span className="review-count">

                                {reviewSummary.reviewCount || 0}
                                {" "}đánh giá

                            </span>

                        </div>


                        <div className="rating-distribution">

                            {[5, 4, 3, 2, 1].map((rating) => (

                                <div
                                    className="rating-row"
                                    key={rating}
                                >

                                    <span className="rating-label">

                                        {rating} ★

                                    </span>


                                    <div className="rating-bar">

                                        <div
                                            className="rating-bar-fill"

                                            style={{
                                                width:
                                                    `${getRatingPercent(rating)}%`
                                            }}
                                        />

                                    </div>


                                    <span className="rating-number">

                                        {ratingDistribution[rating] || 0}

                                    </span>

                                </div>

                            ))}

                        </div>

                    </div>

                </div>


                {/* =====================================================
                    DANH SÁCH REVIEW
                ===================================================== */}

                <div className="product-reviews-list">

                    {reviewLoading ? (

                        <div className="review-loading">

                            Đang tải đánh giá...

                        </div>

                    ) : reviews.length === 0 ? (

                        <div className="review-empty">

                            Chưa có đánh giá nào cho sản phẩm này.

                        </div>

                    ) : (

                        reviews.map((review) => (

                            <div
                                className="product-review-item"
                                key={review.id}
                            >

                                <div className="review-user">

                                    <strong>

                                        {review.customerName ||
                                            "Khách hàng"}

                                    </strong>


                                    <div className="review-item-stars">

                                        {[1, 2, 3, 4, 5].map((star) => (

                                            <span
                                                key={star}

                                                className={
                                                    star <= review.rating
                                                        ? "star active"
                                                        : "star"
                                                }
                                            >

                                                ★

                                            </span>

                                        ))}

                                    </div>

                                </div>


                                {review.comment && (

                                    <p className="review-comment">

                                        {review.comment}

                                    </p>

                                )}


                                {/* =================================================
                                    ẢNH / VIDEO REVIEW
                                ================================================= */}

                                {review.media &&
                                    review.media.length > 0 && (

                                        <div className="review-media-list">

                                            {review.media.map((media) => {

                                                const mediaUrl =
                                                    getImageUrl(
                                                        media.fileUrl
                                                    );


                                                const mediaType =
                                                    String(
                                                        media.mediaType || ""
                                                    ).toUpperCase();


                                                const mimeType =
                                                    String(
                                                        media.mimeType || ""
                                                    ).toLowerCase();


                                                const isImage =
                                                    mediaType === "IMAGE" ||
                                                    mimeType.startsWith(
                                                        "image/"
                                                    );


                                                const isVideo =
                                                    mediaType === "VIDEO" ||
                                                    mimeType.startsWith(
                                                        "video/"
                                                    );


                                                return (

                                                    <div
                                                        className={
                                                            "review-media-item " +
                                                            "review-media-clickable"
                                                        }

                                                        key={media.id}

                                                        onClick={() =>
                                                            handleOpenReviewMedia(
                                                                media
                                                            )
                                                        }

                                                        role="button"

                                                        tabIndex={0}

                                                        onKeyDown={(event) => {

                                                            if (
                                                                event.key === "Enter" ||
                                                                event.key === " "
                                                            ) {

                                                                event.preventDefault();

                                                                handleOpenReviewMedia(
                                                                    media
                                                                );
                                                            }
                                                        }}

                                                        title={
                                                            isImage
                                                                ? "Bấm để xem ảnh"
                                                                : isVideo
                                                                    ? "Bấm để xem video"
                                                                    : ""
                                                        }
                                                    >

                                                        {isImage ? (

                                                            <img
                                                                src={mediaUrl}

                                                                alt="Ảnh đánh giá"

                                                                loading="lazy"
                                                            />

                                                        ) : isVideo ? (

                                                            <div className="review-video-preview">

                                                                <video
                                                                    src={mediaUrl}

                                                                    preload="metadata"

                                                                    muted

                                                                    playsInline
                                                                />

                                                                <div className="review-video-overlay">

                                                                    <span className="review-video-play">

                                                                        ▶

                                                                    </span>

                                                                </div>

                                                            </div>

                                                        ) : (

                                                            <div className="review-media-unknown">

                                                                Không hỗ trợ

                                                            </div>

                                                        )}

                                                    </div>

                                                );
                                            })}

                                        </div>
                                    )}

                            </div>

                        ))

                    )}

                </div>

            </section>


            {/* =========================================================
                POPUP XEM ẢNH / VIDEO REVIEW
            ========================================================= */}

            {selectedReviewMedia && (

                <div
                    className="review-media-modal"

                    onClick={(event) => {

                        // Chỉ đóng khi click vào nền ngoài
                        if (
                            event.target === event.currentTarget
                        ) {

                            handleCloseReviewMedia();

                        }
                    }}
                >

                    {/* =================================================
                        NÚT ĐÓNG
                    ================================================= */}

                    <button
                        type="button"

                        className="review-media-modal-close"

                        onClick={
                            handleCloseReviewMedia
                        }

                        aria-label="Đóng"
                    >

                        <X size={28} />

                    </button>


                    {/* =================================================
                        NỘI DUNG MEDIA
                    ================================================= */}

                    <div className="review-media-modal-content">

                        {(
                            String(
                                selectedReviewMedia.mediaType || ""
                            ).toUpperCase() === "IMAGE"
                            ||
                            String(
                                selectedReviewMedia.mimeType || ""
                            )
                                .toLowerCase()
                                .startsWith("image/")
                        ) ? (

                            <img
                                src={
                                    getImageUrl(
                                        selectedReviewMedia.fileUrl
                                    )
                                }

                                alt="Ảnh đánh giá sản phẩm"

                                className="review-media-modal-image"
                            />

                        ) : (

                            <video
                                src={
                                    getImageUrl(
                                        selectedReviewMedia.fileUrl
                                    )
                                }

                                className="review-media-modal-video"

                                controls

                                autoPlay

                                playsInline
                            />

                        )}

                    </div>

                </div>
            )}

        </div>
    );
}


export default ProductDetail;

