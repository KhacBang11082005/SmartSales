package com.smartsales.controller;

import com.smartsales.service.DemoGatewayService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

// =====================================================
// API CỦA CỔNG THANH TOÁN GIẢ LẬP
//
// Đóng vai máy chủ của cổng (giống sandbox.vnpayment.vn),
// trang thanh toán /payment/demo-gateway gọi vào đây.
// Bảo vệ bằng chữ ký trên link thanh toán.
// =====================================================
@RestController
@RequestMapping("/api/demo-gateway")
public class DemoGatewayController {

    private final DemoGatewayService gateway;

    public DemoGatewayController(DemoGatewayService gateway) {
        this.gateway = gateway;
    }

    // Trang thanh toán kiểm tra link + lấy thông tin giao dịch
    @GetMapping("/checkout")
    public ResponseEntity<?> checkout(@RequestParam Map<String, String> params) {

        try {
            return ResponseEntity.ok(gateway.checkout(params));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    // Khách xác nhận thanh toán / hủy
    // Body: { link: {...tham số link}, action: SUCCESS|CANCEL, bankCode, sendIpn }
    @PostMapping("/process")
    public ResponseEntity<?> process(@RequestBody Map<String, Object> body) {

        try {
            Map<String, String> link = new HashMap<>();

            if (body.get("link") instanceof Map<?, ?> map) {
                map.forEach((k, v) -> link.put(String.valueOf(k), v == null ? "" : String.valueOf(v)));
            }

            String redirectUrl = gateway.process(
                    link,
                    String.valueOf(body.getOrDefault("action", "CANCEL")),
                    body.get("bankCode") == null ? null : String.valueOf(body.get("bankCode")),
                    !Boolean.FALSE.equals(body.get("sendIpn"))
            );

            return ResponseEntity.ok(Map.of("redirectUrl", redirectUrl));

        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}
