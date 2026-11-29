import { useCallback, useEffect, useRef, useState } from "react";
import {
    docLoiTuBlob,
    duongDanHienThiVanDon,
    giaiMaBase64ThanhPdfBlob,
    laHtmlNoiBoFCentric,
    laPdfBlob,
    laSuKienChanKhung,
    lamSachHtmlDeNhung,
    trichMaVanDonTuHtml,
} from "@/components/print/shopeeAwbHelpers";
import apiClient from "@/services/apiClient";
import { getApiErrorMessage } from "@/utils/apiError";
import { t } from "@/i18n";

const EMPTY_DOC_STATE = {
    key: null,
    status: "idle",
    imageUrls: [],
    pdfUrl: null,
    fileName: null,
    htmlContent: null,
    resolvedTracking: null,
    errorMessage: null,
};

/**
 * Hook tải vận đơn chính thức từ backend ở định dạng an toàn cho trình duyệt
 * (ưu tiên /van-don-san/hien-thi trả ảnh PNG để không bị CSP chặn khung,
 * fallback sang /van-don-san blob hoặc HTML nội bộ A6 FCentric).
 */
export function useVanDonSanHienThi({ shippingDocUrl, defaultFileName = "van-don-san.pdf" }) {
    const [reloadSeq, setReloadSeq] = useState(0);
    const [docState, setDocState] = useState(EMPTY_DOC_STATE);
    const pdfUrlRef = useRef(null);

    const isInternalApi = Boolean(shippingDocUrl && shippingDocUrl.startsWith("/"));
    const fetchKey = isInternalApi ? `${shippingDocUrl}#${reloadSeq}` : null;

    useEffect(() => {
        const xuLyChanKhung = (ev) => {
            if (!laSuKienChanKhung(ev)) return;
            setDocState((prev) => (prev.status === "pdf" ? { ...prev, status: "csp_blocked" } : prev));
        };
        window.addEventListener("securitypolicyviolation", xuLyChanKhung);
        return () => window.removeEventListener("securitypolicyviolation", xuLyChanKhung);
    }, []);

    useEffect(() => {
        const giaiPhongPdfUrl = () => {
            if (pdfUrlRef.current) {
                window.URL.revokeObjectURL(pdfUrlRef.current);
                pdfUrlRef.current = null;
            }
        };

        if (!fetchKey || !shippingDocUrl) {
            giaiPhongPdfUrl();
            return undefined;
        }

        let huy = false;
        giaiPhongPdfUrl();

        const taiVanDonNoiBo = async () => {
            try {
                const previewUrl = duongDanHienThiVanDon(shippingDocUrl);
                if (previewUrl) {
                    try {
                        const previewRes = await apiClient.get(previewUrl);
                        if (huy) return;
                        const dto = previewRes?.data?.data;
                        if (dto?.loai === "anh" && Array.isArray(dto.trangAnh) && dto.trangAnh.length > 0) {
                            setDocState({
                                key: fetchKey,
                                status: "images",
                                imageUrls: dto.trangAnh,
                                pdfUrl: null,
                                fileName: dto.tenTep || defaultFileName,
                                htmlContent: null,
                                resolvedTracking: null,
                                errorMessage: null,
                            });
                            return;
                        }
                        if (dto?.loai === "html" && typeof dto.html === "string") {
                            if (laHtmlNoiBoFCentric(dto.html)) {
                                setDocState({
                                    key: fetchKey,
                                    status: "fallback",
                                    imageUrls: [],
                                    pdfUrl: null,
                                    fileName: dto.tenTep || null,
                                    htmlContent: null,
                                    resolvedTracking: trichMaVanDonTuHtml(dto.html),
                                    errorMessage: null,
                                });
                                return;
                            }
                            setDocState({
                                key: fetchKey,
                                status: "html",
                                imageUrls: [],
                                pdfUrl: null,
                                fileName: dto.tenTep || null,
                                htmlContent: lamSachHtmlDeNhung(dto.html),
                                resolvedTracking: null,
                                errorMessage: null,
                            });
                            return;
                        }
                        if (dto?.loai === "pdf" && dto.pdfBase64) {
                            const pdfBlob = giaiMaBase64ThanhPdfBlob(dto.pdfBase64);
                            const objectUrl = pdfBlob ? window.URL.createObjectURL(pdfBlob) : null;
                            if (huy) {
                                if (objectUrl) window.URL.revokeObjectURL(objectUrl);
                                return;
                            }
                            pdfUrlRef.current = objectUrl;
                            setDocState({
                                key: fetchKey,
                                status: "pdf_fallback_actions",
                                imageUrls: [],
                                pdfUrl: objectUrl,
                                fileName: dto.tenTep || defaultFileName,
                                htmlContent: null,
                                resolvedTracking: null,
                                errorMessage: null,
                            });
                            return;
                        }
                    } catch (previewErr) {
                        const httpStatus = previewErr?.response?.status;
                        if (httpStatus !== 404 && httpStatus !== 405) {
                            throw previewErr;
                        }
                    }
                }

                const res = await apiClient.get(shippingDocUrl, { responseType: "blob" });
                if (huy) return;
                const blob = res.data;
                if (await laPdfBlob(blob)) {
                    const pdfBlob = new Blob([blob], { type: "application/pdf" });
                    const objectUrl = window.URL.createObjectURL(pdfBlob);
                    if (huy) {
                        window.URL.revokeObjectURL(objectUrl);
                        return;
                    }
                    pdfUrlRef.current = objectUrl;
                    setDocState({
                        key: fetchKey,
                        status: "pdf",
                        imageUrls: [],
                        pdfUrl: objectUrl,
                        fileName: defaultFileName,
                        htmlContent: null,
                        resolvedTracking: null,
                        errorMessage: null,
                    });
                    return;
                }

                const text = await blob.text();
                if (huy) return;

                if (text.trim().startsWith("{")) {
                    let parsed = null;
                    try {
                        parsed = JSON.parse(text);
                    } catch {
                        parsed = null;
                    }
                    if (parsed) {
                        setDocState({
                            key: fetchKey,
                            status: "error",
                            imageUrls: [],
                            pdfUrl: null,
                            fileName: null,
                            htmlContent: null,
                            resolvedTracking: null,
                            errorMessage: parsed.message || parsed.error || t("Lỗi kết nối"),
                        });
                        return;
                    }
                }

                if (laHtmlNoiBoFCentric(text)) {
                    setDocState({
                        key: fetchKey,
                        status: "fallback",
                        imageUrls: [],
                        pdfUrl: null,
                        fileName: null,
                        htmlContent: null,
                        resolvedTracking: trichMaVanDonTuHtml(text),
                        errorMessage: null,
                    });
                    return;
                }

                setDocState({
                    key: fetchKey,
                    status: "html",
                    imageUrls: [],
                    pdfUrl: null,
                    fileName: null,
                    htmlContent: lamSachHtmlDeNhung(text),
                    resolvedTracking: null,
                    errorMessage: null,
                });
            } catch (err) {
                if (huy) return;
                const msgTuBlob = await docLoiTuBlob(err);
                const msg = msgTuBlob || getApiErrorMessage(err, t("Lỗi kết nối"));
                if (huy) return;
                setDocState({
                    key: fetchKey,
                    status: "error",
                    imageUrls: [],
                    pdfUrl: null,
                    fileName: null,
                    htmlContent: null,
                    resolvedTracking: null,
                    errorMessage: msg,
                });
            }
        };

        taiVanDonNoiBo();
        return () => {
            huy = true;
            giaiPhongPdfUrl();
        };
    }, [fetchKey, shippingDocUrl, defaultFileName]);

    const activeDoc = !shippingDocUrl
        ? {
            status: "idle",
            imageUrls: [],
            pdfUrl: null,
            fileName: null,
            htmlContent: null,
            resolvedTracking: null,
            errorMessage: null,
        }
        : !isInternalApi
            ? {
                status: "pdf",
                imageUrls: [],
                pdfUrl: shippingDocUrl,
                fileName: defaultFileName,
                htmlContent: null,
                resolvedTracking: null,
                errorMessage: null,
            }
            : docState.key === fetchKey
                ? docState
                : {
                    status: "loading",
                    imageUrls: [],
                    pdfUrl: null,
                    fileName: null,
                    htmlContent: null,
                    resolvedTracking: null,
                    errorMessage: null,
                };

    const reload = useCallback(() => setReloadSeq((n) => n + 1), []);

    return { activeDoc, reload };
}
