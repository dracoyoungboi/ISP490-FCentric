package com.dev.backend.repository;

/**
 * Luật tình trạng tồn dùng chung cho mọi màn (Báo cáo tồn kho, Báo cáo sản phẩm, Tổng quan các vai trò, Chi tiết kho):
 * so <b>số có thể bán</b> của từng mã ở từng kho với <b>tồn tối thiểu</b>.
 * <ul>
 *   <li>Hết hàng: có thể bán ≤ 0.</li>
 *   <li>Sắp hết hàng: có thể bán ≤ tồn tối thiểu.</li>
 *   <li>Còn hàng: còn lại.</li>
 * </ul>
 * Tồn tối thiểu lấy ở sản phẩm; sản phẩm để trống (null) thì lấy ngưỡng mặc định ở Cấu hình (DEFAULT_MIN_STOCK_ALERT).
 * Sản phẩm đặt 0 là chủ động tắt cảnh báo sắp hết: chỉ còn Hết hàng / Còn hàng.
 * <p>
 * Chỉ xét cặp (kho, mã) từng có lô ở kho đó, ở kho đang hoạt động, không tính Kho Trung Chuyển; chỉ phân loại mã đang bán
 * của sản phẩm đang kinh doanh (mã ngừng bán, sản phẩm ngừng hoạt động: muc NULL). Kho chưa từng nhập một mã thì không bị
 * báo hết mã đó.
 */
public final class PhanLoaiTonKho {

    public static final String HET = "het", SAP = "sap", CON = "con";

    /** Ngưỡng mặc định khi Cấu hình chưa có DEFAULT_MIN_STOCK_ALERT hoặc giá trị không đọc được. */
    public static final int NGUONG_MAC_DINH = 10;

    public static final String MA_CAU_HINH_NGUONG = "DEFAULT_MIN_STOCK_ALERT";

    private PhanLoaiTonKho() {
    }

    /** Ngưỡng mặc định từ giá trị cấu hình: nhận cả 0 (chỉ báo khi hết), thiếu hoặc âm thì dùng NGUONG_MAC_DINH. */
    public static int nguongMacDinh(Integer cauHinh) {
        return cauHinh != null && cauHinh >= 0 ? cauHinh : NGUONG_MAC_DINH;
    }

    /** Tồn tối thiểu đang áp dụng của một mã: mức của sản phẩm, để trống thì ngưỡng mặc định. */
    public static int tonToiThieu(Integer mucCuaSanPham, int nguongMacDinh) {
        return mucCuaSanPham != null ? Math.max(mucCuaSanPham, 0) : nguongMacDinh;
    }

    /** Mức của một cặp (kho, mã) đang bán — cùng phép so với cột muc của {@link #CTE}. */
    public static String muc(double coTheBan, int tonToiThieu) {
        if (coTheBan <= 0) return HET;
        if (coTheBan <= tonToiThieu) return SAP;
        return CON;
    }

