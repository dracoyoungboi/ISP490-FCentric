package com.dev.backend.services.impl.entities;

import com.dev.backend.dto.response.customize.VanDonHienThiDto;
import com.dev.backend.dto.response.customize.VanDonSanDto;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class DonBanHangServiceVanDonHienThiTest {

    @Test
    void chuyenPdfSangDangAnhVoiPdfBase64DuPhong() throws Exception {
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.addPage(new PDPage());
            doc.save(out);
            pdfBytes = out.toByteArray();
        }

        VanDonHienThiDto dto = DonBanHangService.chuyenVanDonSangHienThi(
                new VanDonSanDto(pdfBytes, "application/pdf", "van-don-shopee-TEST.pdf")
        );

        assertEquals("anh", dto.loai());
        assertEquals(1, dto.trangAnh().size());
        assertTrue(dto.trangAnh().get(0).startsWith("data:image/png;base64,"));
        assertNotNull(dto.pdfBase64());
        assertEquals("van-don-shopee-TEST.pdf", dto.tenTep());
        assertNull(dto.html());
    }

    @Test
    void chuyenHtmlGiuNguyenDangHtml() {
        String html = "<html><body><div>Shopee Express</div></body></html>";
        VanDonHienThiDto dto = DonBanHangService.chuyenVanDonSangHienThi(
                new VanDonSanDto(html.getBytes(StandardCharsets.UTF_8), "text/html; charset=utf-8", "van-don.html")
        );

        assertEquals("html", dto.loai());
        assertTrue(dto.trangAnh().isEmpty());
        assertEquals(html, dto.html());
        assertNull(dto.pdfBase64());
    }

    @Test
    void pdfBiHongVanFallbackVePdfBase64DeNguoiDungMoHoacTaiXuong() {
        byte[] badPdf = "%PDF-1.4 broken".getBytes(StandardCharsets.US_ASCII);
        VanDonHienThiDto dto = DonBanHangService.chuyenVanDonSangHienThi(
                new VanDonSanDto(badPdf, "application/pdf", "broken.pdf")
        );

        assertEquals("pdf", dto.loai());
        assertTrue(dto.trangAnh().isEmpty());
        assertNotNull(dto.pdfBase64());
        assertEquals("broken.pdf", dto.tenTep());
    }
}
