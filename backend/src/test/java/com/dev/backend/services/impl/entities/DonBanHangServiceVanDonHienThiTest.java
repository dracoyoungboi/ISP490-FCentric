package com.dev.backend.services.impl.entities;

import com.dev.backend.dto.response.customize.VanDonHienThiDto;
import com.dev.backend.dto.response.customize.VanDonSanDto;
import com.dev.backend.entities.DonBanHang;
import com.dev.backend.entities.KenhBanHang;
import com.dev.backend.repository.DonBanHangRepository;
import com.dev.backend.services.KenhBanHangDongBoService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DonBanHangServiceVanDonHienThiTest {

    private static byte[] taoPdfMau() throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.addPage(new PDPage());
            doc.save(out);
            return out.toByteArray();
        }
    }

    private DonBanHangService taoServiceVoiDon(DonBanHang don, KenhBanHangDongBoService dongBoService) {
        DonBanHangRepository repo = mock(DonBanHangRepository.class);
        when(repo.findById(don.getId())).thenReturn(Optional.of(don));
        DonBanHangService service = new DonBanHangService(repo);
        ReflectionTestUtils.setField(service, "repository", repo);
        ReflectionTestUtils.setField(service, "donBanHangRepository", repo);
        ReflectionTestUtils.setField(service, "kenhBanHangDongBoService", dongBoService);
        return service;
    }

    @Test
    void chuyenPdfSangDangAnhVoiPdfBase64DuPhong() throws Exception {
        byte[] pdfBytes = taoPdfMau();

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

    @Test
    void tiktokTaiPdfTuCacheThanhCongVaChuyenSangAnhPng() throws Exception {
        byte[] pdfBytes = taoPdfMau();
        DonBanHang don = DonBanHang.builder()
                .id(101)
                .soDonHang("TTS-587143")
                .maDonHangKenh("587143")
                .trangThai(1)
                .kenhBanHang(KenhBanHang.builder().maKenh("TIKTOK").tenKenh("TikTok Shop").build())
                .ghiChu("[KIỆN: PKG-1] | [PDF_AWB: https://cdn.tiktok.example/valid.pdf]")
                .build();
        KenhBanHangDongBoService dongBoMock = mock(KenhBanHangDongBoService.class);
        DonBanHangService service = taoServiceVoiDon(don, dongBoMock);
        service.pdfUrlDownloader = url -> "https://cdn.tiktok.example/valid.pdf".equals(url) ? pdfBytes : null;

        VanDonHienThiDto res = service.layVanDonSanHienThi(101);

        assertEquals("anh", res.loai());
        assertEquals(1, res.trangAnh().size());
        assertTrue(res.trangAnh().get(0).startsWith("data:image/png;base64,"));
        assertEquals("van-don-tiktok-TTS-587143.pdf", res.tenTep());
        verifyNoInteractions(dongBoMock);
    }

    @Test
    void tiktokLinkCuHetHan_tuDongLamMoiBoQuaCacheVaTaiPdfMoi() throws Exception {
        byte[] pdfBytes = taoPdfMau();
        DonBanHang don = DonBanHang.builder()
                .id(102)
                .soDonHang("TTS-998877")
                .maDonHangKenh("998877")
                .trangThai(1)
                .kenhBanHang(KenhBanHang.builder().maKenh("TIKTOK_SHOP").tenKenh("TikTok Shop").build())
                .ghiChu("[PDF_AWB: https://cdn.tiktok.example/expired.pdf]")
                .build();
        KenhBanHangDongBoService dongBoMock = mock(KenhBanHangDongBoService.class);
        when(dongBoMock.layShippingDocumentUrlTikTok("998877", true))
                .thenReturn("https://cdn.tiktok.example/fresh.pdf");

        DonBanHangService service = taoServiceVoiDon(don, dongBoMock);
        service.pdfUrlDownloader = url -> "https://cdn.tiktok.example/fresh.pdf".equals(url) ? pdfBytes : null;

        VanDonHienThiDto res = service.layVanDonSanHienThi(102);

        assertEquals("anh", res.loai());
        assertEquals(1, res.trangAnh().size());
        verify(dongBoMock).layShippingDocumentUrlTikTok("998877", true);
    }

    @Test
    void tiktokChuaCoPdfGoc_fallbackTemA6NoiBoChuan() {
        DonBanHang don = DonBanHang.builder()
                .id(103)
                .soDonHang("TTS-112233")
                .maDonHangKenh("112233")
                .trangThai(1)
                .kenhBanHang(KenhBanHang.builder().maKenh("TIKTOK").tenKenh("TikTok Shop").build())
                .ghiChu("[VẬN ĐƠN: JT998877 - J&T Express]")
                .build();
        KenhBanHangDongBoService dongBoMock = mock(KenhBanHangDongBoService.class);
        when(dongBoMock.layShippingDocumentUrlTikTok("112233", false)).thenReturn(null);

        DonBanHangService service = taoServiceVoiDon(don, dongBoMock);
        service.pdfUrlDownloader = url -> null;

        VanDonHienThiDto res = service.layVanDonSanHienThi(103);

        assertEquals("html", res.loai());
        assertNotNull(res.html());
        assertTrue(res.html().contains("TikTok Shop · Tem in nhiệt chuẩn A6 (100x150mm)"));
        assertTrue(res.html().contains("JT998877"));
    }

    @Test
    void chanUrlPdfKhongAnToanHoacDiaChiNoiBo() {
        assertFalse(DonBanHangService.laUrlPdfAnToan(null));
        assertFalse(DonBanHangService.laUrlPdfAnToan("http://cdn.tiktok.com/label.pdf"));
        assertFalse(DonBanHangService.laUrlPdfAnToan("file:///etc/passwd"));
        assertFalse(DonBanHangService.laUrlPdfAnToan("https://localhost/label.pdf"));
        assertFalse(DonBanHangService.laUrlPdfAnToan("https://127.0.0.1/label.pdf"));
        assertFalse(DonBanHangService.laUrlPdfAnToan("https://169.254.169.254/latest/meta-data"));
        assertFalse(DonBanHangService.laUrlPdfAnToan("https://10.0.0.5/awb.pdf"));
        assertTrue(DonBanHangService.laUrlPdfAnToan("https://p16-oec-sg.ibyteimg.com/label.pdf"));
    }
}
