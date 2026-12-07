package com.dev.backend.repository;

import com.dev.backend.entities.CanhBao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

@Repository
public interface CanhBaoRepository extends JpaRepository<CanhBao, Integer>, JpaSpecificationExecutor<CanhBao> {
    List<CanhBao> findByKhoIdAndLoaiCanhBaoAndTrangThai(Integer khoId, String loaiCanhBao, Integer trangThai);

    /**
     * Đánh dấu lệnh hoàn kệ đã cất kệ (trang_thai 0 → 1) trong một câu, chỉ khi lệnh còn chờ. Trả số dòng đổi: 0 = lệnh đã
     * được xác nhận (lần bấm thứ hai, hoặc hai người bấm cùng lúc: bên sau chờ khóa dòng rồi không còn khớp điều kiện).
     * Không qua save(): cột trang_thai map @Generated(INSERT) nên Hibernate không ghi cột này khi UPDATE.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE canh_bao SET trang_thai = 1, ngay_xu_ly = :ngay, nguoi_xu_ly_id = :nguoiId "
            + "WHERE id = :id AND loai_canh_bao = 'HOAN_KE_CHO_CAT' AND trang_thai = 0", nativeQuery = true)
    int danhDauDaCatKe(@Param("id") Integer id, @Param("ngay") Instant ngay, @Param("nguoiId") Integer nguoiId);

    /**
     * Hàng chờ hoàn kệ theo lô ở kho: [lo_hang_id, tổng số còn chờ] của các lệnh còn chờ có ghi lô. Phần này đã ra khỏi
     * sổ kệ (là một phần của hàng chưa có kệ) và đang được giữ ở so_luong_da_dat tới khi xếp lên kệ. Đọc có khóa (FOR
     * SHARE): gọi sau khi đã khóa dòng tồn lô, thấy cả lệnh giao dịch khác vừa ghi xong thay vì ảnh chụp đầu giao dịch.
     */
    @Query(value = "SELECT lo_hang_id, SUM(so_luong_hien_tai) FROM canh_bao "
            + "WHERE kho_id = :kho AND loai_canh_bao = 'HOAN_KE_CHO_CAT' AND trang_thai = 0 AND lo_hang_id IN (:lo) "
            + "GROUP BY lo_hang_id FOR SHARE", nativeQuery = true)
    List<Object[]> sumChoHoanKeTheoLo(@Param("kho") Integer khoId, @Param("lo") Collection<Integer> loIds);

    /**
     * Lệnh hoàn kệ còn chờ của một lô ở kho, cũ trước, khóa dòng: [id, so_luong_hien_tai, nguong_canh_bao] (nguồn của
     * lệnh: id phiếu nhặt, hoặc −id phiếu nhập khách trả).
     */
    @Query(value = "SELECT id, so_luong_hien_tai, nguong_canh_bao FROM canh_bao "
            + "WHERE kho_id = :kho AND lo_hang_id = :lo AND loai_canh_bao = 'HOAN_KE_CHO_CAT' AND trang_thai = 0 "
            + "ORDER BY id FOR UPDATE", nativeQuery = true)
    List<Object[]> khoaChoHoanKeCuaLo(@Param("kho") Integer khoId, @Param("lo") Integer loId);

    /**
     * Lệnh giữ hàng của một phiếu nhập khách trả, mọi trạng thái, cũ trước. {@code nguon}: −id phiếu nhập
     * (HoanKeService.nguonPhieuNhap).
     */
    @Query(value = "SELECT * FROM canh_bao WHERE loai_canh_bao = 'HOAN_KE_CHO_CAT' AND nguong_canh_bao = :nguon "
            + "ORDER BY id", nativeQuery = true)
    List<CanhBao> lenhCuaPhieuNhap(@Param("nguon") BigDecimal nguon);

    /** Lệnh hoàn kệ mới xếp được một phần: còn chờ {@code con} sản phẩm. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE canh_bao SET so_luong_hien_tai = :con "
            + "WHERE id = :id AND loai_canh_bao = 'HOAN_KE_CHO_CAT' AND trang_thai = 0", nativeQuery = true)
    int datSoChoHoanKe(@Param("id") Integer id, @Param("con") BigDecimal con);
}