    /**
     * Các CTE (không gồm chữ WITH) cap, giu, loai, muc. Tham số: :giuHang (ITrangThaiDonBanHang.DANG_GIU_HANG),
     * :nguongMacDinh.
     * <ul>
     *   <li>cap: tồn theo cặp (kho, mã) từng có lô — ton, da_dat (giữ ở lô: thanh toán chờ, nhặt cho phiếu chuyển, hàng
     *       trả chờ cất kệ), kha_dung (của lô), gia_tri.</li>
     *   <li>giu: hàng giữ cho đơn bán chưa xuất (giu_don) và phiếu chuyển chưa xuất (giu_chuyen) ở kho đó.</li>
     *   <li>loai: thêm co_the_ban = max(0, kha_dung − giu_don − giu_chuyen), nguong, tu_dat (sản phẩm có đặt mức),
     *       dang_ban.</li>
     *   <li>muc: 'het' | 'sap' | 'con', NULL khi không đang bán.</li>
     * </ul>
     */
    public static final String CTE = """
            cap AS (
                SELECT tk.kho_id, lh.bien_the_san_pham_id AS bien_the_id,
                       SUM(tk.so_luong_ton)                 AS ton,
                       SUM(COALESCE(tk.so_luong_da_dat, 0)) AS da_dat,
                       SUM(tk.so_luong_kha_dung)            AS kha_dung,
                       SUM(tk.so_luong_ton * lh.gia_von)    AS gia_tri
                FROM ton_kho_theo_lo tk
                JOIN lo_hang lh ON lh.id = tk.lo_hang_id
                JOIN kho k      ON k.id = tk.kho_id AND k.trang_thai = 1 AND k.ma_kho <> 'KHO_TRANSIT'
                GROUP BY tk.kho_id, lh.bien_the_san_pham_id
            ),
            giu AS (
                SELECT x.kho_id, x.bt_id, SUM(x.don) AS giu_don, SUM(x.chuyen) AS giu_chuyen FROM (
                    SELECT d.kho_xuat_id AS kho_id, ct.bien_the_san_pham_id AS bt_id, ct.so_luong_dat AS don, 0 AS chuyen
                    FROM chi_tiet_don_ban_hang ct
                    JOIN don_ban_hang d ON d.id = ct.don_ban_hang_id
                    WHERE d.loai_chung_tu = 'don_ban_hang' AND d.trang_thai IN (:giuHang) AND d.kho_xuat_id IS NOT NULL
                    UNION ALL
                    SELECT d.kho_xuat_id, ctpx.bien_the_san_pham_id, -ctpx.so_luong_xuat, 0
                    FROM chi_tiet_phieu_xuat_kho ctpx
                    JOIN phieu_xuat_kho px ON px.id = ctpx.phieu_xuat_kho_id AND px.trang_thai = 3
                    JOIN don_ban_hang d    ON d.id = px.don_ban_hang_id
                    WHERE ctpx.lo_hang_id IS NOT NULL
                      AND d.loai_chung_tu = 'don_ban_hang' AND d.trang_thai IN (:giuHang) AND d.kho_xuat_id IS NOT NULL
                    UNION ALL
                    SELECT p.kho_xuat_id, ct.bien_the_san_pham_id, 0,
                           GREATEST(ct.so_luong_chuyen - COALESCE((
                               SELECT SUM(c.so_luong_xuat)
                               FROM phieu_xuat_kho px
                               JOIN chi_tiet_phieu_xuat_kho c ON c.phieu_xuat_kho_id = px.id AND c.lo_hang_id IS NOT NULL
                               WHERE px.phieu_chuyen_kho_id = p.id AND px.loai_xuat = 'chuyen_kho' AND px.trang_thai = 0
                                 AND c.bien_the_san_pham_id = ct.bien_the_san_pham_id), 0), 0)
                    FROM chi_tiet_phieu_chuyen_kho ct
                    JOIN phieu_chuyen_kho p ON p.id = ct.phieu_chuyen_kho_id
                    WHERE p.trang_thai IN ('CHO_DUYET', 'DA_DUYET')
                ) x
                GROUP BY x.kho_id, x.bt_id
            ),
            loai AS (
                SELECT cap.kho_id, cap.bien_the_id, bt.san_pham_id, cap.ton, cap.da_dat, cap.kha_dung, cap.gia_tri,
                       GREATEST(COALESCE(g.giu_don, 0), 0)    AS giu_don,
                       GREATEST(COALESCE(g.giu_chuyen, 0), 0) AS giu_chuyen,
                       GREATEST(cap.kha_dung - GREATEST(COALESCE(g.giu_don, 0), 0) - GREATEST(COALESCE(g.giu_chuyen, 0), 0), 0) AS co_the_ban,
                       COALESCE(GREATEST(sp.muc_ton_toi_thieu, 0), :nguongMacDinh) AS nguong,
                       CASE WHEN sp.muc_ton_toi_thieu IS NULL THEN 0 ELSE 1 END AS tu_dat,
                       CASE WHEN bt.trang_thai = 1 AND sp.trang_thai IN (0, 1) THEN 1 ELSE 0 END AS dang_ban
                FROM cap
                JOIN bien_the_san_pham bt ON bt.id = cap.bien_the_id
                JOIN san_pham_quan_ao sp  ON sp.id = bt.san_pham_id
                LEFT JOIN giu g   ON g.kho_id = cap.kho_id AND g.bt_id = cap.bien_the_id
            ),
            muc AS (
                SELECT loai.*,
                       CASE WHEN dang_ban = 0 THEN NULL
                            WHEN co_the_ban <= 0 THEN 'het'
                            WHEN co_the_ban <= nguong THEN 'sap'
                            ELSE 'con' END AS muc
                FROM loai
            )
            """;
}
