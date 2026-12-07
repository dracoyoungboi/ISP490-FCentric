package com.dev.backend.repository;

import com.dev.backend.entities.TrangThaiDongBoSanPham;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Repository quản lý bảng trạng thái đồng bộ sản phẩm/SKU theo từng kênh bán:
 * lưu productId/skuId trên sàn, số lượng đã đẩy (phục vụ Delta Sync), trạng thái
 * thành công/thất bại và mốc thời gian lỗi gần nhất (phục vụ backoff 60 phút).
 */
@Repository
public interface TrangThaiDongBoSanPhamRepository extends JpaRepository<TrangThaiDongBoSanPham, Integer>, JpaSpecificationExecutor<TrangThaiDongBoSanPham> {

    Optional<TrangThaiDongBoSanPham> findByKenhBanHangIdAndBienTheSanPhamId(Integer kenhBanId, Integer bienTheSanPhamId);

    /** Biến thể đã được ghép với một dòng khác (khác id) của cùng kênh hay chưa */
    boolean existsByKenhBanHangIdAndBienTheSanPhamIdAndIdNot(Integer kenhBanId, Integer bienTheSanPhamId, Integer id);

    Optional<TrangThaiDongBoSanPham> findByKenhBanHangIdAndMaSanPhamKenh(Integer kenhBanId, String maSanPhamKenh);

    List<TrangThaiDongBoSanPham> findByKenhBanHangId(Integer kenhBanId);

    List<TrangThaiDongBoSanPham> findByBienTheSanPhamId(Integer bienTheSanPhamId);

    long countByKenhBanHangId(Integer kenhBanId);

    long countByKenhBanHangIdAndTrangThaiDongBo(Integer kenhBanId, String trangThaiDongBo);

    @Query("""
        SELECT t FROM TrangThaiDongBoSanPham t
        JOIN FETCH t.bienTheSanPham bt
        JOIN FETCH bt.sanPham sp
        WHERE t.kenhBanHang.id = :kenhBanId
        AND (:trangThai IS NULL
             OR (:trangThai = 'da_lien_ket' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'thanh_cong')
             OR (:trangThai = 'chua_lien_ket' AND (t.choPhepDongBo = false OR t.trangThaiDongBo = 'chua_dong_bo' OR t.trangThaiDongBo = 'ngung_dong_bo'))
             OR (:trangThai = 'loi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'that_bai')
             OR (:trangThai = 'co_thay_doi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true)
                 AND (t.trangThaiDongBo IS NULL OR (t.trangThaiDongBo <> 'chua_dong_bo' AND t.trangThaiDongBo <> 'ngung_dong_bo'))
                 AND (t.infoDirty = true OR t.priceDirty = true OR t.imageDirty = true
                      OR (t.giaBanSan IS NOT NULL AND bt.giaBan IS NOT NULL AND t.giaBanSan <> bt.giaBan)))
             OR t.trangThaiDongBo = :trangThai)
        AND (:search IS NULL OR LOWER(bt.maSku) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(sp.tenSanPham) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(t.maSanPhamKenh) LIKE LOWER(CONCAT('%', :search, '%')))
    """)
    Page<TrangThaiDongBoSanPham> filterByKenh(
            @Param("kenhBanId") Integer kenhBanId,
            @Param("trangThai") String trangThai,
            @Param("search") String search,
            Pageable pageable
    );

