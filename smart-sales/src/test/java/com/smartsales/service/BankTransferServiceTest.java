package com.smartsales.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class BankTransferServiceTest {

    @Test
    void extractOrderIdFromRealBankContents() {

        // Nội dung thực tế các ngân hàng hay thêm tiền tố / hậu tố
        assertEquals(123L, BankTransferService.extractOrderId("SS123"));
        assertEquals(123L, BankTransferService.extractOrderId("MBVCB.3278907687.SS123.CT tu 0123 toi 0987"));
        assertEquals(45L, BankTransferService.extractOrderId("NGUYEN VAN A chuyen tien ss45"));
        assertEquals(45L, BankTransferService.extractOrderId("SS 45"));
        assertEquals(1234L, BankTransferService.extractOrderId("SS1234 FT26343"));

        assertNull(BankTransferService.extractOrderId("chuyen tien mua hang"));
        assertNull(BankTransferService.extractOrderId(null));
    }

    @Test
    void accountNameNormalizedForVietQr() {

        BankTransferService service = new BankTransferService();
        ReflectionTestUtils.setField(service, "accountName", "  Nguyễn Văn Đức ");

        assertEquals("NGUYEN VAN DUC", service.normalizedAccountName());
    }

    @Test
    void qrUrlContainsAmountAndContent() {

        BankTransferService service = new BankTransferService();
        ReflectionTestUtils.setField(service, "bankId", "MB");
        ReflectionTestUtils.setField(service, "accountNo", "0123456789");
        ReflectionTestUtils.setField(service, "accountName", "Trần Thị B");

        String url = service.qrImageUrl(2290000, "SS77");

        assertEquals(
                "https://img.vietqr.io/image/MB-0123456789-compact2.png"
                        + "?amount=2290000&addInfo=SS77&accountName=TRAN%20THI%20B",
                url
        );
    }

    @Test
    void webhookRequiresExactApiKey() {

        BankTransferService service = new BankTransferService();
        ReflectionTestUtils.setField(service, "webhookApiKey", "KEY123");

        assertTrue(service.isValidWebhook("Apikey KEY123"));
        assertFalse(service.isValidWebhook("Apikey KEY12"));
        assertFalse(service.isValidWebhook("Bearer KEY123"));
        assertFalse(service.isValidWebhook(null));

        ReflectionTestUtils.setField(service, "webhookApiKey", "");
        assertFalse(service.isValidWebhook("Apikey "));
    }
}
