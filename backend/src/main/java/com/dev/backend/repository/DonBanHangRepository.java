package com.dev.backend.repository;

import com.dev.backend.entities.DonBanHang;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface DonBanHangRepository
        extends JpaRepository<DonBanHang, Integer>,
        JpaSpecificationExecutor<DonBanHang> {

    /**
     * Nạp sẵn các quan hệ To-One (khách hàng, kênh bán, kho xuất) trong 1 câu SQL JOIN duy nhất,
     * bảo toàn tính phân trang ở tầng CSDL (tránh cạm bẫy HHH000104 In-Memory Pagination).
     */
    @Override
    @EntityGraph(attributePaths = {"khachHang", "kenhBanHang", "khoXuat"})
    Page<DonBanHang> findAll(Specification<DonBanHang> spec, Pageable pageable);

    @Query("""
        select function('date', d.ngayDatHang), sum(d.tongCong)
        from DonBanHang d
        where d.ngayDatHang >= :fromDate
          and d.loaiChungTu = 'don_ban_hang'
          and d.trangThai != 4
        group by function('date', d.ngayDatHang)
        order by function('date', d.ngayDatHang)
    """)
    List<Object[]> revenueFromDate(@Param("fromDate") Instant fromDate);

    @Query("""
        select count(d)
        from DonBanHang d
        where function('date', d.ngayDatHang) = current_date
          and d.loaiChungTu = 'don_ban_hang'
    """)
    Long countOrdersToday();

    @Query("""
        select coalesce(sum(d.tongCong), 0)
        from DonBanHang d
        where function('date', d.ngayDatHang) = current_date
          and d.loaiChungTu = 'don_ban_hang'
          and d.trangThai != 4
    """)
    Long sumRevenueToday();
    @Query("""
        select count(d)
        from DonBanHang d
        where d.trangThai in (1, 2, 7, 8)
          and d.loaiChungTu = 'don_ban_hang'
    """)
    Long countPendingSaleOrders(); // đơn đang xử lý ở kho: chờ nhặt, xuất một phần, chờ đóng gói, chờ xuất kho

    @Query("""
        select count(d)
        from DonBanHang d
        where d.trangThai = 0
          and d.loaiChungTu = 'don_ban_hang'
    """)
    Long countOrdersChoXuLy();

    /** [ngayDatHang, trangThai, tongCong] của đơn bán thuộc kênh, nhận trong [tu, den) — màn Tổng quan kênh */
    @Query("""
        select d.ngayDatHang, d.trangThai, d.tongCong
        from DonBanHang d
        where d.kenhBanHang.id = :kenhId
          and d.loaiChungTu = 'don_ban_hang'
          and d.ngayDatHang >= :tu
          and d.ngayDatHang < :den
    """)
    List<Object[]> layDonKenhTrongKhoang(@Param("kenhId") Integer kenhId, @Param("tu") Instant tu, @Param("den") Instant den);

    /** [trangThai, số đơn] của đơn bán thuộc kênh (mọi thời điểm) — mục Việc cần xử lý */
    @Query("""
        select d.trangThai, count(d)
        from DonBanHang d
        where d.kenhBanHang.id = :kenhId
          and d.loaiChungTu = 'don_ban_hang'
        group by d.trangThai
    """)
    List<Object[]> demDonKenhTheoTrangThai(@Param("kenhId") Integer kenhId);
    /** Số đuôi lớn nhất của các số dạng `tienTo + chữ số` (bỏ qua số có hậu tố như "-1"); null khi chưa có. */
    @Query(value = """
        SELECT MAX(CAST(SUBSTRING(so_don_hang, CHAR_LENGTH(:tienTo) + 1) AS UNSIGNED))
        FROM don_ban_hang
        WHERE so_don_hang LIKE CONCAT(:tienTo, '%')
          AND SUBSTRING(so_don_hang, CHAR_LENGTH(:tienTo) + 1) REGEXP '^[0-9]+$'
    """, nativeQuery = true)
    Number soDuoiLonNhat(@Param("tienTo") String tienTo);

    // Dùng để tìm kiếm khôi phục chứng từ khi Hủy đơn
    java.util.Optional<DonBanHang> findBySoDonHang(String soDonHang);

    /** Đơn theo số đơn, không lỗi khi lỡ trùng số (cột không ràng buộc duy nhất): lấy đơn mới nhất. */
    java.util.Optional<DonBanHang> findFirstBySoDonHangOrderByIdDesc(String soDonHang);
    java.util.Optional<DonBanHang> findByMaDonHangKenh(String maDonHangKenh);

    /** Đơn của kênh theo mã đơn trên sàn (id đơn Shopify là duy nhất trên toàn Shopify). */
    java.util.Optional<DonBanHang> findByKenhBanHangIdAndMaDonHangKenh(Integer kenhBanHangId, String maDonHangKenh);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DonBanHang d where d.kenhBanHang.id=:kenhId and d.maDonHangKenh=:orderId")
    java.util.Optional<DonBanHang> khoaDonShopify(@Param("kenhId") Integer kenhId, @Param("orderId") String orderId);

    List<DonBanHang> findByKhoXuat_IdAndTrangThaiAndDanhSachNhatHangIsNull(Integer khoId, Integer trangThai);

    List<DonBanHang> findByKenhBanHangIdAndTrangThaiAndDanhSachNhatHangIsNull(Integer kenhBanHangId, Integer trangThai);

    List<DonBanHang> findByIdInAndKhoXuat_Id(List<Integer> ids, Integer khoId);
    List<DonBanHang> findByKhachHangIdOrderByNgayDatHangDesc(Integer khachHangId);
    List<DonBanHang> findByDanhSachNhatHang_Id(Integer danhSachNhatHangId);

    /**
     * Số đơn tạo được phiếu nhặt ở kho (thông báo "N đơn chờ xuất"): điều kiện màn Đơn chờ xuất
     * (NhatHangServiceImpl.getDonChoXuat), bỏ đơn khách đã yêu cầu hủy trên sàn (tạo phiếu nhặt bị từ chối; quản lý kho đã
     * được báo riêng), để số không kẹt mãi ở đơn không nhặt được.
     */
    @Query("""
            SELECT COUNT(d) FROM DonBanHang d
            WHERE d.loaiChungTu = 'don_ban_hang' AND d.trangThai IN (1, 2) AND d.danhSachNhatHang IS NULL
              AND d.khoXuat.id = :khoId AND (d.ghiChu IS NULL OR d.ghiChu NOT LIKE '%[KHÁCH YÊU CẦU HỦY]%')
            """)
    long demDonChoXuat(@Param("khoId") Integer khoId);

    /** Số đơn của một kênh bán còn ở Nháp, chờ gửi sang kho (thông báo "N đơn Shopify chờ gửi sang kho"). */
    @Query("SELECT COUNT(d) FROM DonBanHang d WHERE d.loaiChungTu = 'don_ban_hang' AND d.trangThai = 0 AND d.kenhBanHang.id = :kenhId")
    long demDonSanChoGuiKho(@Param("kenhId") Integer kenhId);

    @Query("""
        SELECT COUNT(d)
        FROM DonBanHang d
        WHERE d.kenhBanHang.id = :kenhId
          AND d.ghiChu LIKE %:tag%
          AND d.trangThai IN :trangThais
    """)
    long countByKenhIdAndGhiChuTagAndTrangThaiIn(
            @Param("kenhId") Integer kenhId,
            @Param("tag") String tag,
            @Param("trangThais") List<Integer> trangThais);

    /** Lấy danh sách đơn kênh đang ở trạng thái mở (chờ nhặt, đã xuất chưa hoàn thành, chờ đóng gói/xuất) để đối soát bổ sung ngoài cửa sổ quét. */
    @Query("""
        SELECT d FROM DonBanHang d
        WHERE d.kenhBanHang.id = :kenhId
          AND d.loaiChungTu = 'don_ban_hang'
          AND d.maDonHangKenh IS NOT NULL
          AND d.trangThai IN :trangThais
          AND d.ngayDatHang >= :tuNgay
        ORDER BY d.ngayCapNhat ASC
    """)
    List<DonBanHang> findOpenChannelOrders(
            @Param("kenhId") Integer kenhId,
            @Param("trangThais") List<Integer> trangThais,
            @Param("tuNgay") Instant tuNgay,
            Pageable pageable);

    /** Lấy các đơn kênh gần đây (mới nhất trước) để đối soát tài chính thực nhận hoặc chuẩn hóa đơn hủy về 0đ. */
    @Query("""
        SELECT d FROM DonBanHang d
        WHERE d.kenhBanHang.id = :kenhId
          AND d.loaiChungTu = 'don_ban_hang'
          AND d.maDonHangKenh IS NOT NULL
          AND d.ngayDatHang >= :tuNgay
        ORDER BY d.ngayDatHang DESC
    """)
    List<DonBanHang> findRecentChannelOrdersForFinance(
            @Param("kenhId") Integer kenhId,
            @Param("tuNgay") Instant tuNgay,
            Pageable pageable);
}
