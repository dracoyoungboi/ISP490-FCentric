import React from "react";
import { QRCodeSVG } from "qrcode.react";
import PrintDocCode from "@/components/print/PrintDocCode";
import { useVanDonSanHienThi } from "@/components/print/useVanDonSanHienThi";
import { t } from "@/i18n";
import "@/components/print/lazadaAwb.css";

/**
 * Bản in Vận Đơn Lazada Chuẩn Sàn AWB (Air Waybill) khổ tem nhiệt A6 (100 × 150 mm).
 * Tự động tải vận đơn chính thức từ Lazada (/van-don-san/hien-thi dạng ảnh PNG hoặc HTML sạch để không bị CSP chặn khung)
 * hoặc fallback về /van-don-san và tem nhiệt A6 nội bộ FCentric khi môi trường thử nghiệm chưa cấp tệp gốc.
 */
export default function LazadaAwbDocument({ model, company }) {
    const shippingDocUrl = model?.shippingDocUrl || null;
    const { activeDoc, reload } = useVanDonSanHienThi({
        shippingDocUrl,
        defaultFileName: "van-don-lazada.pdf",
    });

    if (!model) return null;

    const channelInfo = model.channelOrderInfo || {};
    const recipient = model.recipient || {};
    const orderCode = channelInfo.orderCode || "530454604685005";
    const rawChannelTracking = channelInfo.trackingBarcode
        || (channelInfo.trackingCode && channelInfo.trackingCode !== "—" ? channelInfo.trackingCode : null);
    const trackingCode = activeDoc.resolvedTracking || rawChannelTracking || (orderCode !== "—" ? orderCode : "BESTMP0055505096VNA");
    const routingCode = model.routingCode || "3-BNO-TAP";
    const stationCode = model.stationCode || "BN237B-00-00-03";
    const recipientTag = model.recipientTag || "WKD";
    const codLabel = model.codLabel || "THU HỘ(COD): 62.200 VNĐ";
    const inspectionLabel = model.inspectionLabel || "ĐƯỢC ĐỒNG KIỂM";
    const packageWeight = model.packageWeight || "Tổng KL: 0.3 KG";
    const pickupBy = model.pickupBy || "BEST EXPRESS";
    const deliveryBy = model.deliveryBy || "BEST EXPRESS";
    const serviceType = model.serviceType || "STANDARD";
    const qrValue = activeDoc.resolvedTracking || rawChannelTracking || model.qrCodeValue || trackingCode;
    const items = model.items || [];
    const totalQty = model.totalQuantity || items.reduce((s, it) => s + (it._quantity || 1), 0);
    const orderDateShort = model.orderDateShort || "07 Nov 2026";
    const senderName = company?.tenCongTy || "FCentric";

    const coTepAnh = activeDoc.status === "images" && activeDoc.imageUrls?.length > 0;
    const coTepKhung = activeDoc.status === "pdf" || activeDoc.status === "html";
    const biChanHoacDuPhongTep = activeDoc.status === "csp_blocked" || activeDoc.status === "pdf_fallback_actions";

    return (
        <div className="lawb-page-container">
            {activeDoc.status === "error" && (
                <div className="lawb-warning-banner no-print">
                    <div className="lawb-warning-desc">
                        {t("Không thể tải vận đơn từ Lazada: {{error}}. Đang hiển thị tem in nhiệt A6 nội bộ FCentric.", {
                            error: activeDoc.errorMessage || t("Lỗi kết nối"),
                        })}
                    </div>
                    <div className="lawb-official-pdf-actions">
                        <button
                            type="button"
                            onClick={reload}
                            className="lawb-btn lawb-btn-primary"
                        >
                            {t("Thử tải lại")}
                        </button>
                    </div>
                </div>
            )}

            {biChanHoacDuPhongTep && (
                <div className="lawb-warning-banner no-print">
                    <div className="lawb-warning-desc">
                        {activeDoc.status === "csp_blocked"
                            ? t("Trình duyệt đang chặn hiển thị trực tiếp tệp vận đơn gốc. Bạn có thể mở hoặc tải tệp về để in, hoặc dùng tem A6 nội bộ bên dưới.")
                            : t("Chưa hiển thị được bản ảnh của vận đơn gốc. Bạn có thể mở hoặc tải tệp gốc để in, hoặc dùng tem A6 nội bộ bên dưới.")}
                    </div>
                    {activeDoc.pdfUrl && (
                        <div className="lawb-official-pdf-actions">
                            <button
                                type="button"
                                onClick={() => window.open(activeDoc.pdfUrl, "_blank", "noopener")}
                                className="lawb-btn lawb-btn-primary"
                            >
                                {t("Mở tệp vận đơn")}
                            </button>
                            <a
                                href={activeDoc.pdfUrl}
                                download={activeDoc.fileName || "van-don-lazada.pdf"}
                                className="lawb-btn"
                            >
                                {t("Tải xuống")}
                            </a>
                        </div>
                    )}
                </div>
            )}

            {coTepAnh ? (
                <div className="lawb-official-images-wrapper">
                    {activeDoc.imageUrls.map((src, idx) => (
                        <img
                            key={idx}
                            src={src}
                            alt={t("Vận đơn AWB chính thức Lazada")}
                            className="lawb-pdf-page-img"
                        />
                    ))}
                </div>
            ) : coTepKhung ? (
                <div className="lawb-official-pdf-embed-wrapper">
                    {activeDoc.status === "pdf" ? (
                        <iframe
                            src={activeDoc.pdfUrl}
                            title={t("Vận đơn AWB chính thức Lazada")}
                            className="lawb-pdf-viewer pdoc-pdf-frame"
                        />
                    ) : (
                        <iframe
                            srcDoc={activeDoc.htmlContent}
                            title={t("Vận đơn AWB chính thức Lazada")}
                            className="lawb-pdf-viewer pdoc-pdf-frame"
                        />
                    )}
                </div>
            ) : activeDoc.status === "loading" ? (
                <div className="lawb-loading-box no-print">
                    <div className="lawb-loading-text">{t("Đang tải vận đơn từ Lazada...")}</div>
                </div>
            ) : (
                <div className="lawb-wrapper">
                    {/* Viền chữ watermark 4 cạnh */}
                    <div className="lawb-watermark-top">
                        <span>{trackingCode}</span>
                        <span>{trackingCode}</span>
                    </div>
                    <div className="lawb-watermark-bottom">
                        <span>{trackingCode}</span>
                        <span>{trackingCode}</span>
                    </div>
                    <div className="lawb-watermark-left">
                        <span>{trackingCode}</span>
                    </div>
                    <div className="lawb-watermark-right">
                        <span>{trackingCode}</span>
                    </div>

                    {/* Khung viền chính */}
                    <div className="lawb-card">
                        {/* 1. Header 3 cột */}
                        <div className="lawb-header">
                            <div className="lawb-header-col">
                                <div className="lawb-header-title">PICKUP BY</div>
                                <div className="lawb-carrier-logo">{pickupBy}</div>
                            </div>
                            <div className="lawb-header-col">
                                <div className="lawb-header-title">DELIVERY BY</div>
                                <div className="lawb-carrier-logo">{deliveryBy}</div>
                            </div>
                            <div className="lawb-header-col">
                                <div className="lawb-lazada-title">
                                    <span className="lawb-heart-icon">♥</span>
                                    <span>Lazada</span>
                                    <span>-</span>
                                </div>
                                <div className="lawb-lazada-tags">
                                    <span>{serviceType}</span>
                                    <span>PU</span>
                                    <span>MP</span>
                                </div>
                            </div>
                        </div>

                        {/* 2. Barcode to bản */}
                        <div className="lawb-barcode-section">
                            <div className="lawb-barcode-render">
                                <PrintDocCode
                                    mode="ma_vach"
                                    value={trackingCode}
                                    paperSize="A6"
                                    placement="body"
                                />
                            </div>
                            <div className="lawb-barcode-text">{trackingCode}</div>
                        </div>

                        {/* 3. Cụm Người nhận & Định tuyến */}
                        <div className="lawb-routing-grid">
                            <div className="lawb-recipient-col">
                                <div className="lawb-recipient-header">
                                    <div>
                                        Người nhận: <strong>{recipient.customer || "Khách hàng"}</strong>
                                    </div>
                                    <span className="lawb-tag-wkd">{recipientTag}</span>
                                </div>
                                <div className="lawb-address-text">
                                    {recipient.address || "Địa chỉ nhận hàng"}
                                </div>
                                <div className="lawb-sender-text">
                                    Người gửi: <strong>{senderName}</strong>
                                </div>
                            </div>
                            <div className="lawb-sorting-col">
                                <div className="lawb-routing-code">{routingCode}</div>
                                <div className="lawb-qrcode-wrapper">
                                    <QRCodeSVG
                                        value={qrValue}
                                        size={54}
                                        level="M"
                                        marginSize={0}
                                    />
                                </div>
                            </div>
                        </div>

                        {/* 4. Số đơn hàng */}
                        <div className="lawb-order-row">
                            Số đơn: <strong>{orderCode}</strong>
                        </div>

                        {/* 5. Thanh 3 chỉ số nghiệp vụ */}
                        <div className="lawb-metrics-row">
                            <div className="lawb-metric-item lawb-metric-weight">
                                {packageWeight}
                            </div>
                            <div className="lawb-metric-item lawb-metric-inspection">
                                {inspectionLabel}
                            </div>
                            <div className="lawb-metric-item lawb-metric-cod">
                                {codLabel}
                            </div>
                        </div>

                        {/* 6. Bảng danh sách hàng hóa */}
                        <div className="lawb-items-section">
                            <div className="lawb-items-header">
                                <span>Danh sách SP (Tên - Phân loại - Mã Hàng)</span>
                                <span>(Ngày đặt: {orderDateShort})</span>
                                <span>SL ({totalQty})</span>
                            </div>
                            <div className="lawb-items-list">
                                {items.length === 0 ? (
                                    <div className="lawb-item-row">
                                        <div className="lawb-item-desc">Hàng hóa thời trang FCentric</div>
                                        <div className="lawb-item-qty">1</div>
                                    </div>
                                ) : (
                                    items.slice(0, 4).map((item, idx) => {
                                        const desc = [item.name, item.variant, item.sku].filter(Boolean).join(" - ");
                                        return (
                                            <div key={idx} className="lawb-item-row">
                                                <div className="lawb-item-desc">{desc}</div>
                                                <div className="lawb-item-qty">{item.quantity || item._quantity || 1}</div>
                                            </div>
                                        );
                                    })
                                )}
                                {items.length > 4 ? (
                                    <div className="lawb-item-row" style={{ fontStyle: "italic", fontSize: "6pt", color: "#666" }}>
                                        ... và {items.length - 4} sản phẩm khác trong kiện
                                    </div>
                                ) : null}
                            </div>
                        </div>

                        {/* 7. Footer pháp lý & mã trạm */}
                        <div className="lawb-footer-section">
                            <div className="lawb-legal-disclaimer">
                                ***Người gửi cam kết phát hành và gửi hoá đơn VAT cho người nhận đúng theo quy định của pháp luật. Các điều khoản khác về gửi, nhận đơn hàng được áp dụng như quy định của Luật Bưu Chính.
                            </div>
                            <div className="lawb-station-code">{stationCode}</div>
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
}

