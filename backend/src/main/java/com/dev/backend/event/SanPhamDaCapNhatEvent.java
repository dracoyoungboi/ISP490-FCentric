package com.dev.backend.event;

import lombok.Getter;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Sự kiện phát ra khi thông tin, giá bán, hình ảnh hoặc trạng thái kinh doanh của sản phẩm gốc
 * thay đổi trên FCentric, phục vụ đánh dấu {@code dirty} trước khi commit và đẩy ngầm sau commit.
 */
@Getter
public class SanPhamDaCapNhatEvent {

    private final Integer sanPhamId;
    private final Set<Integer> bienTheDoiGiaIds;
    private final Set<Integer> bienTheDoiAnhIds;
    private final Set<Integer> bienTheThemMoiIds;
    private final Set<Integer> bienTheDoiTrangThaiIds;
    private final boolean doiThongTin;
    private final boolean doiAnhSanPham;
    private final boolean ngungKinhDoanh;
    private final boolean moLaiKinhDoanh;
    /** Bỏ qua một kênh cụ thể (vd. khi người dùng kéo đè từ chính kênh đó về FCentric ở TASK 7 để tránh ping-pong). */
    private final String boQuaKenhMa;

    private SanPhamDaCapNhatEvent(Builder b) {
        this.sanPhamId = b.sanPhamId;
        this.bienTheDoiGiaIds = batBien(b.bienTheDoiGiaIds);
        this.bienTheDoiAnhIds = batBien(b.bienTheDoiAnhIds);
        this.bienTheThemMoiIds = batBien(b.bienTheThemMoiIds);
        this.bienTheDoiTrangThaiIds = batBien(b.bienTheDoiTrangThaiIds);
        this.doiThongTin = b.doiThongTin;
        this.doiAnhSanPham = b.doiAnhSanPham;
        this.ngungKinhDoanh = b.ngungKinhDoanh;
        this.moLaiKinhDoanh = b.moLaiKinhDoanh;
        this.boQuaKenhMa = (b.boQuaKenhMa != null && !b.boQuaKenhMa.isBlank()) ? b.boQuaKenhMa.trim() : null;
    }

    private static Set<Integer> batBien(Collection<Integer> nguon) {
        if (nguon == null || nguon.isEmpty()) {
            return Set.of();
        }
        Set<Integer> sach = new LinkedHashSet<>();
        for (Integer id : nguon) {
            if (id != null) {
                sach.add(id);
            }
        }
        return sach.isEmpty() ? Set.of() : Set.copyOf(sach);
    }

    public boolean coThayDoiDongBo() {
        return sanPhamId != null && (
                doiThongTin
                        || doiAnhSanPham
                        || ngungKinhDoanh
                        || moLaiKinhDoanh
                        || !bienTheDoiGiaIds.isEmpty()
                        || !bienTheDoiAnhIds.isEmpty()
                        || !bienTheThemMoiIds.isEmpty()
                        || !bienTheDoiTrangThaiIds.isEmpty()
        );
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private Integer sanPhamId;
        private Collection<Integer> bienTheDoiGiaIds;
        private Collection<Integer> bienTheDoiAnhIds;
        private Collection<Integer> bienTheThemMoiIds;
        private Collection<Integer> bienTheDoiTrangThaiIds;
        private boolean doiThongTin;
        private boolean doiAnhSanPham;
        private boolean ngungKinhDoanh;
        private boolean moLaiKinhDoanh;
        private String boQuaKenhMa;

        public Builder sanPhamId(Integer sanPhamId) {
            this.sanPhamId = sanPhamId;
            return this;
        }

        public Builder bienTheDoiGiaIds(Collection<Integer> bienTheDoiGiaIds) {
            this.bienTheDoiGiaIds = bienTheDoiGiaIds;
            return this;
        }

        public Builder bienTheDoiAnhIds(Collection<Integer> bienTheDoiAnhIds) {
            this.bienTheDoiAnhIds = bienTheDoiAnhIds;
            return this;
        }

        public Builder bienTheThemMoiIds(Collection<Integer> bienTheThemMoiIds) {
            this.bienTheThemMoiIds = bienTheThemMoiIds;
            return this;
        }

        public Builder bienTheDoiTrangThaiIds(Collection<Integer> bienTheDoiTrangThaiIds) {
            this.bienTheDoiTrangThaiIds = bienTheDoiTrangThaiIds;
            return this;
        }

        public Builder doiThongTin(boolean doiThongTin) {
            this.doiThongTin = doiThongTin;
            return this;
        }

        public Builder doiAnhSanPham(boolean doiAnhSanPham) {
            this.doiAnhSanPham = doiAnhSanPham;
            return this;
        }

        public Builder ngungKinhDoanh(boolean ngungKinhDoanh) {
            this.ngungKinhDoanh = ngungKinhDoanh;
            return this;
        }

        public Builder moLaiKinhDoanh(boolean moLaiKinhDoanh) {
            this.moLaiKinhDoanh = moLaiKinhDoanh;
            return this;
        }

        public Builder boQuaKenhMa(String boQuaKenhMa) {
            this.boQuaKenhMa = boQuaKenhMa;
            return this;
        }

        public SanPhamDaCapNhatEvent build() {
            return new SanPhamDaCapNhatEvent(this);
        }
    }
}
