package com.dev.backend.services.impl.kiemke;

import com.dev.backend.constant.enums.TrangThaiPhieuNhap;
import com.dev.backend.constant.variables.IChuyenKho;
import com.dev.backend.dto.kiemke.KiemKeDto;
import com.dev.backend.dto.kiemke.KiemKeYeuCau;
import com.dev.backend.entities.BienTheSanPham;
import com.dev.backend.entities.Kho;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.exception.customize.LoiCoMaException;
import com.dev.backend.repository.KhoRepository;
import com.dev.backend.utils.KhoDangChon;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;
import com.dev.backend.i18n.NgonNgu;
import com.dev.backend.i18n.ThongDiep;

/**
 * Màn Hàng chưa có kệ: danh sách lô còn hàng chưa có kệ ở kho kèm kệ gợi ý ({@link ChonKeGoiY}) và chứng từ đưa hàng vào
 * kho, số đếm (menu, dòng nhắc trên chứng từ), và xếp nhiều lô một lượt. Phần ghi sổ kệ vẫn ở {@link SoTonKeService#xepKe}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HangChuaCoKeService {

    /** Số phần tối đa của một lượt xếp nhiều lô. */
    static final int TOI_DA_MOT_LUOT = 200;
    /** Cỡ lô của câu IN (...) khi tra chứng từ nhập. */
    private static final int CO_LO_IN = 500;

    static final String NGUON_CHUYEN_KHO = "CHUYEN_KHO",
            NGUON_HUY_CHUYEN_KHO = "HUY_CHUYEN_KHO",
            NGUON_KHACH_TRA = "KHACH_TRA",
            NGUON_NHA_CUNG_CAP = "NHA_CUNG_CAP",
            NGUON_KHAC = "KHAC";

    /** Lý do của lệnh hoàn kệ (KiemKeDto.HoanKe.lyDo). */
    static final String LY_DO_HUY_DON = "DON_HUY", LY_DO_HUY_CHUYEN_KHO = "CHUYEN_KHO_HUY", LY_DO_KHACH_TRA = "KHACH_TRA";

    /** Cùng chứng từ: theo mã lô, rồi id lô. */
    private static final Comparator<SoTonKeService.HangChuaCoKe> THEO_MA_LO = Comparator.comparing(
            (SoTonKeService.HangChuaCoKe h) -> h.maLo() == null ? "" : h.maLo()).thenComparing(SoTonKeService.HangChuaCoKe::loHangId);

    @PersistenceContext
    private EntityManager em;

    private final SoTonKeService soTonKe;
    private final KhoaKiemKeGuard guard;
    private final KhoRepository khoRepo;
    private final PhanBoKeService phanBoKe;

    // ───────────────────────────── Đọc ─────────────────────────────

    /**
     * Lô còn hàng chưa có kệ ở kho theo thứ tự hiển thị (lô có hàng chờ hoàn kệ trước, rồi chứng từ mới nhất trước, không
     * rõ chứng từ ở cuối). Gợi ý tính lần lượt theo đúng thứ tự đó để các lô liền nhau không cùng được gợi ý vào một kệ
     * không đủ chỗ cho tất cả. Hàng chờ hoàn kệ nằm trong {@code chuaCoKe} (và trong số xếp được): xếp lô thì lệnh hoàn kệ
     * của lô đóng trước ({@link SoTonKeService#xepKe}).
     */
    @Transactional(readOnly = true)
    public List<KiemKeDto.HangChuaCoKe> danhSach(Integer khoId) {
        kiemTraXemKho(khoId);
        List<SoTonKeService.HangChuaCoKe> ds = soTonKe.hangChuaCoKe(khoId);
        if (ds.isEmpty()) return List.of();

        List<Integer> loIds = ds.stream().map(SoTonKeService.HangChuaCoKe::loHangId).toList();
        Map<Integer, List<DongNhapLo>> nhapTheoLo = nhapTheoLo(khoId, loIds);
        Map<Integer, KiemKeDto.NguonNhap> nguon = ganNhat(nhapTheoLo);
        Map<Integer, List<KiemKeDto.HoanKe>> hoanKe = hoanKeTheoLo(khoId);
        Map<Integer, Integer> keVuaLay = keVuaLay(khoId, hoanKe.keySet());
        List<SoTonKeService.HangChuaCoKe> theoThuTu = new ArrayList<>(ds);
        // Lô có hàng chờ hoàn kệ lên đầu (hàng đang nằm ở khu đóng gói, bị giữ không bán tới khi cất), lệnh mới trước
        theoThuTu.sort(Comparator.comparing((SoTonKeService.HangChuaCoKe h) -> lucHoanKe(hoanKe.get(h.loHangId())), Comparator.reverseOrder())
                .thenComparing(h -> ngayNguon(nguon.get(h.loHangId())), Comparator.reverseOrder())
                .thenComparing(h -> phieuNhapId(nguon.get(h.loHangId())), Comparator.reverseOrder())
                .thenComparing(THEO_MA_LO));

        Map<Integer, BienTheSanPham> bienThe = bienThe(ds);
        KhoaKiemKeGuard.TrangThaiKhoa khoa = guard.trangThai(khoId);
        Set<Integer> loDangKiemKe = loDangKiemKe(khoa, loIds);
        ChonKeGoiY chonKe = new ChonKeGoiY(keCuaKho(khoId), soKeCuaKho(khoId), khoa::capDangKhoa);
        // Phần phiếu nhặt giữ chỉ tính cho lô có phiếu nhặt mở / phiếu xuất chờ (mỗi lô vài câu truy vấn)
        Set<Integer> coTheDangGiu = phanBoKe.loCoTheDangGiu(khoId);

        List<KiemKeDto.HangChuaCoKe> kq = new ArrayList<>(ds.size());
        for (SoTonKeService.HangChuaCoKe h : theoThuTu) {
            BienTheSanPham bt = bienThe.get(h.bienTheId());
            Integer sanPhamId = bt == null || bt.getSanPham() == null ? null : bt.getSanPham().getId();
            int giuNhat = coTheDangGiu.contains(h.loHangId())
                    ? Math.min(h.chuaCoKe(), phanBoKe.giuChuaCoKe(khoId, h.loHangId(), null)) : 0;
            boolean dangKiemKe = loDangKiemKe.contains(h.loHangId());
            List<KiemKeDto.HoanKe> lenh = hoanKe.getOrDefault(h.loHangId(), List.of());
            // Kệ vừa lấy hàng ra chỉ có nghĩa với hàng đã nhặt của chứng từ bị hủy; hàng khách trả gợi ý kệ của lô
            boolean coLenhHuy = lenh.stream().anyMatch(l -> !LY_DO_KHACH_TRA.equals(l.lyDo()));
            ChonKeGoiY.KetQua goiY = chonKe.chon(h.loHangId(), h.bienTheId(), sanPhamId,
                    coLenhHuy ? keVuaLay.get(h.loHangId()) : null, h.keChinhId(), h.chuaCoKe() - giuNhat, dangKiemKe);
            int cho = Math.min(h.chuaCoKe(), lenh.stream().mapToInt(KiemKeDto.HoanKe::soLuong).sum());
            List<DongNhapLo> nhapCuaLo = nhapTheoLo.get(h.loHangId());
            List<KiemKeDto.PhanChungTu> phan = new ArrayList<>(chiaPhan(h, nhapCuaLo, cho));
            phan.addAll(phanKhachTra(lenh, nhapCuaLo, cho));
            kq.add(new KiemKeDto.HangChuaCoKe(h.loHangId(), h.maLo(), KiemKeDocService.sanPham(bt), h.tonLo(), h.trenKe(),
                    h.chuaCoKe(), giuNhat, dangKiemKe, goiYDto(goiY.goiY()),
                    goiY.lienQuan().stream().map(HangChuaCoKeService::lienQuanDto).toList(), nguon.get(h.loHangId()),
                    phan, cho, lenh));
        }
        return kq;
    }

    /**
     * Phần chờ hoàn kệ của lô tính cho phiếu nhập khách trả của từng lệnh giữ: {@code cho} (số chờ hoàn kệ của lô còn trong
     * hàng chưa có kệ) chia cho MỌI lệnh của lô theo thứ tự mới trước (danh sách đã mới trước), chỉ ghi phần của lệnh khách
     * trả — lọc màn theo phiếu nhập và dòng nhắc "Xếp kệ" trên phiếu đếm cả hàng đang giữ của phiếu. Mới trước là phần bù
     * đúng của phần lệch chia cũ trước (HoanKeService.chiaLech): một lệnh không vừa nằm trong bảng vừa nằm trong khối lệch.
     */
    static List<KiemKeDto.PhanChungTu> phanKhachTra(List<KiemKeDto.HoanKe> lenh, List<DongNhapLo> nhapCuaLo, int cho) {
        if (lenh == null || lenh.isEmpty() || cho <= 0) return List.of();
        List<KiemKeDto.PhanChungTu> kq = new ArrayList<>();
        int con = cho;
        for (KiemKeDto.HoanKe l : lenh) {
            if (con <= 0) break;
            int lay = Math.min(con, Math.max(0, l.soLuong()));
            con -= lay;
            if (!LY_DO_KHACH_TRA.equals(l.lyDo()) || l.chungTuId() == null) continue;
            if (lay <= 0) continue;
            KiemKeDto.NguonNhap nguon = nhapCuaLo == null ? null : nhapCuaLo.stream().map(DongNhapLo::nguon)
                    .filter(n -> l.chungTuId().equals(n.phieuNhapId())).findFirst().orElse(null);
            kq.add(new KiemKeDto.PhanChungTu(l.chungTuId(), l.soChungTu(), null, lay, nguon));
        }
        return kq;
    }

    /**
     * Lệnh hoàn kệ có lô còn chờ ở kho, theo lô (mới trước), kèm chứng từ: phiếu nhập khách trả của lệnh giữ hàng khách
     * trả (nguong_canh_bao âm), phiếu chuyển kho của phiếu nhặt, hoặc đơn bán đã hủy trong phiếu nhặt có mã này mà lúc cập
     * nhật gần lúc tạo lệnh nhất (lệnh không lưu id đơn; hủy đơn từ sàn ghi ngày cập nhật của đơn cùng lúc tạo lệnh). Lệnh
     * không có lô không ở đây (không nằm trong hàng chưa có kệ).
     */
    private Map<Integer, List<KiemKeDto.HoanKe>> hoanKeTheoLo(Integer khoId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT cb.id, cb.lo_hang_id, cb.so_luong_hien_tai, cb.ngay_canh_bao, ds.id, ds.ma_pick_list,
                       pck.id, pck.so_phieu_chuyen,
                       (SELECT d.id FROM don_ban_hang d JOIN chi_tiet_don_ban_hang c ON c.don_ban_hang_id = d.id
                         WHERE d.danh_sach_nhat_hang_id = ds.id AND d.trang_thai = 4
                           AND c.bien_the_san_pham_id = cb.bien_the_san_pham_id
                         ORDER BY ABS(TIMESTAMPDIFF(SECOND, COALESCE(d.ngay_cap_nhat, d.ngay_tao), cb.ngay_canh_bao)), d.id DESC
                         LIMIT 1) AS don_id,
                       cb.nguong_canh_bao < 0 AS khach_tra, pn.id, pn.so_phieu_nhap
                  FROM canh_bao cb
                  LEFT JOIN danh_sach_nhat_hang ds ON ds.id = cb.nguong_canh_bao
                  LEFT JOIN phieu_xuat_kho px ON px.id = ds.phieu_xuat_kho_id
                  LEFT JOIN phieu_chuyen_kho pck ON pck.id = px.phieu_chuyen_kho_id
                  LEFT JOIN phieu_nhap_kho pn ON cb.nguong_canh_bao < 0 AND pn.id = -cb.nguong_canh_bao
                 WHERE cb.kho_id = :kho AND cb.loai_canh_bao = 'HOAN_KE_CHO_CAT' AND cb.trang_thai = 0
                   AND cb.lo_hang_id IS NOT NULL
                 ORDER BY cb.id DESC
                """).setParameter("kho", khoId).getResultList();
        if (rows.isEmpty()) return Map.of();
        Set<Integer> donIds = rows.stream().filter(r -> r[8] != null).map(r -> so(r[8])).collect(Collectors.toSet());
        Map<Integer, String> soDon = new HashMap<>();
        if (!donIds.isEmpty()) {
            @SuppressWarnings("unchecked")
            List<Object[]> don = em.createNativeQuery("SELECT id, so_don_hang FROM don_ban_hang WHERE id IN (:ids)")
                    .setParameter("ids", donIds).getResultList();
            don.forEach(d -> soDon.put(so(d[0]), (String) d[1]));
        }
        Map<Integer, List<KiemKeDto.HoanKe>> kq = new LinkedHashMap<>();
        for (Object[] r : rows) {
            int sl = r[2] == null ? 0 : SoTonKeService.soNguyen(new BigDecimal(r[2].toString()));
            if (sl <= 0) continue;
            if (laDung(r[9])) {
                kq.computeIfAbsent(so(r[1]), k -> new ArrayList<>()).add(new KiemKeDto.HoanKe(so(r[0]), sl, LY_DO_KHACH_TRA,
                        (String) r[11], r[10] == null ? null : so(r[10]), null, null, thoiDiem(r[3])));
                continue;
            }
            boolean chuyenKho = r[6] != null;
            Integer donId = r[8] == null ? null : so(r[8]);
            kq.computeIfAbsent(so(r[1]), k -> new ArrayList<>()).add(new KiemKeDto.HoanKe(so(r[0]), sl,
                    chuyenKho ? LY_DO_HUY_CHUYEN_KHO : LY_DO_HUY_DON,
                    chuyenKho ? (String) r[7] : donId == null ? null : soDon.get(donId),
                    chuyenKho ? so(r[6]) : donId,
                    r[4] == null ? null : so(r[4]), (String) r[5], thoiDiem(r[3])));
        }
        return kq;
    }

    /**
     * Kệ hàng chờ hoàn kệ vừa được lấy ra, theo lô: dòng sổ kệ của lô ở kho được sửa gần nhất (lúc hủy, sổ kệ bớt đúng dòng
     * nơi đã nhặt — SoTonKeService.goKhoiKe; dòng còn 0 vẫn giữ). Chỉ là gợi ý cất về chỗ cũ, người cất đổi kệ khác được.
     */
    private Map<Integer, Integer> keVuaLay(Integer khoId, Collection<Integer> loIds) {
        if (loIds == null || loIds.isEmpty()) return Map.of();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT t.lo_hang_id, t.vi_tri_kho_id
                  FROM ton_kho_vi_tri t JOIN vi_tri_kho v ON v.id = t.vi_tri_kho_id
                 WHERE v.kho_id = :kho AND t.lo_hang_id IN (:lo)
                 ORDER BY t.lo_hang_id, t.ngay_cap_nhat DESC, t.id DESC
                """).setParameter("kho", khoId).setParameter("lo", loIds).getResultList();
        Map<Integer, Integer> kq = new HashMap<>();
        for (Object[] r : rows) kq.putIfAbsent(so(r[0]), so(r[1]));
        return kq;
    }

    /** Lúc lệnh hoàn kệ mới nhất của lô (lô không có lệnh xếp sau cùng ở nhóm này). */
    private static Instant lucHoanKe(List<KiemKeDto.HoanKe> lenh) {
        if (lenh == null || lenh.isEmpty()) return Instant.EPOCH;
        return lenh.stream().map(KiemKeDto.HoanKe::luc).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(Instant.EPOCH.plusSeconds(1));
    }

    /** Hàng chờ hoàn kệ theo lô ở kho (đã ra khỏi sổ kệ, nằm trong phần chưa có kệ): không chia cho phiếu nhập nào. */
    private Map<Integer, Integer> choHoanKe(Integer khoId, Collection<Integer> loIds) {
        if (loIds == null || loIds.isEmpty()) return Map.of();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT lo_hang_id, SUM(so_luong_hien_tai) FROM canh_bao
                 WHERE kho_id = :kho AND loai_canh_bao = 'HOAN_KE_CHO_CAT' AND trang_thai = 0 AND lo_hang_id IS NOT NULL
                 GROUP BY lo_hang_id
                """).setParameter("kho", khoId).getResultList();
        Set<Integer> can = new HashSet<>(loIds);
        Map<Integer, Integer> kq = new HashMap<>();
        for (Object[] r : rows) {
            Integer lo = so(r[0]);
            if (can.contains(lo) && r[1] != null) kq.put(lo, SoTonKeService.soNguyen(new BigDecimal(r[1].toString())));
        }
        return kq;
    }

    /**
     * Số lô và tổng sản phẩm chưa có kệ ở kho: số đếm trên menu, hoặc (truyền {@code phieuChuyenId} / {@code phieuNhapId})
     * chỉ phần chưa có kệ tính cho chứng từ đó ({@link #chiaPhan}) — dòng nhắc "Xếp kệ" trên phiếu chuyển kho, phiếu nhập.
     */
    @Transactional(readOnly = true)
    public KiemKeDto.DemChuaCoKe dem(Integer khoId, Integer phieuChuyenId, Integer phieuNhapId) {
        kiemTraXemKho(khoId);
        List<SoTonKeService.HangChuaCoKe> ds = soTonKe.hangChuaCoKe(khoId);
        if (ds.isEmpty() || (phieuChuyenId == null && phieuNhapId == null)) {
            return new KiemKeDto.DemChuaCoKe(ds.size(), ds.stream().mapToLong(SoTonKeService.HangChuaCoKe::chuaCoKe).sum(), 0);
        }
        List<Integer> loIds = ds.stream().map(SoTonKeService.HangChuaCoKe::loHangId).toList();
        Map<Integer, List<DongNhapLo>> nhapTheoLo = nhapTheoLo(khoId, loIds);
        Map<Integer, Integer> choHoanKe = choHoanKe(khoId, loIds);
        // Phiếu nhập khách trả: thêm hàng đang giữ chờ xếp kệ của phiếu (lệnh hoàn kệ của phiếu)
        Map<Integer, List<KiemKeDto.HoanKe>> hoanKe = phieuNhapId != null ? hoanKeTheoLo(khoId) : Map.of();
        int soLo = 0;
        long soLuong = 0;
        long soGiu = 0;
        for (SoTonKeService.HangChuaCoKe h : ds) {
            int cho = Math.min(h.chuaCoKe(), choHoanKe.getOrDefault(h.loHangId(), 0));
            List<KiemKeDto.PhanChungTu> dsPhan = new ArrayList<>(chiaPhan(h, nhapTheoLo.get(h.loHangId()), cho));
            List<KiemKeDto.PhanChungTu> giu = phanKhachTra(hoanKe.get(h.loHangId()), nhapTheoLo.get(h.loHangId()), cho);
            dsPhan.addAll(giu);
            if (phieuNhapId != null) {
                soGiu += giu.stream().filter(p -> phieuNhapId.equals(p.phieuNhapId())).mapToInt(KiemKeDto.PhanChungTu::soLuong).sum();
            }
            int phan = dsPhan.stream()
                    .filter(p -> (phieuChuyenId == null || phieuChuyenId.equals(p.phieuChuyenId()))
                            && (phieuNhapId == null || phieuNhapId.equals(p.phieuNhapId())))
                    .mapToInt(KiemKeDto.PhanChungTu::soLuong).sum();
            if (phan > 0) {
                soLo++;
                soLuong += phan;
            }
        }
        return new KiemKeDto.DemChuaCoKe(soLo, soLuong, soGiu);
    }

    /**
     * Phần chưa có kệ theo phiếu chuyển kho (tab "Chờ xếp kệ" và số trên dòng của danh sách phiếu chuyển): id phiếu chuyển
     * → tổng phần chưa có kệ tính cho các phiếu nhập của phiếu đó ({@link #chiaPhan}) — nhận chuyển kho ở kho nhận, hàng
     * về lại kho xuất khi phiếu bị hủy lúc đang đi đường. {@code khoId}: chỉ kho đó; null: mọi kho đã khai báo kệ. Không
     * kiểm quyền (nơi gọi tự giới hạn phạm vi).
     */
    @Transactional(readOnly = true)
    public Map<Integer, Integer> chuaXepTheoPhieuChuyen(Integer khoId) {
        List<Integer> dsKho = khoId != null ? List.of(khoId) : khoCoKe();
        Map<Integer, Integer> kq = new HashMap<>();
        for (Integer kho : dsKho) {
            // Danh sách kho lấy từ vi_tri_kho thì kho đã có kệ: khỏi kiểm lại
            List<SoTonKeService.HangChuaCoKe> ds = soTonKe.hangChuaCoKe(kho, khoId != null);
            if (ds.isEmpty()) continue;
            // Chỉ lô từng vào kho này bằng phiếu nhập của phiếu chuyển mới góp vào kết quả: bỏ lô chỉ có phiếu nhà cung cấp /
            // khách trả trước khi tra mọi phiếu nhập (kho mới khai báo kệ có thể có hàng nghìn lô chưa có kệ)
            Set<Integer> loCoChuyenKho = loCoPhieuNhapChuyenKho(kho);
            ds = ds.stream().filter(h -> loCoChuyenKho.contains(h.loHangId())).toList();
            if (ds.isEmpty()) continue;
            List<Integer> loIds = ds.stream().map(SoTonKeService.HangChuaCoKe::loHangId).toList();
            Map<Integer, List<DongNhapLo>> nhapTheoLo = nhapTheoLo(kho, loIds);
            Map<Integer, Integer> choHoanKe = choHoanKe(kho, loIds);
            for (SoTonKeService.HangChuaCoKe h : ds) {
                for (KiemKeDto.PhanChungTu p : chiaPhan(h, nhapTheoLo.get(h.loHangId()), choHoanKe.getOrDefault(h.loHangId(), 0))) {
                    if (p.phieuChuyenId() != null && p.soLuong() > 0) kq.merge(p.phieuChuyenId(), p.soLuong(), Integer::sum);
                }
            }
        }
        return kq;
    }

    /** Lô có ít nhất một phiếu nhập hoàn tất của phiếu chuyển kho vào kho (nhận chuyển kho, hàng về lại khi hủy). */
    private Set<Integer> loCoPhieuNhapChuyenKho(Integer khoId) {
        @SuppressWarnings("unchecked")
        List<Object> rows = em.createNativeQuery("""
                SELECT DISTINCT ct.lo_hang_id
                  FROM chi_tiet_phieu_nhap_kho ct
                  JOIN phieu_nhap_kho pn ON pn.id = ct.phieu_nhap_kho_id
                 WHERE pn.kho_id = :kho AND pn.trang_thai = :hoanTat AND pn.phieu_chuyen_kho_id IS NOT NULL
                   AND ct.lo_hang_id IS NOT NULL
                """)
                .setParameter("kho", khoId)
                .setParameter("hoanTat", TrangThaiPhieuNhap.COMPLETED.getValue())
                .getResultList();
        return rows.stream().map(HangChuaCoKeService::so).collect(Collectors.toSet());
    }

    /** Các kho đã khai báo ít nhất một kệ. */
    private List<Integer> khoCoKe() {
        @SuppressWarnings("unchecked")
        List<Object> rows = em.createNativeQuery("SELECT DISTINCT kho_id FROM vi_tri_kho WHERE kho_id IS NOT NULL").getResultList();
        return rows.stream().map(HangChuaCoKeService::so).toList();
    }

    /**
     * {@link #chiaPhan(int, List, boolean)} cho một lô: lô có kệ chính thuộc kho này thì phiếu nhập không qua chuyển kho
     * (nhà cung cấp, khách trả) đã cộng thẳng lên kệ đó khi hoàn tất (PhieuNhapKhoService.completePhieuNhap) nên không
     * giữ phần chưa có kệ nào. Xấp xỉ: kệ chính của lô có thể được gán sau lần nhập đó.
     */
    static List<KiemKeDto.PhanChungTu> chiaPhan(SoTonKeService.HangChuaCoKe h, List<DongNhapLo> nhapMoiTruoc) {
        return chiaPhan(h, nhapMoiTruoc, 0);
    }

    /**
     * Như {@link #chiaPhan(SoTonKeService.HangChuaCoKe, List)}, trừ trước {@code choHoanKe}: hàng chờ hoàn kệ của lô (rời
     * kệ khi đơn / phiếu chuyển bị hủy sau khi nhặt) không thuộc phiếu nhập nào.
     */
    static List<KiemKeDto.PhanChungTu> chiaPhan(SoTonKeService.HangChuaCoKe h, List<DongNhapLo> nhapMoiTruoc, int choHoanKe) {
        return chiaPhan(h.chuaCoKe() - Math.max(0, choHoanKe), nhapMoiTruoc, h.keChinhId() != null);
    }

    static List<KiemKeDto.PhanChungTu> chiaPhan(int chuaCoKe, List<DongNhapLo> nhapMoiTruoc) {
        return chiaPhan(chuaCoKe, nhapMoiTruoc, false);
    }

    /**
     * Chia {@code chuaCoKe} sản phẩm chưa có kệ của một lô cho các phiếu nhập của lô vào kho theo thứ tự mới nhất trước,
     * mỗi phiếu tối đa số đã nhập lô đó: hàng về sau là hàng chưa kịp xếp (hệ thống không biết món nào trong lô đã xếp).
     * Phần còn lại sau phiếu cũ nhất (hàng có từ trước, điều chỉnh kiểm kê) không thuộc phiếu nào.
     * {@code boQuaNhapLenThangKe}: bỏ qua phiếu nhập không qua chuyển kho (hàng đã lên thẳng kệ chính của lô). Phiếu
     * khách trả có lệnh giữ luôn bỏ qua: hàng của phiếu theo lệnh ({@link #phanKhachTra}), {@code chuaCoKe} đã trừ phần đó.
     */
    static List<KiemKeDto.PhanChungTu> chiaPhan(int chuaCoKe, List<DongNhapLo> nhapMoiTruoc, boolean boQuaNhapLenThangKe) {
        if (chuaCoKe <= 0 || nhapMoiTruoc == null || nhapMoiTruoc.isEmpty()) return List.of();
        List<KiemKeDto.PhanChungTu> kq = new ArrayList<>();
        int con = chuaCoKe;
        for (DongNhapLo d : nhapMoiTruoc) {
            if (con <= 0) break;
            if (d.quaLenhGiu() || (boQuaNhapLenThangKe && d.nguon().phieuChuyenId() == null)) continue;
            int lay = Math.min(con, Math.max(0, d.soLuong()));
            if (lay <= 0) continue;
            kq.add(new KiemKeDto.PhanChungTu(d.nguon().phieuNhapId(), d.nguon().soPhieuNhap(), d.nguon().phieuChuyenId(), lay, d.nguon()));
            con -= lay;
        }
        return kq;
    }

    private void kiemTraXemKho(Integer khoId) {
        if (khoId == null) throw new CommonException(ThongDiep.of("khoVanHanh.chonKho"));
        Kho kho = khoRepo.findById(khoId).orElseThrow(() -> KiemKePhamViService.phamViSai(ThongDiep.of("khoVanHanh.khoKhongTimThay")));
        KhoDangChon.kiemTraXem(kho, "Kho " + kho.getTenKho());
    }

    /** Lô cả lô đang thuộc đợt kiểm kê của kho: đợt toàn kho, hoặc danh mục của lô đang kiểm (KhoaKiemKeGuard.kiemTraNhapKe). */
    private Set<Integer> loDangKiemKe(KhoaKiemKeGuard.TrangThaiKhoa khoa, List<Integer> loIds) {
        if (khoa.trong()) return Set.of();
        if (khoa.dotToanKho != null) return new HashSet<>(loIds);
        if (khoa.danhMuc.isEmpty()) return Set.of();
        return guard.danhMucCuaLo(loIds).entrySet().stream()
                .filter(e -> khoa.danhMuc.containsKey(e.getValue()))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    private Map<Integer, BienTheSanPham> bienThe(List<SoTonKeService.HangChuaCoKe> ds) {
        return em.createQuery("SELECT b FROM BienTheSanPham b LEFT JOIN FETCH b.sanPham WHERE b.id IN :ids", BienTheSanPham.class)
                .setParameter("ids", ds.stream().map(SoTonKeService.HangChuaCoKe::bienTheId).distinct().toList())
                .getResultList().stream().collect(Collectors.toMap(BienTheSanPham::getId, b -> b));
    }

    /** Mọi kệ của kho kèm số đang chứa (cùng cách tính với SoTonKeService.kiemTraSucChua). */
    private List<ChonKeGoiY.Ke> keCuaKho(Integer khoId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT v.id, v.ma_vi_tri, v.trang_thai, v.suc_chua_toi_da,
                       COALESCE((SELECT SUM(t.so_luong) FROM ton_kho_vi_tri t WHERE t.vi_tri_kho_id = v.id), 0)
                  FROM vi_tri_kho v
                 WHERE v.kho_id = :kho
                """).setParameter("kho", khoId).getResultList();
        return rows.stream().map(r -> new ChonKeGoiY.Ke(so(r[0]), (String) r[1], (String) r[2],
                r[3] == null ? null : so(r[3]), so(r[4]))).toList();
    }

    /** Các dòng sổ kệ có hàng của kho, kèm biến thể và sản phẩm để tìm kệ cùng SKU, cùng mẫu. */
    private List<ChonKeGoiY.DongKe> soKeCuaKho(Integer khoId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT t.vi_tri_kho_id, t.lo_hang_id, t.bien_the_san_pham_id, bt.san_pham_id, t.so_luong
                  FROM ton_kho_vi_tri t
                  JOIN vi_tri_kho v ON v.id = t.vi_tri_kho_id
                  JOIN bien_the_san_pham bt ON bt.id = t.bien_the_san_pham_id
                 WHERE v.kho_id = :kho AND t.so_luong > 0
                """).setParameter("kho", khoId).getResultList();
        return rows.stream().map(r -> new ChonKeGoiY.DongKe(so(r[0]), so(r[1]), so(r[2]), r[3] == null ? null : so(r[3]),
                so(r[4]))).toList();
    }

    /**
     * Một phiếu nhập của lô vào kho và tổng số đã nhập lô đó theo phiếu. {@code quaLenhGiu}: phiếu khách trả nhập vào chờ
     * xếp kệ (có lệnh giữ hàng, mọi trạng thái) — hàng của phiếu tính theo lệnh, không chia theo phiếu.
     */
    record DongNhapLo(KiemKeDto.NguonNhap nguon, int soLuong, boolean quaLenhGiu) {
    }

    /** Phiếu nhập gần nhất của mỗi lô (đầu danh sách của {@link #nhapTheoLo}). */
    private static Map<Integer, KiemKeDto.NguonNhap> ganNhat(Map<Integer, List<DongNhapLo>> nhapTheoLo) {
        Map<Integer, KiemKeDto.NguonNhap> kq = new HashMap<>();
        nhapTheoLo.forEach((lo, ds) -> {
            if (!ds.isEmpty()) kq.put(lo, ds.get(0).nguon());
        });
        return kq;
    }

    /**
     * Mọi phiếu nhập hoàn tất của mỗi lô vào kho (nhận chuyển kho, hoàn trả, khách trả, nhà cung cấp), mới nhất trước,
     * kèm tổng số đã nhập lô đó theo phiếu (gộp các dòng cùng lô của một phiếu).
     */
    private Map<Integer, List<DongNhapLo>> nhapTheoLo(Integer khoId, List<Integer> loIds) {
        Set<Integer> coLenhGiu = phieuNhapCoLenhGiu(khoId);
        Map<Integer, LinkedHashMap<Integer, DongNhapLo>> gom = new HashMap<>();
        for (int i = 0; i < loIds.size(); i += CO_LO_IN) {
            List<Integer> lo = loIds.subList(i, Math.min(loIds.size(), i + CO_LO_IN));
            @SuppressWarnings("unchecked")
            List<Object[]> rows = em.createNativeQuery("""
                    SELECT ct.lo_hang_id, pn.id, pn.so_phieu_nhap, COALESCE(pn.ngay_nhap, pn.ngay_tao),
                           pck.id, pck.so_phieu_chuyen, kx.ten_kho, ncc.ten_nha_cung_cap, nd.ho_ten, ct.so_luong_nhap
                      FROM chi_tiet_phieu_nhap_kho ct
                      JOIN phieu_nhap_kho pn ON pn.id = ct.phieu_nhap_kho_id
                      LEFT JOIN phieu_chuyen_kho pck ON pck.id = pn.phieu_chuyen_kho_id
                      LEFT JOIN kho kx ON kx.id = pck.kho_xuat_id
                      LEFT JOIN nha_cung_cap ncc ON ncc.id = pn.nha_cung_cap_id
                      LEFT JOIN nguoi_dung nd ON nd.id = pn.nguoi_nhap_id
                     WHERE pn.kho_id = :kho AND pn.trang_thai = :hoanTat AND ct.lo_hang_id IN (:lo)
                     ORDER BY ct.lo_hang_id, COALESCE(pn.ngay_nhap, pn.ngay_tao) DESC, pn.id DESC
                    """)
                    .setParameter("kho", khoId)
                    .setParameter("hoanTat", TrangThaiPhieuNhap.COMPLETED.getValue())
                    .setParameter("lo", lo)
                    .getResultList();
            for (Object[] r : rows) {
                int sl = r[9] == null ? 0 : SoTonKeService.soNguyen(new BigDecimal(r[9].toString()));
                gom.computeIfAbsent(so(r[0]), k -> new LinkedHashMap<>())
                        .merge(so(r[1]), new DongNhapLo(nguonDto(r), sl, coLenhGiu.contains(so(r[1]))),
                                (a, b) -> new DongNhapLo(a.nguon(), a.soLuong() + b.soLuong(), a.quaLenhGiu()));
            }
        }
        Map<Integer, List<DongNhapLo>> kq = new HashMap<>();
        gom.forEach((lo, theoPhieu) -> kq.put(lo, new ArrayList<>(theoPhieu.values())));
        return kq;
    }

    /** Phiếu nhập khách trả vào kho có lệnh giữ hàng chờ xếp kệ (mọi trạng thái): nguong_canh_bao = −id phiếu nhập. */
    private Set<Integer> phieuNhapCoLenhGiu(Integer khoId) {
        @SuppressWarnings("unchecked")
        List<Object> rows = em.createNativeQuery("""
                SELECT DISTINCT CAST(-nguong_canh_bao AS SIGNED) FROM canh_bao
                 WHERE kho_id = :kho AND loai_canh_bao = 'HOAN_KE_CHO_CAT' AND nguong_canh_bao < 0
                """).setParameter("kho", khoId).getResultList();
        return rows.stream().map(HangChuaCoKeService::so).collect(Collectors.toSet());
    }

    /**
     * Một dòng của {@link #nguonNhap} → chứng từ. Tiền tố PN-RET- dùng chung cho khách trả và hàng về lại kho xuất khi
     * phiếu chuyển bị hủy lúc đang đi đường; phân biệt bằng phiếu chuyển kho gắn với phiếu nhập.
     */
    static KiemKeDto.NguonNhap nguonDto(Object[] r) {
        String soPhieu = (String) r[2];
        Integer phieuChuyenId = r[4] == null ? null : so(r[4]);
        String ncc = (String) r[7];
        boolean hoanTra = soPhieu != null && soPhieu.startsWith(IChuyenKho.TIEN_TO_NHAP_HOAN_TRA);
        String loai = hoanTra ? (phieuChuyenId != null ? NGUON_HUY_CHUYEN_KHO : NGUON_KHACH_TRA)
                : phieuChuyenId != null ? NGUON_CHUYEN_KHO
                : ncc != null ? NGUON_NHA_CUNG_CAP : NGUON_KHAC;
        String tuDau = NGUON_CHUYEN_KHO.equals(loai) ? (String) r[6] : NGUON_NHA_CUNG_CAP.equals(loai) ? ncc : null;
        return new KiemKeDto.NguonNhap(so(r[1]), soPhieu, loai, tuDau, phieuChuyenId, (String) r[5], thoiDiem(r[3]),
                (String) r[8]);
    }

    private static KiemKeDto.GoiYKe goiYDto(ChonKeGoiY.UngVien u) {
        return u == null ? null : new KiemKeDto.GoiYKe(u.ke().id(), u.ke().ma(), u.lyDo(), u.conCho());
    }

    private static KiemKeDto.KeLienQuan lienQuanDto(ChonKeGoiY.UngVien u) {
        return new KiemKeDto.KeLienQuan(u.ke().id(), u.ke().ma(), u.lyDo(), u.chan());
    }

    private static Instant ngayNguon(KiemKeDto.NguonNhap n) {
        return n == null || n.ngay() == null ? Instant.EPOCH : n.ngay();
    }

    private static int phieuNhapId(KiemKeDto.NguonNhap n) {
        return n == null || n.phieuNhapId() == null ? 0 : n.phieuNhapId();
    }

    private static int so(Object o) {
        return ((Number) o).intValue();
    }

    /** Cột biểu thức so sánh của MySQL (0 / 1, kiểu số hoặc Boolean tùy driver). */
    private static boolean laDung(Object o) {
        if (o instanceof Boolean b) return b;
        return o instanceof Number n && n.intValue() != 0;
    }

    private static Instant thoiDiem(Object o) {
        if (o == null) return null;
        if (o instanceof Instant i) return i;
        if (o instanceof Timestamp t) return t.toInstant();
        if (o instanceof LocalDateTime l) return Timestamp.valueOf(l).toInstant();
        if (o instanceof OffsetDateTime d) return d.toInstant();
        return null;
    }

    // ───────────────────────────── Xếp nhiều lô ─────────────────────────────

    /**
     * Xếp từng phần một, mỗi phần một giao dịch riêng ({@link SoTonKeService#xepKe} qua proxy): phần lỗi (kệ vừa hết
     * chỗ, vừa khóa kiểm kê, số chưa có kệ vừa đổi) chỉ báo riêng, các phần khác vẫn ghi. Không chạy trong giao dịch.
     */
    public List<KiemKeDto.KetQuaXepKe> xepNhieu(Integer khoId, KiemKeYeuCau.XepNhieu yc) {
        List<KiemKeYeuCau.XepKe> ds = yc == null || yc.ds() == null ? List.of() : yc.ds();
        if (ds.isEmpty()) throw new CommonException(ThongDiep.of("khoVanHanh.chonItNhatMotLoXepKe"));
        if (ds.size() > TOI_DA_MOT_LUOT) {
            throw new CommonException(ThongDiep.of("khoVanHanh.xepKeToiDaMoiLuot", TOI_DA_MOT_LUOT));
        }
        List<KiemKeDto.KetQuaXepKe> kq = new ArrayList<>(ds.size());
        for (KiemKeYeuCau.XepKe p : ds) {
            int sl = p == null || p.soLuong() == null ? 0 : p.soLuong();
            Integer loId = p == null ? null : p.loHangId();
            Integer keId = p == null ? null : p.viTriKhoId();
            kq.add(xepMotPhan(khoId, loId, keId, sl, p != null && Boolean.TRUE.equals(p.hoanKe()), p == null ? null : p.phieuNhapId()));
        }
        return kq;
    }

    private KiemKeDto.KetQuaXepKe xepMotPhan(Integer khoId, Integer loId, Integer keId, int sl, boolean hoanKe, Integer phieuNhapId) {
        if (loId == null || keId == null) {
            return new KiemKeDto.KetQuaXepKe(loId, keId, sl, false, ThongDiep.dich("khoVanHanh.thieuLoHoacKe"));
        }
        // Bộ nhớ phiên dùng chung cả yêu cầu (open-in-view): bỏ thực thể của phần trước để phần này đọc lại kệ, tồn lô mới nhất
        em.clear();
        try {
            soTonKe.xepKe(khoId, loId, keId, sl, hoanKe, phieuNhapId);
            return new KiemKeDto.KetQuaXepKe(loId, keId, sl, true, null);
        } catch (CommonException | LoiCoMaException e) {
            // Lý do của từng phần hiện thẳng trên màn: câu theo ngôn ngữ của request
            String lyDo = e.getThongDiep() != null ? e.getThongDiep().theoNgonNgu(NgonNgu.hienTai()) : e.getMessage();
            return new KiemKeDto.KetQuaXepKe(loId, keId, sl, false, lyDo);
        } catch (RuntimeException e) {
            log.error("[XEP-KE] Kho {} lô {} kệ {}: lỗi khi xếp", khoId, loId, keId, e);
            return new KiemKeDto.KetQuaXepKe(loId, keId, sl, false, ThongDiep.dich("khoVanHanh.chuaXepDuocLoiHeThong"));
        }
    }
}