    /**
     * Trang id sản phẩm có ít nhất một liên kết khớp bộ lọc (cùng điều kiện với {@link #filterByKenh}),
     * sản phẩm có liên kết mới nhất lên trước. Thứ tự đã cố định ở đây: truyền Pageable không sắp xếp.
     */
    @Query(value = """
        SELECT sp.id FROM TrangThaiDongBoSanPham t
        JOIN t.bienTheSanPham bt
        JOIN bt.sanPham sp
        WHERE t.kenhBanHang.id = :kenhBanId
        AND (:trangThai IS NULL
             OR (:trangThai = 'da_lien_ket' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'thanh_cong')
             OR (:trangThai = 'chua_lien_ket' AND (t.choPhepDongBo = false OR t.trangThaiDongBo = 'chua_dong_bo' OR t.trangThaiDongBo = 'ngung_dong_bo'))
             OR (:trangThai = 'loi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'that_bai')
             OR (:trangThai = 'co_thay_doi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true)
                 AND (t.trangThaiDongBo IS NULL OR (t.trangThaiDongBo <> 'chua_dong_bo' AND t.trangThaiDongBo <> 'ngung_dong_bo'))
                 AND (t.infoDirty = true OR t.priceDirty = true OR t.imageDirty = true
                      OR (t.giaBanSan IS NOT NULL AND bt.giaBan IS NOT NULL AND t.giaBanSan <> bt.giaBan)))
             OR t.trangThaiDongBo = :trangThai)
        AND (:search IS NULL OR LOWER(bt.maSku) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(sp.tenSanPham) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(t.maSanPhamKenh) LIKE LOWER(CONCAT('%', :search, '%')))
        GROUP BY sp.id
        ORDER BY MAX(t.id) DESC, sp.id DESC
    """, countQuery = """
        SELECT COUNT(DISTINCT sp.id) FROM TrangThaiDongBoSanPham t
        JOIN t.bienTheSanPham bt
        JOIN bt.sanPham sp
        WHERE t.kenhBanHang.id = :kenhBanId
        AND (:trangThai IS NULL
             OR (:trangThai = 'da_lien_ket' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'thanh_cong')
             OR (:trangThai = 'chua_lien_ket' AND (t.choPhepDongBo = false OR t.trangThaiDongBo = 'chua_dong_bo' OR t.trangThaiDongBo = 'ngung_dong_bo'))
             OR (:trangThai = 'loi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'that_bai')
             OR (:trangThai = 'co_thay_doi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true)
                 AND (t.trangThaiDongBo IS NULL OR (t.trangThaiDongBo <> 'chua_dong_bo' AND t.trangThaiDongBo <> 'ngung_dong_bo'))
                 AND (t.infoDirty = true OR t.priceDirty = true OR t.imageDirty = true
                      OR (t.giaBanSan IS NOT NULL AND bt.giaBan IS NOT NULL AND t.giaBanSan <> bt.giaBan)))
             OR t.trangThaiDongBo = :trangThai)
        AND (:search IS NULL OR LOWER(bt.maSku) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(sp.tenSanPham) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(t.maSanPhamKenh) LIKE LOWER(CONCAT('%', :search, '%')))
    """)
    Page<Integer> pageSanPhamIdTheoKenh(
            @Param("kenhBanId") Integer kenhBanId,
            @Param("trangThai") String trangThai,
            @Param("search") String search,
            Pageable pageable
    );

    /**
     * Tổng số liên kết (SKU) khớp bộ lọc trên mọi trang, cùng điều kiện với {@link #pageSanPhamIdTheoKenh}.
     * Chân bảng màn Sản phẩm theo sàn ghi "N sản phẩm · M SKU", kể cả khi đang tìm kiếm.
     */
    @Query("""
        SELECT COUNT(t.id) FROM TrangThaiDongBoSanPham t
        JOIN t.bienTheSanPham bt
        JOIN bt.sanPham sp
        WHERE t.kenhBanHang.id = :kenhBanId
        AND (:trangThai IS NULL
             OR (:trangThai = 'da_lien_ket' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'thanh_cong')
             OR (:trangThai = 'chua_lien_ket' AND (t.choPhepDongBo = false OR t.trangThaiDongBo = 'chua_dong_bo' OR t.trangThaiDongBo = 'ngung_dong_bo'))
             OR (:trangThai = 'loi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'that_bai')
             OR (:trangThai = 'co_thay_doi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true)
                 AND (t.trangThaiDongBo IS NULL OR (t.trangThaiDongBo <> 'chua_dong_bo' AND t.trangThaiDongBo <> 'ngung_dong_bo'))
                 AND (t.infoDirty = true OR t.priceDirty = true OR t.imageDirty = true
                      OR (t.giaBanSan IS NOT NULL AND bt.giaBan IS NOT NULL AND t.giaBanSan <> bt.giaBan)))
             OR t.trangThaiDongBo = :trangThai)
        AND (:search IS NULL OR LOWER(bt.maSku) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(sp.tenSanPham) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(t.maSanPhamKenh) LIKE LOWER(CONCAT('%', :search, '%')))
    """)
    long demLienKetKhopLoc(
            @Param("kenhBanId") Integer kenhBanId,
            @Param("trangThai") String trangThai,
            @Param("search") String search
    );

