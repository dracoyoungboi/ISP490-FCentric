import React from "react";
import { QRCodeSVG } from "qrcode.react";
import PrintDocCode from "@/components/print/PrintDocCode";
import { useVanDonSanHienThi } from "@/components/print/useVanDonSanHienThi";
import { t } from "@/i18n";
import "@/components/print/shopeeAwb.css";

/**
 * Bản in Vận Đơn Shopee Chuẩn Sàn AWB (Air Waybill) khổ tem nhiệt A6 (100 × 150 mm).
 * Tự động tải vận đơn chính thức từ Shopee (/van-don-san/hien-thi dạng ảnh PNG để không bị CSP chặn khung)
 * hoặc fallback về /van-don-san và tem nhiệt A6 nội bộ FCentric khi sàn chưa trả tệp.
 */
export default function ShopeeAwbDocument({ model, company }) {
    const shippingDocUrl = model?.shippingDocUrl || null;
    const { activeDoc, reload } = useVanDonSanHienThi({
        shippingDocUrl,
        defaultFileName: "van-don-shopee.pdf",
    });

    if (!model) return null;

    const channelInfo = model.channelOrderInfo || {};
    const recipient = model.recipient || {};
    const orderCode = channelInfo.orderCode || "—";
    const rawChannelTracking = channelInfo.trackingBarcode
        || (channelInfo.trackingCode && channelInfo.trackingCode !== "—" ? channelInfo.trackingCode : null);
    const trackingCode = activeDoc.resolvedTracking || rawChannelTracking || orderCode;
    const routingCode = model.routingCode || "—";
    const stationCode = model.stationCode || "";
    const recipientTag = model.recipientTag || "";
    const codLabel = model.codLabel || "ĐÃ THANH TOÁN (COD: 0 đ)";
    const inspectionLabel = model.inspectionLabel || "ĐƯỢC ĐỒNG KIỂM";
    const packageWeight = model.packageWeight || "Tổng KL: 0.3 KG";
    const pickupBy = model.pickupBy || "SPX EXPRESS";
    const deliveryBy = model.deliveryBy || "SPX EXPRESS";
    const serviceType = model.serviceType || "SPX Express";
    const qrValue = activeDoc.resolvedTracking || rawChannelTracking || model.qrCodeValue || trackingCode;
    const items = model.items || [];
    const totalQty = model.totalQuantity || items.reduce((s, it) => s + (it._quantity || 1), 0);
    const orderDateShort = model.orderDateShort || "15 Nov 2026";
    const senderName = company?.tenCongTy || "FCentric";

    const coTepAnh = activeDoc.status === "images" && activeDoc.imageUrls?.length > 0;
    const coTepKhung = activeDoc.status === "pdf" || activeDoc.status === "html";
    const biChanHoacDuPhongTep = activeDoc.status === "csp_blocked" || activeDoc.status === "pdf_fallback_actions";

    return (
        <div className="sawb-page-container">
            {activeDoc.status === "error" && (
                <div className="sawb-warning-banner no-print">
                    <div className="sawb-warning-desc">
                        {t("Không thể tải vận đơn từ Shopee: {{error}}. Đang hiển thị tem in nhiệt A6 nội bộ FCentric.", {
                            error: activeDoc.errorMessage || t("Lỗi kết nối"),
                        })}
                    </div>
                    <div className="sawb-official-pdf-actions">
                        <button
                            type="button"
                            onClick={reload}
                            className="sawb-btn sawb-btn-primary"
                        >
                            {t("Thử tải lại")}
                        </button>
                    </div>
                </div>
            )}

            {biChanHoacDuPhongTep && (
                <div className="sawb-warning-banner no-print">
                    <div className="sawb-warning-desc">
                        {activeDoc.status === "csp_blocked"
                            ? t("Trình duyệt đang chặn hiển thị trực tiếp tệp vận đơn gốc. Bạn có thể mở hoặc tải tệp về để in, hoặc dùng tem A6 nội bộ bên dưới.")
                            : t("Chưa hiển thị được bản ảnh của vận đơn gốc. Bạn có thể mở hoặc tải tệp gốc để in, hoặc dùng tem A6 nội bộ bên dưới.")}
                    </div>
                    {activeDoc.pdfUrl && (
                        <div className="sawb-official-pdf-actions">
                            <button
                                type="button"
                                onClick={() => window.open(activeDoc.pdfUrl, "_blank", "noopener")}
                                className="sawb-btn sawb-btn-primary"
                            >
                                {t("Mở tệp vận đơn")}
                            </button>
                            <a
                                href={activeDoc.pdfUrl}
                                download={activeDoc.fileName || "van-don-shopee.pdf"}
                                className="sawb-btn"
                            >
                                {t("Tải xuống")}
                            </a>
                        </div>
                    )}
                </div>
            )}

            {coTepAnh ? (
                <div className="sawb-official-images-wrapper">
                    {activeDoc.imageUrls.map((src, idx) => (
                        <img
                            key={idx}
                            src={src}
                            alt={t("Vận đơn AWB chính thức Shopee")}
                            className="sawb-pdf-page-img"
                        />
                    ))}
                </div>
            ) : coTepKhung ? (
                <div className="sawb-official-pdf-embed-wrapper">
                    {activeDoc.status === "pdf" ? (
                        <iframe
                            src={activeDoc.pdfUrl}
                            title={t("Vận đơn AWB chính thức Shopee")}
                            className="sawb-pdf-viewer pdoc-pdf-frame"
                        />
                    ) : (
                        <iframe
                            srcDoc={activeDoc.htmlContent}
                            title={t("Vận đơn AWB chính thức Shopee")}
                            className="sawb-pdf-viewer pdoc-pdf-frame"
                        />
                    )}
                </div>
            ) : activeDoc.status === "loading" ? (
                <div className="sawb-loading-box no-print">
                    <div className="sawb-loading-text">{t("Đang tải vận đơn từ Shopee...")}</div>
                </div>
            ) : (
                <div className="sawb-wrapper">
                    {/* Viền chữ watermark 4 cạnh */}
                    <div className="sawb-watermark-top">
                        <span>{trackingCode}</span>
                        <span>{trackingCode}</span>
                    </div>
                    <div className="sawb-watermark-bottom">
                        <span>{trackingCode}</span>
                        <span>{trackingCode}</span>
                    </div>
                    <div className="sawb-watermark-left">
                        <span>{trackingCode}</span>
                    </div>
                    <div className="sawb-watermark-right">
                        <span>{trackingCode}</span>
                    </div>

                    {/* Khung viền chính */}
                    <div className="sawb-card">
                        {/* 1. Header 3 cột */}
                        <div className="sawb-header">
                            <div className="sawb-header-col">
                                <div className="sawb-header-title">{t("PICKUP BY")}</div>
                                <div className="sawb-carrier-logo">{pickupBy}</div>
                            </div>
                            <div className="sawb-header-col">
                                <div className="sawb-header-title">{t("DELIVERY BY")}</div>
                                <div className="sawb-carrier-logo">{deliveryBy}</div>
                            </div>
                            <div className="sawb-header-col">
                                <div className="sawb-shopee-title">
                                    <span>Shopee</span>
                                </div>
                                <div className="sawb-shopee-tags">
                                    <span>{serviceType}</span>
                                </div>
                            </div>
                        </div>

                        {/* 2. Barcode to bản */}
                        <div className="sawb-barcode-section">
                            <div className="sawb-barcode-render">
                                <PrintDocCode
                                    mode="ma_vach"
                                    value={trackingCode}
                                    paperSize="A6"
                                    placement="body"
                                />
                            </div>
                            <div className="sawb-barcode-text">{trackingCode}</div>
                        </div>

                        {/* 3. Cụm Người nhận & Định tuyến */}
                        <div className="sawb-routing-grid">
                            <div className="sawb-recipient-col">
                                <div className="sawb-recipient-header">
                                    <div className="sawb-recipient-name">
                                        {t("Người nhận:")} {recipient.customer || t("Khách hàng Shopee")}
                                    </div>
                                    {recipientTag && <span className="sawb-recipient-tag">{recipientTag}</span>}
                                </div>
                                <div className="sawb-recipient-address">
                                    {recipient.address || t("Theo bưu kiện giao vận Shopee")}
                                </div>
                                <div className="sawb-sender-row">
                                    <span>{t("Người gửi:")} {senderName}</span>
                                </div>
                            </div>

                            <div className="sawb-routing-col">
                                <div className="sawb-hub-code">{routingCode}</div>
                                <div className="sawb-qrcode-box">
                                    <QRCodeSVG value={qrValue} size={64} level="M" />
                                </div>
                            </div>
                        </div>

                        {/* 4. Dòng số đơn sàn */}
                        <div className="sawb-order-code-row">
                            <span>{t("Số đơn:")} {orderCode}</span>
                        </div>

                        {/* 5. Khối 3 chỉ số nghiệp vụ */}
                        <div className="sawb-metrics-row">
                            <div className="sawb-metric-item">{packageWeight}</div>
                            <div className="sawb-metric-item">{inspectionLabel}</div>
                            <div className="sawb-metric-item">{codLabel}</div>
                        </div>

                        {/* 6. Danh sách hàng hóa */}
                        <div className="sawb-items-section">
                            <div className="sawb-items-header">
                                <span>{t("Danh sách SP (Tên - Phân loại - Mã hàng)")}</span>
                                <span>({t("Ngày đặt:")} {orderDateShort})</span>
                                <span>{t("SL ({{count}})", { count: totalQty })}</span>
                            </div>
                            <div className="sawb-items-list">
                                {items.length > 0 ? (
                                    items.map((it, idx) => (
                                        <div key={idx} className="sawb-item-row">
                                            <div className="sawb-item-info">
                                                <span className="sawb-item-name">{it.name}</span>
                                                {it.variant && <span className="sawb-item-meta"> - {it.variant}</span>}
                                                {it.sku && <span className="sawb-item-meta"> - {it.sku}</span>}
                                            </div>
                                            <div className="sawb-item-qty">{it.quantity}</div>
                                        </div>
                                    ))
                                ) : (
                                    <div className="sawb-item-row">
                                        <div className="sawb-item-info">
                                            <span className="sawb-item-name">{t("Sản phẩm Shopee")}</span>
                                        </div>
                                        <div className="sawb-item-qty">1</div>
                                    </div>
                                )}
                            </div>
                        </div>

                        {/* 7. Footer */}
                        <div className="sawb-footer">
                            <div className="sawb-legal-text">
                                {t("**Người gửi cam kết tuân thủ mọi quy định vận chuyển theo quy định của pháp luật. Căn bản kiểm soát vô giá, nhận định đúng quy định Luật Bưu Chính.**")}
                            </div>
                            <div className="sawb-station-code">{stationCode}</div>
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
}
