package com.dev.backend.utils;

import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Chuyển đổi tài liệu PDF (vận đơn sàn AWB) sang danh sách Data URL PNG độ nét cao
 * để trình duyệt hiển thị bằng thẻ {@code <img>} và in trực tiếp không bị chặn bởi CSP frame-src/object-src.
 */
@Slf4j
public final class PdfSangAnhHelper {

    public static final float DPI_MAC_DINH = 220f;
    public static final int SO_TRANG_TOI_DA = 10;
    private static final long GIOI_HAN_BO_NHO_BYTES = 32L * 1024 * 1024;
    private static final String PNG_DATA_URL_PREFIX = "data:image/png;base64,";

    private PdfSangAnhHelper() {
    }

    public static boolean laPdf(byte[] bytes) {
        return bytes != null
                && bytes.length >= 4
                && bytes[0] == '%'
                && bytes[1] == 'P'
                && bytes[2] == 'D'
                && bytes[3] == 'F';
    }

    public static List<String> chuyenPdfThanhDataUrlPng(byte[] pdfBytes) {
        return chuyenPdfThanhDataUrlPng(pdfBytes, DPI_MAC_DINH);
    }

    public static List<String> chuyenPdfThanhDataUrlPng(byte[] pdfBytes, float dpi) {
        if (!laPdf(pdfBytes)) {
            return List.of();
        }
        float effectiveDpi = dpi > 0 ? dpi : DPI_MAC_DINH;
        try (ByteArrayInputStream bais = new ByteArrayInputStream(pdfBytes);
             PDDocument document = PDDocument.load(
                     bais,
                     MemoryUsageSetting.setupMainMemoryOnly(GIOI_HAN_BO_NHO_BYTES)
             )) {
            int tongTrang = document.getNumberOfPages();
            if (tongTrang <= 0) {
                return List.of();
            }
            int soTrangRender = Math.min(tongTrang, SO_TRANG_TOI_DA);
            PDFRenderer renderer = new PDFRenderer(document);
            List<String> ketQua = new ArrayList<>(soTrangRender);

            for (int pageIndex = 0; pageIndex < soTrangRender; pageIndex++) {
                BufferedImage image = renderer.renderImageWithDPI(pageIndex, effectiveDpi, ImageType.RGB);
                try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                    if (ImageIO.write(image, "png", baos)) {
                        String base64 = Base64.getEncoder().encodeToString(baos.toByteArray());
                        ketQua.add(PNG_DATA_URL_PREFIX + base64);
                    }
                }
            }
            return ketQua;
        } catch (Exception ex) {
            log.warn("Không thể chuyển PDF vận đơn sang ảnh PNG: {}", ex.getMessage());
            return List.of();
        }
    }
}
