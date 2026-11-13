
package com.smartsales.controller;

import com.smartsales.entity.Category;
import com.smartsales.entity.Product;
import com.smartsales.repository.ProductRepository;
import com.smartsales.service.OllamaService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/ai")
public class AiChatController {

    private final OllamaService ollamaService;
    private final ProductRepository productRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AiChatController(
            OllamaService ollamaService,
            ProductRepository productRepository
    ) {
        this.ollamaService = ollamaService;
        this.productRepository = productRepository;
    }

    @PostMapping("/chat")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Map<String, String>> chat(
            @RequestBody ChatRequest request
    ) {
        if (request == null
                || request.getMessage() == null
                || request.getMessage().isBlank()) {
            return ResponseEntity.badRequest().body(
                    Map.of("message", "Vui lòng nhập nội dung cần tư vấn.")
            );
        }

        String question = request.getMessage().trim();

        if (question.length() > 2000) {
            return ResponseEntity.badRequest().body(
                    Map.of("message", "Tin nhắn không được vượt quá 2000 ký tự.")
            );
        }

        try {
            // Câu hỏi về khoảng giá / số lượng sản phẩm: backend tự lọc
            // và đếm chính xác, không để AI tự đếm.
            String productContext = buildFilteredContext(question);

            if (productContext == null) {
                List<Product> products = findRelevantProducts(question);
                productContext = buildProductContext(products);
            }

            String reply = ollamaService.chat(
                    question,
                    productContext
            );

            return ResponseEntity.ok(
                    Map.of("reply", reply)
            );

        } catch (Exception e) {
            // Ghi lỗi ở backend, không trả chi tiết nội bộ cho khách hàng.
            System.err.println(
                    "Lỗi AI SmartSales: " + e.getMessage()
            );

            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of(
                            "message",
                            "AI hiện chưa thể trả lời. Bạn vui lòng thử lại sau."
                    ));
        }
    }

    // =========================================================
    // CHAT AI DẠNG STREAM (chữ hiện dần như ChatGPT)
    //
    // POST /api/ai/chat/stream
    //
    // Trả về NDJSON, mỗi dòng một JSON:
    //   {"t":"đoạn chữ"}   -> đoạn chữ AI vừa sinh
    //   {"done":true}      -> kết thúc
    //   {"error":"..."}    -> lỗi
    // =========================================================

    @PostMapping("/chat/stream")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<StreamingResponseBody> chatStream(
            @RequestBody ChatRequest request,
            HttpServletResponse servletResponse
    ) {
        if (request == null
                || request.getMessage() == null
                || request.getMessage().isBlank()) {
            return jsonError("Vui lòng nhập nội dung cần tư vấn.");
        }

        String question = request.getMessage().trim();

        if (question.length() > 2000) {
            return jsonError("Tin nhắn không được vượt quá 2000 ký tự.");
        }

        // Lấy dữ liệu sản phẩm trước khi bắt đầu stream
        // (vẫn trong request thường, có transaction / security).
        String productContext = buildFilteredContext(question);

        if (productContext == null) {
            productContext = buildProductContext(
                    findRelevantProducts(question)
            );
        }

        final String context = productContext;

        StreamingResponseBody body = outputStream -> {
            Writer writer = new OutputStreamWriter(
                    outputStream,
                    StandardCharsets.UTF_8
            );

            try {
                ollamaService.chatStream(question, context, token -> {
                    try {
                        writer.write(
                                objectMapper.writeValueAsString(
                                        Map.of("t", token)
                                ) + "\n"
                        );
                        writer.flush();

                        // Spring bọc outputStream bằng NonFlushingOutputStream
                        // (bỏ qua flush), nên phải đẩy dữ liệu trực tiếp
                        // qua response để chữ hiện ngay trên trình duyệt.
                        servletResponse.flushBuffer();
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });

                writer.write("{\"done\":true}\n");

            } catch (Exception e) {
                System.err.println(
                        "Lỗi AI SmartSales (stream): " + e.getMessage()
                );

                try {
                    writer.write(objectMapper.writeValueAsString(Map.of(
                            "error",
                            "AI hiện chưa thể trả lời. Bạn vui lòng thử lại sau."
                    )) + "\n");
                } catch (IOException ignored) {
                    // Khách đã ngắt kết nối.
                }
            }

            try {
                writer.flush();
                servletResponse.flushBuffer();
            } catch (IOException ignored) {
                // Khách đã ngắt kết nối.
            }
        };

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/x-ndjson;charset=UTF-8"
                ))
                .header("Cache-Control", "no-cache")
                .header("X-Accel-Buffering", "no")
                .body(body);
    }

    // Lỗi 400 dạng JSON {"message": "..."} cho endpoint stream.
    private ResponseEntity<StreamingResponseBody> jsonError(String message) {
        StreamingResponseBody body = outputStream -> outputStream.write(
                objectMapper.writeValueAsBytes(Map.of("message", message))
        );

        return ResponseEntity.badRequest()
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }

    private List<Product> findRelevantProducts(String question) {
        Map<Long, Product> found = new LinkedHashMap<>();

        // Tìm theo từng từ có ý nghĩa để không phụ thuộc vào
        // việc khách nhập nguyên văn tên sản phẩm.
        String[] words = question
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}\\s]", " ")
                .split("\\s+");

        for (String word : words) {
            if (word.length() < 3 || found.size() >= 10) {
                continue;
            }

            List<Product> byName =
                    productRepository
                            .findTop10ByStatusAndCategory_StatusAndNameContainingIgnoreCase(
                                    Product.Status.ACTIVE,
                                    Category.Status.ACTIVE,
                                    word
                            );

            for (Product product : byName) {
                found.putIfAbsent(product.getId(), product);
                if (found.size() >= 10) {
                    break;
                }
            }

            if (found.size() < 10) {
                List<Product> byDescription =
                        productRepository
                                .findTop10ByStatusAndCategory_StatusAndDescriptionContainingIgnoreCase(
                                        Product.Status.ACTIVE,
                                        Category.Status.ACTIVE,
                                        word
                                );

                for (Product product : byDescription) {
                    found.putIfAbsent(product.getId(), product);
                    if (found.size() >= 10) {
                        break;
                    }
                }
            }
        }

        // Nếu chưa tìm được sản phẩm liên quan, cung cấp danh sách
        // sản phẩm đang bán để AI vẫn có thể giới thiệu sản phẩm.
        if (found.isEmpty()) {
            List<Product> latest =
                    productRepository
                            .findTop10ByStatusAndCategory_StatusOrderByIdDesc(
                                    Product.Status.ACTIVE,
                                    Category.Status.ACTIVE
                            );

            for (Product product : latest) {
                found.putIfAbsent(product.getId(), product);
            }
        }

        return new ArrayList<>(found.values());
    }

    // =========================================================
    // LỌC SẢN PHẨM THEO GIÁ / DANH MỤC VÀ ĐẾM CHÍNH XÁC
    //
    // Hiểu các cách nói: "trên 15tr", "dưới 10 triệu",
    // "từ 5 đến 10tr", "15 củ trở lên", "không quá 20.000.000"...
    // Trả về null nếu câu hỏi không phải dạng lọc / đếm.
    // =========================================================

    private static final Pattern PRICE_PATTERN = Pattern.compile(
            "(\\d+(?:[.,]\\d+)*+)\\s*(trieu|tr|cu|m|nghin|ngan|k|dong|vnd|d)?(?![a-z0-9])"
    );

    private static final Pattern COUNT_PATTERN = Pattern.compile(
            "bao nhieu (san pham|sp|mau|loai|cai|chiec)"
                    + "|may (san pham|sp|mau|loai)"
                    + "|tong so|\\bdem\\b"
    );

    private String buildFilteredContext(String question) {
        String text = normalize(question);

        BigDecimal[] range = parsePriceRange(text);
        boolean isCountQuestion = COUNT_PATTERN.matcher(text).find();

        if (range == null && !isCountQuestion) {
            return null;
        }

        BigDecimal min = range == null ? null : range[0];
        BigDecimal max = range == null ? null : range[1];

        List<Product> all = productRepository.findByStatusAndCategory_Status(
                Product.Status.ACTIVE,
                Category.Status.ACTIVE
        );

        // Danh mục được nhắc tới trong câu hỏi (nếu có)
        Set<String> categories = new LinkedHashSet<>();
        for (Product product : all) {
            Category category = product.getCategory();
            if (category != null && mentionsCategory(text, category.getName())) {
                categories.add(category.getName());
            }
        }

        List<Product> matched = all.stream()
                .filter(p -> p.getPrice() != null)
                .filter(p -> min == null || p.getPrice().compareTo(min) > 0
                        || (range[2] != null && p.getPrice().compareTo(min) == 0))
                .filter(p -> max == null || p.getPrice().compareTo(max) < 0
                        || (range[2] != null && p.getPrice().compareTo(max) == 0))
                .filter(p -> categories.isEmpty()
                        || (p.getCategory() != null
                        && categories.contains(p.getCategory().getName())))
                .sorted(Comparator.comparing(Product::getPrice))
                .toList();

        StringBuilder condition = new StringBuilder();
        if (min != null && max != null) {
            condition.append("giá từ ").append(formatPrice(min))
                    .append(" đến ").append(formatPrice(max)).append(" VND");
        } else if (min != null) {
            condition.append("giá trên ").append(formatPrice(min)).append(" VND");
        } else if (max != null) {
            condition.append("giá dưới ").append(formatPrice(max)).append(" VND");
        }
        if (!categories.isEmpty()) {
            if (!condition.isEmpty()) {
                condition.append(", ");
            }
            condition.append("thuộc danh mục ")
                    .append(String.join(", ", categories));
        }

        StringBuilder context = new StringBuilder();
        context.append("KẾT QUẢ TRA CỨU CHÍNH XÁC TỪ HỆ THỐNG ")
                .append("(đã lọc toàn bộ sản phẩm đang bán):\n")
                .append("Có ĐÚNG ").append(matched.size())
                .append(" sản phẩm")
                .append(condition.isEmpty() ? "" : " " + condition)
                .append(".\n")
                .append("Hãy dùng đúng con số ").append(matched.size())
                .append(", không tự đếm lại.\n\n");

        if (matched.isEmpty()) {
            context.append("Không có sản phẩm nào thỏa điều kiện.\n");
            return context.toString();
        }

        context.append("Danh sách (sắp xếp theo giá tăng dần):\n");

        int index = 1;
        for (Product product : matched) {
            if (index > 40) {
                context.append("... và ")
                        .append(matched.size() - 40)
                        .append(" sản phẩm khác.\n");
                break;
            }

            context.append(index++).append(". ")
                    .append(product.getName())
                    .append(" - ").append(formatPrice(product.getPrice()))
                    .append(" VND");

            if (product.getCategory() != null) {
                context.append(" - ").append(product.getCategory().getName());
            }

            context.append(" - tồn kho: ").append(product.getQuantity())
                    .append("\n");
        }

        return context.toString();
    }

    /**
     * Trả về [min, max, inclusive] hoặc null nếu không có điều kiện giá.
     * inclusive != null nghĩa là lấy cả giá trị biên ("từ ... đến ...").
     */
    private BigDecimal[] parsePriceRange(String input) {
        // "5-10tr" / "5 den 10 trieu" -> "5tr - 10tr" / "5trieu den 10trieu"
        String text = input.replaceAll(
                "(\\d+)\\s*(-|~|den|toi)\\s*(\\d+(?:[.,]\\d+)?)\\s*(trieu|tr|cu|m|nghin|ngan|k)(?![a-z])",
                "$1$4 $2 $3$4"
        );

        List<BigDecimal> prices = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        List<Integer> ends = new ArrayList<>();

        Matcher matcher = PRICE_PATTERN.matcher(text);
        while (matcher.find()) {
            String before = text.substring(
                    Math.max(0, matcher.start() - 20), matcher.start()
            );
            BigDecimal value = toPrice(
                    matcher.group(1), matcher.group(2), hasPriceWord(before)
            );
            if (value != null) {
                prices.add(value);
                starts.add(matcher.start());
                ends.add(matcher.end());
            }
        }

        if (prices.isEmpty()) {
            return null;
        }

        // Khoảng giá: "từ 5 đến 10tr", "5 - 10 triệu", "khoảng 5 tới 10tr"
        if (prices.size() >= 2) {
            String between = text.substring(ends.get(0), starts.get(1));
            if (between.matches("\\s*(den|toi|-|~|va)\\s*")) {
                BigDecimal a = prices.get(0);
                BigDecimal b = prices.get(1);

                // "5 - 10tr": số đầu thiếu đơn vị thì lấy theo số sau
                if (a.compareTo(b) > 0) {
                    BigDecimal t = a;
                    a = b;
                    b = t;
                }
                return new BigDecimal[]{a, b, BigDecimal.ONE};
            }
        }

        BigDecimal price = prices.get(0);
        String before = text.substring(
                Math.max(0, starts.get(0) - 25), starts.get(0)
        );
        String after = text.substring(
                ends.get(0), Math.min(text.length(), ends.get(0) + 15)
        );

        if (before.matches(".*(duoi|nho hon|re hon|thap hon|it hon|khong qua|toi da|<).*")
                || after.matches("\\s*(tro xuong|do lai|do xuong|tro lai).*")) {
            boolean inclusive =
                    before.matches(".*(khong qua|toi da).*")
                            || after.matches("\\s*(tro xuong|do lai|do xuong|tro lai).*");
            return new BigDecimal[]{null, price, inclusive ? BigDecimal.ONE : null};
        }

        if (before.matches(".*(tu)\\s*$")
                || after.matches("\\s*(tro len|tro di).*")) {
            return new BigDecimal[]{price, null, BigDecimal.ONE};
        }

        if (before.matches(".*(tren|hon|lon hon|cao hon|nhieu hon|>).*")) {
            return new BigDecimal[]{price, null, null};
        }

        // Có nhắc giá nhưng không rõ trên / dưới: không lọc
        return null;
    }

    private boolean hasPriceWord(String before) {
        return before.matches(
                ".*(tren|duoi|hon|tu|den|toi|gia|khong qua|toi da|tam|khoang|<|>)\\s*$"
        );
    }

    /**
     * Đổi "15" + "tr" -> 15.000.000. Số không có đơn vị chỉ được tính
     * là giá khi >= 100.000 hoặc đứng ngay sau từ chỉ giá ("trên 15").
     */
    private BigDecimal toPrice(String number, String unit, boolean afterPriceWord) {
        try {
            if (unit != null && !unit.matches("d|dong|vnd")) {
                String n = number;
                if (n.chars().filter(c -> c == '.' || c == ',').count() > 1) {
                    n = n.replaceAll("[.,]", "");
                } else {
                    n = n.replace(',', '.');
                }

                BigDecimal value = new BigDecimal(n);
                BigDecimal multiplier = switch (unit) {
                    case "k", "nghin", "ngan" -> BigDecimal.valueOf(1_000);
                    default -> BigDecimal.valueOf(1_000_000);
                };
                return value.multiply(multiplier);
            }

            BigDecimal value = new BigDecimal(number.replaceAll("[.,]", ""));

            if (value.compareTo(BigDecimal.valueOf(100_000)) >= 0) {
                return value;
            }

            if (afterPriceWord && value.compareTo(BigDecimal.valueOf(1_000)) < 0) {
                return value.multiply(BigDecimal.valueOf(1_000_000));
            }

            return null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean mentionsCategory(String text, String categoryName) {
        if (categoryName == null) {
            return false;
        }

        // "Bàn phím và chuột" -> khớp cả "bàn phím" hoặc "chuột"
        for (String part : normalize(categoryName).split("\\s+va\\s+|,")) {
            String keyword = part.trim();
            if (keyword.length() >= 3
                    && Pattern.compile("(^|\\s)" + Pattern.quote(keyword) + "(\\s|$)")
                    .matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    /** Chữ thường, bỏ dấu tiếng Việt, gọn khoảng trắng. */
    private String normalize(String input) {
        String text = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd');

        return text.replaceAll("[^a-z0-9.,<>~\\-\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String formatPrice(BigDecimal price) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols();
        symbols.setGroupingSeparator('.');
        return new DecimalFormat("#,##0", symbols).format(price);
    }

    private String buildProductContext(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return "Không tìm thấy sản phẩm đang hoạt động trong hệ thống.";
        }

        StringBuilder context = new StringBuilder();

        for (Product product : products) {
            context.append("- Tên: ")
                    .append(product.getName())
                    .append("\n");

            context.append("  Giá: ")
                    .append(product.getPrice())
                    .append(" VND\n");

            context.append("  Số lượng tồn kho: ")
                    .append(product.getQuantity())
                    .append("\n");

            if (product.getCategory() != null) {
                context.append("  Danh mục: ")
                        .append(product.getCategory().getName())
                        .append("\n");
            }

            if (product.getDescription() != null
                    && !product.getDescription().isBlank()) {
                context.append("  Mô tả: ")
                        .append(product.getDescription())
                        .append("\n");
            }

            context.append("\n");
        }

        return context.toString();
    }

    public static class ChatRequest {
        private String message;

        public ChatRequest() {
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }
    }
}
