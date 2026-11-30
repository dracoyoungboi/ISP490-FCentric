package com.dev.backend.repository;

import com.dev.backend.entities.TonKhoViTri;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TonKhoViTriRepository extends JpaRepository<TonKhoViTri, Integer> {
    Optional<TonKhoViTri> findByViTriKho_IdAndLoHang_Id(Integer viTriKhoId, Integer loHangId);

    List<TonKhoViTri> findByViTriKho_Id(Integer viTriKhoId);

    @Query("SELECT t FROM TonKhoViTri t JOIN FETCH t.loHang JOIN FETCH t.bienTheSanPham WHERE t.viTriKho.id = :viTriKhoId AND t.soLuong > 0")
    List<TonKhoViTri> findActiveLotsByViTriId(@Param("viTriKhoId") Integer viTriKhoId);

    @Query("SELECT COALESCE(SUM(t.soLuong), 0) FROM TonKhoViTri t WHERE t.viTriKho.id = :viTriKhoId")
    Integer sumDangChuaByViTriId(@Param("viTriKhoId") Integer viTriKhoId);

    /** Số đang chứa của kệ, dòng sổ âm (dữ liệu lệch) tính là 0 — không làm phồng sức chứa còn trống (chuyển kệ). */
    @Query("SELECT COALESCE(SUM(CASE WHEN t.soLuong > 0 THEN t.soLuong ELSE 0 END), 0) FROM TonKhoViTri t WHERE t.viTriKho.id = :viTriKhoId")
    Integer dangChuaDuong(@Param("viTriKhoId") Integer viTriKhoId);

    /** Như {@link #dangChuaDuong} cho mọi kệ của kho (theo vi_tri_kho.kho_id, kể cả kệ chưa gắn khu vực): [viTriId, số]. */
    @Query("SELECT t.viTriKho.id, COALESCE(SUM(CASE WHEN t.soLuong > 0 THEN t.soLuong ELSE 0 END), 0) FROM TonKhoViTri t "
            + "WHERE t.viTriKho.kho.id = :khoId GROUP BY t.viTriKho.id")
    List<Object[]> dangChuaDuongTheoKho(@Param("khoId") Integer khoId);

    @Query("SELECT t.viTriKho.id, COALESCE(SUM(t.soLuong), 0) FROM TonKhoViTri t WHERE t.viTriKho.khuVucKho.kho.id = :khoId GROUP BY t.viTriKho.id")
    List<Object[]> sumDangChuaByKhoIdGroupByViTriId(@Param("khoId") Integer khoId);

    /**
     * Khóa (FOR UPDATE) các dòng sổ kệ của một lô ở các kệ thuộc một kho, kệ tăng dần. Sổ kệ trừ / cộng / xếp kệ và kiểm
     * kê chốt số dùng cùng thứ tự.
     */
    default List<TonKhoViTri> khoaTheoKhoVaLo(Integer khoId, Integer loHangId) {
        List<Integer> ids = idsTheoKhoVaLo(khoId, loHangId);
        return ids.isEmpty() ? List.of() : khoaTheoIds(ids);
    }

    /** Hai bước như TonKhoTheoLoRepository: lấy id (không khóa, có JOIN kệ) rồi khóa theo PK, không khóa dòng kệ. */
    @Query("SELECT t.id FROM TonKhoViTri t WHERE t.loHang.id = :loHangId AND t.viTriKho.kho.id = :khoId ORDER BY t.id")
    List<Integer> idsTheoKhoVaLo(@Param("khoId") Integer khoId, @Param("loHangId") Integer loHangId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TonKhoViTri t WHERE t.id IN :ids ORDER BY t.id")
    List<TonKhoViTri> khoaTheoIds(@Param("ids") java.util.Collection<Integer> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TonKhoViTri t WHERE t.viTriKho.id = :viTriKhoId AND t.loHang.id = :loHangId")
    Optional<TonKhoViTri> khoaTheoKeVaLo(@Param("viTriKhoId") Integer viTriKhoId, @Param("loHangId") Integer loHangId);

    /** Tổng số trên kệ của các lô ở một kho: [loHangId, tổng]. */
    @Query("SELECT t.loHang.id, COALESCE(SUM(t.soLuong), 0) FROM TonKhoViTri t "
            + "WHERE t.viTriKho.kho.id = :khoId AND t.loHang.id IN :loHangIds GROUP BY t.loHang.id")
    List<Object[]> tongTrenKeTheoLo(@Param("khoId") Integer khoId, @Param("loHangIds") java.util.Collection<Integer> loHangIds);

    /**
     * Các kệ đang chứa những lô này ở một kho (chỉ dòng dương, như màn Hàng chưa có kệ):
     * [loHangId, viTriKhoId, maViTri, soLuong], theo mã kệ.
     */
    @Query("SELECT t.loHang.id, v.id, v.maViTri, t.soLuong FROM TonKhoViTri t JOIN t.viTriKho v "
            + "WHERE v.kho.id = :khoId AND t.loHang.id IN :loHangIds AND t.soLuong > 0 ORDER BY v.maViTri, v.id")
    List<Object[]> keCuaLoTheoKho(@Param("khoId") Integer khoId, @Param("loHangIds") java.util.Collection<Integer> loHangIds);

    /**
     * Các kệ đang chứa những mã hàng này ở một kho, cộng mọi lô (chỉ dòng dương): [bienTheSanPhamId, maViTri, soLuong],
     * theo mã kệ. Lệnh hoàn kệ cũ chỉ ghi mã hàng: màn Hàng chưa có kệ chỉ chỗ cất về.
     */
    @Query("SELECT t.bienTheSanPham.id, v.maViTri, SUM(t.soLuong) FROM TonKhoViTri t JOIN t.viTriKho v "
            + "WHERE v.kho.id = :khoId AND t.bienTheSanPham.id IN :bienTheIds AND t.soLuong > 0 "
            + "GROUP BY t.bienTheSanPham.id, v.id, v.maViTri ORDER BY v.maViTri, v.id")
    List<Object[]> keCuaBienTheTheoKho(@Param("khoId") Integer khoId, @Param("bienTheIds") java.util.Collection<Integer> bienTheIds);

    /** Kệ còn dòng tồn dương (kiểm thêm khi tổng tồn kệ về 0 vì có dòng âm bù). */
    boolean existsByViTriKho_IdAndSoLuongGreaterThan(Integer viTriKhoId, Integer soLuong);

    /** Xóa các dòng tồn không dương còn lại của một kệ trước khi xóa kệ (bảng không có khóa ngoại tới kệ). */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM TonKhoViTri t WHERE t.viTriKho.id = :viTriKhoId AND t.soLuong <= 0")
    int xoaDongSoKhongTheoViTri(@Param("viTriKhoId") Integer viTriKhoId);
}

