import { test } from "node:test";
import assert from "node:assert/strict";
import {
    chuanHoaDonViVanChuyen,
    docLoiTuBlob,
    duongDanHienThiVanDon,
    giaiMaBase64ThanhPdfBlob,
    laHtmlNoiBoFCentric,
    laPdfBlob,
    laSuKienChanKhung,
    lamSachHtmlDeNhung,
    trichMaVanDonTuHtml,
    trichTheGhiChu,
} from "./shopeeAwbHelpers.js";

// Chạy: node --test src/components/print/shopeeAwbHelpers.test.js

test("nhận diện PDF theo Content-Type hoặc magic bytes %PDF", async () => {
    assert.equal(await laPdfBlob(new Blob(["abc"], { type: "application/pdf" })), true);
    assert.equal(await laPdfBlob(new Blob(["%PDF-1.4 content"], { type: "application/octet-stream" })), true);
    assert.equal(await laPdfBlob(new Blob(["<html><body>awb</body></html>"], { type: "text/html" })), false);
    assert.equal(await laPdfBlob(null), false);
});

test("phân biệt HTML nội bộ FCentric với HTML từ sàn và trích mã vận đơn thật", () => {
    const htmlNoiBo = `
      <div class="barcode-text">SPXVN068899112233</div>
      <div class="footer"><div>Shopee Express · Tem in nhiệt chuẩn A6 (100x150mm)</div></div>
      <script>window.onload = function() { window.focus(); window.print(); };</script>
    `;
    const htmlNoiBoLazada = `<div class="barcode-text">LZD123456</div><div class="footer"><div>FCentric Omnichannel · Tem in nhiệt chuẩn A6 (100x150mm)</div></div>`;
    const htmlNoiBoTikTok = `<div class="barcode-text">JT998877</div><div class="footer"><div>TikTok Shop · Tem in nhiệt chuẩn A6 (100x150mm)</div></div>`;
    const htmlSanShopee = `<!DOCTYPE html><html><body><h2>SHOPEE EXPRESS (SPX VN)</h2></body></html>`;

    assert.equal(laHtmlNoiBoFCentric(htmlNoiBo), true);
    assert.equal(laHtmlNoiBoFCentric(htmlNoiBoLazada), true);
    assert.equal(laHtmlNoiBoFCentric(htmlNoiBoTikTok), true);
    assert.equal(laHtmlNoiBoFCentric(htmlSanShopee), false);
    assert.equal(trichMaVanDonTuHtml(htmlNoiBo), "SPXVN068899112233");
    assert.equal(trichMaVanDonTuHtml(htmlNoiBoLazada), "LZD123456");
    assert.equal(trichMaVanDonTuHtml(htmlNoiBoTikTok), "JT998877");
    assert.equal(trichMaVanDonTuHtml(`<div class="barcode-text">—</div>`), null);
});

test("gỡ bỏ script auto window.print() khi nhúng HTML sàn vào khung A6", () => {
    const html = `<div>Label</div><script>window.onload = function() { window.print(); };</script><p>End</p>`;
    const cleaned = lamSachHtmlDeNhung(html);
    assert.equal(cleaned.includes("window.print"), false);
    assert.equal(cleaned.includes("<div>Label</div>"), true);
    assert.equal(cleaned.includes("<p>End</p>"), true);
});

test("đọc thông điệp lỗi JSON từ Axios Blob error", async () => {
    const err = {
        response: {
            data: new Blob([JSON.stringify({ message: "Đơn hàng đã bị hủy" })], { type: "application/json" }),
        },
    };
    assert.equal(await docLoiTuBlob(err), "Đơn hàng đã bị hủy");
    assert.equal(await docLoiTuBlob({ response: { data: new Blob(["not json"]) } }), null);
    assert.equal(await docLoiTuBlob({}), null);
});

test("trích xuất thẻ [VẬN ĐƠN] và [ĐƠN VỊ] trong ghi chú đơn hàng + chuẩn hóa tên hãng vận chuyển", () => {
    const ghiChu = "Đơn Shopee | [VẬN ĐƠN: SPXVN0512345678] | [ĐƠN VỊ: Shopee Xpress (SPX)]";
    assert.equal(trichTheGhiChu(ghiChu, "VẬN ĐƠN"), "SPXVN0512345678");
    assert.equal(trichTheGhiChu(ghiChu, "ĐƠN VỊ"), "Shopee Xpress (SPX)");
    assert.equal(chuanHoaDonViVanChuyen("Shopee Xpress (SPX)"), "SPX EXPRESS");
    assert.equal(chuanHoaDonViVanChuyen("J&T Express"), "J&T EXPRESS");
    assert.equal(chuanHoaDonViVanChuyen(null), null);
});

test("suy ra đường dẫn /hien-thi, giải mã PDF base64 và nhận diện sự kiện chặn khung", async () => {
    assert.equal(duongDanHienThiVanDon("/api/v1/don-ban-hang/42/van-don-san"), "/api/v1/don-ban-hang/42/van-don-san/hien-thi");
    assert.equal(duongDanHienThiVanDon("https://cdn.example.com/label.pdf"), null);
    assert.equal(duongDanHienThiVanDon(null), null);

    const pdfBlob = giaiMaBase64ThanhPdfBlob(btoa("%PDF-1.4\ntest"));
    assert.ok(pdfBlob instanceof Blob);
    assert.equal(pdfBlob.type, "application/pdf");
    assert.equal(await laPdfBlob(pdfBlob), true);
    assert.equal(giaiMaBase64ThanhPdfBlob("!!!"), null);
    assert.equal(giaiMaBase64ThanhPdfBlob(null), null);

    assert.equal(laSuKienChanKhung({ blockedURI: "blob:https://fcentric.net/abc", effectiveDirective: "frame-src" }), true);
    assert.equal(laSuKienChanKhung({ blockedURI: "https://evil.com/x.pdf", violatedDirective: "default-src 'self'" }), false);
    assert.equal(laSuKienChanKhung({ blockedURI: "https://fcentric.net/a.pdf", effectiveDirective: "object-src" }), true);
});