    /**
     * Mọi liên kết khớp bộ lọc của các sản phẩm đã chọn (một trang của {@link #pageSanPhamIdTheoKenh}),
     * nạp sẵn màu, kích cỡ, chất liệu để dựng tên phân loại không cần truy vấn thêm.
     * Trong mỗi sản phẩm xếp theo màu, chất liệu, thứ tự kích cỡ (như các màn tồn kho).
     */
    @Query("""
        SELECT t FROM TrangThaiDongBoSanPham t
        JOIN FETCH t.bienTheSanPham bt
        JOIN FETCH bt.sanPham sp
        JOIN FETCH bt.mauSac ms
        JOIN FETCH bt.size s
        JOIN FETCH bt.chatLieu cl
        WHERE t.kenhBanHang.id = :kenhBanId
        AND sp.id IN :sanPhamIds
        AND (:trangThai IS NULL
             OR (:trangThai = 'da_lien_ket' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'thanh_cong')
             OR (:trangThai = 'chua_lien_ket' AND (t.choPhepDongBo = false OR t.trangThaiDongBo = 'chua_dong_bo' OR t.trangThaiDongBo = 'ngung_dong_bo'))
             OR (:trangThai = 'loi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true) AND t.trangThaiDongBo = 'that_bai')
             OR (:trangThai = 'co_thay_doi' AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true)
                 AND (t.trangThaiDongBo IS NULL OR (t.trangThaiDongBo <> 'chua_dong_bo' AND t.trangThaiDongBo <> 'ngung_dong_bo'))
                 AND (t.infoDirty = true OR t.priceDirty = true OR t.imageDirty = true
                      OR (t.giaBanSan IS NOT NULL AND bt.giaBan IS NOT NULL AND t.giaBanSan <> bt.giaBan)))
             OR t.trangThaiDongBo = :trangThai)
        AND (:search IS NULL OR LOWER(bt.maSku) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(sp.tenSanPham) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(t.maSanPhamKenh) LIKE LOWER(CONCAT('%', :search, '%')))
        ORDER BY ms.tenMau, ms.id, cl.tenChatLieu, cl.id, s.thuTuSapXep, s.id, bt.id
    """)
    List<TrangThaiDongBoSanPham> findTheoKenhVaSanPham(
            @Param("kenhBanId") Integer kenhBanId,
            @Param("sanPhamIds") Collection<Integer> sanPhamIds,
            @Param("trangThai") String trangThai,
            @Param("search") String search
    );

