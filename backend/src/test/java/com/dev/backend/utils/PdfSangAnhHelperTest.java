package com.dev.backend.utils;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PdfSangAnhHelperTest {

    private static byte[] taoPdfMau(int soTrang) throws Exception {
        try (PDDocument doc = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 0; i < soTrang; i++) {
                PDPage page = new PDPage(new PDRectangle(283.46f, 425.20f)); // A6 ~ 100x150mm
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.setNonStrokingColor(Color.BLACK);
                    cs.addRect(20, 320, 200, 40);
                    cs.fill();
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void laPdfNhanDienDungMagicBytes() throws Exception {
        assertTrue(PdfSangAnhHelper.laPdf(taoPdfMau(1)));
        assertTrue(PdfSangAnhHelper.laPdf("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII)));
        assertFalse(PdfSangAnhHelper.laPdf("<html><body>AWB</body></html>".getBytes(StandardCharsets.UTF_8)));
        assertFalse(PdfSangAnhHelper.laPdf(new byte[]{1, 2, 3}));
        assertFalse(PdfSangAnhHelper.laPdf(null));
    }

    @Test
    void chuyenPdfNhieuTrangThanhDataUrlPngHopLe() throws Exception {
        byte[] pdfBytes = taoPdfMau(2);

        List<String> pages = PdfSangAnhHelper.chuyenPdfThanhDataUrlPng(pdfBytes, 150f);

        assertEquals(2, pages.size());
        for (String dataUrl : pages) {
            assertTrue(dataUrl.startsWith("data:image/png;base64,"));
            byte[] pngBytes = Base64.getDecoder().decode(dataUrl.substring("data:image/png;base64,".length()));
            assertTrue(pngBytes.length > 100);
            // Magic bytes PNG: 89 50 4E 47 0D 0A 1A 0A
            assertEquals((byte) 0x89, pngBytes[0]);
            assertEquals((byte) 'P', pngBytes[1]);
            assertEquals((byte) 'N', pngBytes[2]);
            assertEquals((byte) 'G', pngBytes[3]);
        }
    }

    @Test
    void duLieuKhongHopLeHoacHongKhongNemNgoaiLe() {
        assertTrue(PdfSangAnhHelper.chuyenPdfThanhDataUrlPng(null).isEmpty());
        assertTrue(PdfSangAnhHelper.chuyenPdfThanhDataUrlPng("not a pdf".getBytes(StandardCharsets.UTF_8)).isEmpty());
        assertTrue(PdfSangAnhHelper.chuyenPdfThanhDataUrlPng("%PDF-corrupt-content".getBytes(StandardCharsets.US_ASCII)).isEmpty());
    }
}
