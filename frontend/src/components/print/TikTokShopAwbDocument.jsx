import React from "react";
import { QRCodeSVG } from "qrcode.react";
import PrintDocCode from "@/components/print/PrintDocCode";
import { useVanDonSanHienThi } from "@/components/print/useVanDonSanHienThi";
import { t } from "@/i18n";
import "@/components/print/tiktokShopAwb.css";

/**
 * Bản in Vận Đơn TikTok Shop Chuẩn Sàn AWB (Air Waybill) khổ tem nhiệt A6 (100 × 150 mm).
 * Tự động tải vận đơn chính thức từ TikTok Shop (/van-don-san/hien-thi dạng ảnh PNG để không bị CSP chặn khung)
 * hoặc fallback về /van-don-san và tem nhiệt A6 nội bộ FCentric khi sàn chưa trả tệp.
 */
export default function TikTokShopAwbDocument({ model, company }) {
    const shippingDocUrl = model?.shippingDocUrl || null;
    const { activeDoc, reload } = useVanDonSanHienThi({
        shippingDocUrl,
        defaultFileName: "van-don-tiktok.pdf",
    });

    if (!model) return null;

    const channelInfo = model.channelOrderInfo || {};
    const recipient = model.recipient || {};
    const orderCode = channelInfo.orderCode || "587143735838410130";
    const rawChannelTracking = channelInfo.trackingBarcode
        || (channelInfo.trackingCode && channelInfo.trackingCode !== "—" ? channelInfo.trackingCode : null);
    const trackingCode = activeDoc.resolvedTracking || rawChannelTracking || (orderCode !== "—" ? orderCode : "862728824413");
    const senderName = company?.tenCongTy || "F-centric";
    const rawCarrier = channelInfo.carrierName || model.deliveryBy || "";
    const carrierName = rawCarrier && rawCarrier !== "—" ? rawCarrier : "J&T Express";
    const serviceType = model.serviceType || "Giao Nhanh 24H";
    const packageWeight = model.packageWeight ? model.packageWeight.replace("Tổng KL: ", "").trim() : "0.300 KG";
    const orderDateTime = model.orderDateTimeFormatted || "2026-11-12 18:04";
    const expectedDelivery = model.expectedDeliveryFormatted || "15-11-2026";

    // Mã định tuyến (Sort code): ví dụ "473 / H024V02 / 018"
    const routingLines = (model.routingCode || "473\nH024V02\n018").split(/[\n/]/).map((s) => s.trim()).filter(Boolean);

    const coTepAnh = activeDoc.status === "images" && activeDoc.imageUrls?.length > 0;
    const coTepKhung = activeDoc.status === "pdf" || activeDoc.status === "html";
    const biChanHoacDuPhongTep = activeDoc.status === "csp_blocked" || activeDoc.status === "pdf_fallback_actions";

    return (
        <div className="ttawb-page-container">
            {activeDoc.status === "error" && (
                <div className="ttawb-warning-banner no-print">
                    <div className="ttawb-warning-desc">
                        {t("Không thể tải vận đơn từ TikTok Shop: {{error}}. Đang hiển thị tem in nhiệt A6 nội bộ FCentric.", {
                            error: activeDoc.errorMessage || t("Lỗi kết nối"),
                        })}
                    </div>
                    <div className="ttawb-official-pdf-actions">
                        <button
                            type="button"
                            onClick={reload}
                            className="ttawb-btn ttawb-btn-primary"
                        >
                            {t("Thử tải lại")}
                        </button>
                    </div>
                </div>
            )}

            {biChanHoacDuPhongTep && (
                <div className="ttawb-warning-banner no-print">
                    <div className="ttawb-warning-desc">
                        {activeDoc.status === "csp_blocked"
                            ? t("Trình duyệt đang chặn hiển thị trực tiếp tệp vận đơn gốc. Bạn có thể mở hoặc tải tệp về để in, hoặc dùng tem A6 nội bộ bên dưới.")
                            : t("Chưa hiển thị được bản ảnh của vận đơn gốc. Bạn có thể mở hoặc tải tệp gốc để in, hoặc dùng tem A6 nội bộ bên dưới.")}
                    </div>
                    {activeDoc.pdfUrl && (
                        <div className="ttawb-official-pdf-actions">
                            <button
                                type="button"
                                onClick={() => window.open(activeDoc.pdfUrl, "_blank", "noopener")}
                                className="ttawb-btn ttawb-btn-primary"
                            >
                                {t("Mở tệp vận đơn")}
                            </button>
                            <a
                                href={activeDoc.pdfUrl}
                                download={activeDoc.fileName || "van-don-tiktok.pdf"}
                                className="ttawb-btn ttawb-btn-secondary"
                            >
                                {t("Tải xuống")}
                            </a>
                        </div>
                    )}
                </div>
            )}

            {coTepAnh ? (
                <div className="ttawb-official-images-wrapper">
                    {activeDoc.imageUrls.map((src, idx) => (
                        <img
                            key={idx}
                            src={src}
                            alt={t("Vận đơn AWB chính thức TikTok Shop")}
                            className="ttawb-pdf-page-img"
                        />
                    ))}
                </div>
            ) : coTepKhung ? (
                <div className="ttawb-official-pdf-embed-wrapper">
                    {activeDoc.status === "pdf" ? (
                        <iframe
                            src={activeDoc.pdfUrl}
                            title={t("Vận đơn AWB chính thức TikTok Shop")}
                            className="ttawb-official-pdf-frame pdoc-pdf-frame"
                        />
                    ) : (
                        <iframe
                            srcDoc={activeDoc.htmlContent}
                            title={t("Vận đơn AWB chính thức TikTok Shop")}
                            className="ttawb-official-pdf-frame pdoc-pdf-frame"
                        />
                    )}
                </div>
            ) : activeDoc.status === "loading" ? (
                <div className="ttawb-loading-box no-print">
                    <div className="ttawb-loading-text">{t("Đang tải vận đơn từ TikTok Shop...")}</div>
                </div>
            ) : (
                <div className="ttawb-wrapper">
                    <div className="ttawb-simulated-container">
                        {/* 2 cạnh viền watermark mã vận đơn */}
                        <div className="ttawb-watermark-left">
                            <span>{trackingCode}</span>
                        </div>
                        <div className="ttawb-watermark-right">
                            <span>{trackingCode}</span>
                        </div>

                        {/* Khung viền chính của tem A6 */}
                        <div className="ttawb-card">
                            {/* 1. Header 3 phần: TikTok Shop | Carrier | Giao Nhanh 24H */}
                            <div className="ttawb-header">
                                <div className="ttawb-header-brand">
                                    <span style={{ fontSize: "11pt" }}>🎵</span>
                                    <span>TikTok Shop</span>
                                </div>
                                <div className="ttawb-header-carrier">
                                    {carrierName}
                                </div>
                                <div className="ttawb-header-badge">
                                    {serviceType}
                                </div>
                            </div>

                            {/* 2. Barcode to bản trung tâm */}
                            <div className="ttawb-barcode-section">
                                <div className="ttawb-barcode-render">
                                    <PrintDocCode
                                        mode="ma_vach"
                                        value={trackingCode}
                                        paperSize="A6"
                                        placement="body"
                                        showText={false}
                                    />
                                </div>
                                <div className="ttawb-barcode-text">{trackingCode}</div>
                            </div>

                            {/* 3. Người gửi */}
                            <div className="ttawb-sender-row">
                                <span className="ttawb-sender-title">{t("Người gửi")}</span>
                                <span className="ttawb-sender-name">{senderName}</span>
                            </div>

                            {/* 4. Cụm Người nhận & Định tuyến */}
                            <div className="ttawb-routing-grid">
                                <div className="ttawb-recipient-col">
                                    <div className="ttawb-recipient-header">
                                        <span className="ttawb-recipient-label">{t("Người nhận")}</span>
                                        <span className="ttawb-recipient-name">{recipient.customer || t("Khách TikTok")}</span>
                                    </div>
                                    {recipient.phone && recipient.phone !== "—" && (
                                        <div className="ttawb-recipient-phone">{recipient.phone}</div>
                                    )}
                                    <div className="ttawb-recipient-address">
                                        {recipient.address || t("Địa chỉ giao hàng TikTok Shop")}
                                    </div>
                                </div>

                                <div className="ttawb-routing-col">
                                    <div className="ttawb-routing-numbers">
                                        {routingLines.map((line, idx) => (
                                            <div key={idx} className="ttawb-routing-big">{line}</div>
                                        ))}
                                    </div>
                                    <div className="ttawb-routing-qr">
                                        <QRCodeSVG
                                            value={trackingCode}
                                            size={50}
                                            level="M"
                                            includeMargin={false}
                                        />
                                    </div>
                                </div>
                            </div>

                            {/* 5. Footer: QR Promo TikTok & Bảng chi tiết đơn */}
                            <div className="ttawb-footer">
                                <div className="ttawb-promo-col">
                                    <QRCodeSVG
                                        value="https://seller-vn.tiktok.com"
                                        size={44}
                                        level="L"
                                        includeMargin={false}
                                    />
                                    <div className="ttawb-promo-text-badge">
                                        {t("Nhận ưu đãi đến 40Tr VND khi mở shop mới trên TikTok. Quét QR ngay!")}
                                    </div>
                                </div>

                                <div className="ttawb-meta-col">
                                    <div className="ttawb-meta-row">
                                        <div className="ttawb-meta-label">{t("Trọng lượng:")}</div>
                                        <div className="ttawb-meta-val">{packageWeight}</div>
                                    </div>
                                    <div className="ttawb-meta-row">
                                        <div className="ttawb-meta-label">Order ID:</div>
                                        <div className="ttawb-meta-val">{orderCode}</div>
                                    </div>
                                    <div className="ttawb-meta-row">
                                        <div className="ttawb-meta-label">{t("Thời gian đặt hàng:")}</div>
                                        <div className="ttawb-meta-val">{orderDateTime}</div>
                                    </div>
                                    <div className="ttawb-meta-row">
                                        <div className="ttawb-meta-label">{t("Ngày giao dự kiến:")}</div>
                                        <div className="ttawb-meta-val">{expectedDelivery}</div>
                                    </div>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
}

