package com.dev.backend.repository;

import com.dev.backend.entities.YeuCauMuaHang;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

@Repository
public interface YeuCauMuaHangRepository extends JpaRepository<YeuCauMuaHang, Integer>, JpaSpecificationExecutor<YeuCauMuaHang> {

    /** Id yêu cầu theo trạng thái có hạn giao trước mốc (lượt tự từ chối yêu cầu không còn kịp hạn giao). */
    @Query("select y.id from YeuCauMuaHang y where y.trangThai in :trangThais"
            + " and y.ngayGiaoDuKien is not null and y.ngayGiaoDuKien < :moc order by y.id")
    List<Integer> idTheoTrangThaiHanGiaoTruoc(@Param("trangThais") Collection<Integer> trangThais,
                                               @Param("moc") Instant moc);
}