    /**
     * Kênh vừa kết nối sang cửa hàng khác: xóa dữ liệu của cửa hàng cũ trên mọi dòng liên kết (mã trên sàn, số đã đẩy,
     * giờ đẩy cuối). Đẩy tồn ghép theo mã SKU nên giữ được dòng; dòng đang ngừng vẫn ngừng.
     * Gán lại ngay_dong_bo_cuoi bằng chính nó: cột có ON UPDATE CURRENT_TIMESTAMP, không gán thì MySQL đặt "bây giờ".
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE TrangThaiDongBoSanPham t SET t.maSanPhamKenh = NULL, t.soLuongDaDay = NULL, t.ngayDayTonCuoi = NULL,
               t.ngayDongBoCuoi = t.ngayDongBoCuoi
        WHERE t.kenhBanHang.id = :kenhBanId
    """)
    int xoaDuLieuCuaHangCu(@Param("kenhBanId") Integer kenhBanId);

    /** Dòng chưa ngừng đồng bộ của kênh chuyển sang lỗi kèm lý do (vd. "Chưa ghép với cửa hàng mới"). */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE TrangThaiDongBoSanPham t SET t.trangThaiDongBo = 'that_bai', t.chiTietLoi = :lyDo,
               t.ngayDongBoCuoi = t.ngayDongBoCuoi
        WHERE t.kenhBanHang.id = :kenhBanId AND t.trangThaiDongBo <> 'chua_dong_bo'
    """)
    int danhDauChuaGhep(@Param("kenhBanId") Integer kenhBanId, @Param("lyDo") String lyDo);

    /** [id sản phẩm, số liên kết với kênh] của các sản phẩm đã chọn, không theo bộ lọc. */
    @Query("""
        SELECT bt.sanPham.id, COUNT(t.id) FROM TrangThaiDongBoSanPham t
        JOIN t.bienTheSanPham bt
        WHERE t.kenhBanHang.id = :kenhBanId
        AND bt.sanPham.id IN :sanPhamIds
        GROUP BY bt.sanPham.id
    """)
    List<Object[]> demLienKetTheoSanPham(
            @Param("kenhBanId") Integer kenhBanId,
            @Param("sanPhamIds") Collection<Integer> sanPhamIds
    );

    /** Lấy toàn bộ liên kết của 1 sản phẩm kèm kênh, biến thể và thuộc tính để đánh dấu dirty / tự động đẩy ngầm. */
    @Query("""
        SELECT t FROM TrangThaiDongBoSanPham t
        JOIN FETCH t.kenhBanHang k
        JOIN FETCH t.bienTheSanPham bt
        JOIN FETCH bt.sanPham sp
        LEFT JOIN FETCH bt.mauSac
        LEFT JOIN FETCH bt.size
        LEFT JOIN FETCH bt.chatLieu
        WHERE sp.id = :sanPhamId
    """)
    List<TrangThaiDongBoSanPham> findBySanPhamIdWithDetails(@Param("sanPhamId") Integer sanPhamId);

    /** Lấy danh sách ID sản phẩm còn ít nhất 1 liên kết đang bật đồng bộ có cờ thay đổi chưa đẩy lên kênh. */
    @Query("""
        SELECT DISTINCT sp.id FROM TrangThaiDongBoSanPham t
        JOIN t.bienTheSanPham bt
        JOIN bt.sanPham sp
        WHERE t.kenhBanHang.id = :kenhBanId
        AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true)
        AND (t.trangThaiDongBo IS NULL OR (t.trangThaiDongBo <> 'chua_dong_bo' AND t.trangThaiDongBo <> 'ngung_dong_bo'))
        AND (t.infoDirty = true OR t.priceDirty = true OR t.imageDirty = true)
        ORDER BY sp.id ASC
    """)
    List<Integer> findDirtySanPhamIdsByKenhId(@Param("kenhBanId") Integer kenhBanId);

    /** Nạp đủ mọi liên kết theo danh sách ID thuộc đúng kênh bán (chống IDOR) kèm thông tin sản phẩm/biến thể. */
    @Query("""
        SELECT t FROM TrangThaiDongBoSanPham t
        JOIN FETCH t.kenhBanHang k
        JOIN FETCH t.bienTheSanPham bt
        JOIN FETCH bt.sanPham sp
        LEFT JOIN FETCH bt.mauSac
        LEFT JOIN FETCH bt.size
        LEFT JOIN FETCH bt.chatLieu
        WHERE k.id = :kenhBanId
        AND t.id IN :ids
        ORDER BY sp.id ASC, bt.id ASC
    """)
    List<TrangThaiDongBoSanPham> findByIdInAndKenhBanHangIdWithDetails(
            @Param("ids") Collection<Integer> ids,
            @Param("kenhBanId") Integer kenhBanId);

    /** Đếm số SKU đang bật đồng bộ có cờ dirty (thông tin/giá/ảnh) hoặc đang lệch giá bán so với sàn. */
    @Query("""
        SELECT COUNT(t.id) FROM TrangThaiDongBoSanPham t
        JOIN t.bienTheSanPham bt
        WHERE t.kenhBanHang.id = :kenhBanId
        AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true)
        AND (t.trangThaiDongBo IS NULL OR (t.trangThaiDongBo <> 'chua_dong_bo' AND t.trangThaiDongBo <> 'ngung_dong_bo'))
        AND (t.infoDirty = true OR t.priceDirty = true OR t.imageDirty = true
             OR (t.giaBanSan IS NOT NULL AND bt.giaBan IS NOT NULL AND t.giaBanSan <> bt.giaBan))
    """)
    long countCoThayDoiByKenhId(@Param("kenhBanId") Integer kenhBanId);

    /** Nạp đủ mọi liên kết đang bật đồng bộ (gồm cả SKU anh em không dirty) của nhóm sản phẩm theo kênh. */
    @Query("""
        SELECT t FROM TrangThaiDongBoSanPham t
        JOIN FETCH t.kenhBanHang k
        JOIN FETCH t.bienTheSanPham bt
        JOIN FETCH bt.sanPham sp
        LEFT JOIN FETCH bt.mauSac
        LEFT JOIN FETCH bt.size
        LEFT JOIN FETCH bt.chatLieu
        WHERE t.kenhBanHang.id = :kenhBanId
        AND sp.id IN :sanPhamIds
        AND (t.choPhepDongBo IS NULL OR t.choPhepDongBo = true)
        AND (t.trangThaiDongBo IS NULL OR (t.trangThaiDongBo <> 'chua_dong_bo' AND t.trangThaiDongBo <> 'ngung_dong_bo'))
        ORDER BY sp.id ASC, bt.id ASC
    """)
    List<TrangThaiDongBoSanPham> findActiveByKenhIdAndSanPhamIdsWithDetails(
            @Param("kenhBanId") Integer kenhBanId,
            @Param("sanPhamIds") Collection<Integer> sanPhamIds);
}

