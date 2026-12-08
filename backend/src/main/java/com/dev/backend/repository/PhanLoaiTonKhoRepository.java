package com.dev.backend.repository;

import com.dev.backend.constant.variables.ITrangThaiDonBanHang;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Đọc mức Hết / Sắp hết / Còn hàng theo cặp (kho, mã) bằng luật chung {@link PhanLoaiTonKho}, cho các màn cần từng
 * dòng (Báo cáo tồn kho, Báo cáo sản phẩm). Các màn chỉ cần số đếm (Tổng quan, Chi tiết kho) nối thẳng CTE vào câu của
 * mình.
 */
@Repository
public class PhanLoaiTonKhoRepository {

    /** Một cặp (kho, mã) từng có lô ở kho. muc: het | sap | con, null khi mã ngừng bán / sản phẩm ngừng kinh doanh. */
    public record Cap(int khoId, int bienTheId, String muc, BigDecimal coTheBan, int tonToiThieu) {}

    static final String SQL_THEO_CAP = "WITH " + PhanLoaiTonKho.CTE + """
            SELECT kho_id, bien_the_id, muc, co_the_ban, nguong
            FROM muc
            WHERE (:khoId IS NULL OR kho_id = :khoId)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public PhanLoaiTonKhoRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Ngưỡng cho mã chưa đặt tồn tối thiểu: cấu hình DEFAULT_MIN_STOCK_ALERT (nhận cả 0), thiếu thì mặc định. */
    public int nguongMacDinh() {
        List<String> giaTri = jdbc.queryForList(
                "SELECT gia_tri FROM cau_hinh_he_thong WHERE ma_cau_hinh = :ma",
                new MapSqlParameterSource("ma", PhanLoaiTonKho.MA_CAU_HINH_NGUONG), String.class);
        Integer v = null;
        if (!giaTri.isEmpty() && giaTri.get(0) != null) {
            try {
                v = Integer.parseInt(giaTri.get(0).trim());
            } catch (NumberFormatException e) {
                v = null;
            }
        }
        return PhanLoaiTonKho.nguongMacDinh(v);
    }

    /** Các cặp (kho, mã) của một kho (khoId null: mọi kho bán), khóa theo {@link #khoa(int, int)}. */
    public Map<Long, Cap> theoCap(Integer khoId, int nguongMacDinh) {
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("khoId", khoId, Types.INTEGER)
                .addValue("giuHang", ITrangThaiDonBanHang.DANG_GIU_HANG)
                .addValue("nguongMacDinh", nguongMacDinh);
        Map<Long, Cap> kq = new HashMap<>();
        jdbc.query(SQL_THEO_CAP, p, rs -> {
            BigDecimal coTheBan = rs.getBigDecimal("co_the_ban");
            Cap c = new Cap(rs.getInt("kho_id"), rs.getInt("bien_the_id"), rs.getString("muc"),
                    coTheBan == null ? BigDecimal.ZERO : coTheBan, rs.getInt("nguong"));
            kq.put(khoa(c.khoId(), c.bienTheId()), c);
        });
        return kq;
    }

    public static long khoa(int khoId, int bienTheId) {
        return ((long) khoId << 32) | (bienTheId & 0xffffffffL);
    }
}
