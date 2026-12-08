package com.dev.backend.services.impl.kiemke;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.variables.IKiemKe;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.entities.*;
import com.dev.backend.event.InventoryRestockedEvent;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.repository.CanhBaoRepository;
import com.dev.backend.repository.ChiTietPhieuNhapKhoRepository;
import com.dev.backend.repository.LoHangRepository;
import com.dev.backend.repository.TonKhoTheoLoRepository;
import com.dev.backend.repository.TonKhoViTriRepository;
import com.dev.backend.repository.ViTriKhoRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import com.dev.backend.i18n.ThongDiep;

/**
 * Sổ tồn theo kệ (ton_kho_vi_tri), chốt Đ2 PA 1: số trên từng cặp kệ–lô luôn đi cùng tồn của lô ở kho
 * (ton_kho_theo_lo). Phần tồn của lô không nằm trên kệ nào của kho là hàng chưa có kệ:
 * <pre>chưa có kệ(lô, kho) = tồn lô ở kho − Σ số trên các kệ của kho</pre>
 * <ul>
 *   <li>{@link #tru}: tồn lô giảm (xuất, bán) — trừ ở kệ của lô trước, rồi các kệ khác theo mã, cuối cùng phần chưa
 *   có kệ (chốt Đ3); bỏ qua kệ đang kiểm kê. Phần kệ phiếu nhặt đang giữ chỉ trừ sau cùng.</li>
 *   <li>{@link #cong}: nhập lên một kệ của đúng kho; kệ khác kho / không có kệ thì hàng vào phần chưa có kệ.</li>
 *   <li>{@link #xepKe}: đổi chỗ trong kho, tồn lô không đổi. Chuyển giữa hai kệ đi qua ChuyenKeNoiBoService (có phiếu
 *   MV và dòng sổ giao dịch kho).</li>
 * </ul>
 * Dòng sổ kệ khóa theo PK sau khi luồng đã khóa dòng tồn lô (cùng thứ tự ở mọi luồng thường); kiểm kê giữ mutex kho
 * nên không chạy xen.
 */
@Slf4j
@Service
public class SoTonKeService {

    @PersistenceContext
    private EntityManager em;

    private final TonKhoViTriRepository tonKhoViTriRepository;
    private final TonKhoTheoLoRepository tonKhoTheoLoRepository;
    private final ViTriKhoRepository viTriKhoRepository;
    private final LoHangRepository loHangRepository;
    private final KhoaKiemKeGuard guard;

    /** Phần kệ / hàng chưa có kệ phiếu nhặt đang giữ (phân bổ nhặt theo kệ); null khi unit test dựng tay. */
    @Autowired(required = false)
    private PhanBoKeService phanBoKeService;

    /** Lệnh hoàn kệ (đóng khi xếp hàng chờ hoàn kệ lên kệ); null khi unit test dựng tay. */
    @Autowired(required = false)
    private CanhBaoRepository canhBaoRepository;

    /** Đẩy lại tồn lên sàn khi hàng chờ hoàn kệ được xếp lên kệ (bán lại được); null khi unit test dựng tay. */
    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    /** Hàng chờ nhập đã giữ chỗ trên kệ (kiểm sức chứa khi xếp kệ); null khi unit test dựng tay. */
    @Autowired(required = false)
    private ChiTietPhieuNhapKhoRepository chiTietPhieuNhapKhoRepository;

    public SoTonKeService(TonKhoViTriRepository tonKhoViTriRepository, TonKhoTheoLoRepository tonKhoTheoLoRepository,
                          ViTriKhoRepository viTriKhoRepository, LoHangRepository loHangRepository,
                          KhoaKiemKeGuard guard) {
        this.tonKhoViTriRepository = tonKhoViTriRepository;
        this.tonKhoTheoLoRepository = tonKhoTheoLoRepository;
        this.viTriKhoRepository = viTriKhoRepository;
        this.loHangRepository = loHangRepository;
        this.guard = guard;
    }

    static int soNguyen(BigDecimal v) {
        return v == null ? 0 : v.setScale(0, RoundingMode.HALF_UP).intValue();
    }

    /** Khóa và nạp lại các dòng sổ kệ của lô ở kho (open-in-view có thể giữ bản cũ). */
    private List<TonKhoViTri> khoaDong(Integer khoId, Integer loId) {
        List<TonKhoViTri> dong = tonKhoViTriRepository.khoaTheoKhoVaLo(khoId, loId);
        for (TonKhoViTri t : dong) em.refresh(t, LockModeType.PESSIMISTIC_WRITE);
        return dong;
    }

    /**
     * Tồn lô ở kho vừa giảm {@code soLuong}. {@code tonLoTruoc}: tồn lô ở kho TRƯỚC khi trừ (dòng tồn lô đã khóa).
     * Luồng gọi đã qua {@link KhoaKiemKeGuard#kiemTraXuat}; phần không lấy được mà chỉ còn ở kệ đang kiểm kê là lỗi.
     */
    @Transactional
    public void tru(Integer khoId, LoHang lo, BigDecimal soLuong, BigDecimal tonLoTruoc) {
        tru(khoId, lo, soLuong, tonLoTruoc, null);
    }

    /**
     * Như {@link #tru(Integer, LoHang, BigDecimal, BigDecimal)}, có thêm {@code keDaNhat}: [kệ → số] hàng đã nhặt ở từng
     * kệ (phiếu xuất tạo từ phiếu nhặt có ghi kệ, {@link PhanBoKeService#layKeDaNhat}). Trừ đúng các kệ đó trước; phần
     * còn lại đã nhặt ở hàng chưa có kệ nên trừ phần chưa có kệ trước, thiếu mới tới các kệ theo thứ tự Đ3.
     * {@code keDaNhat} null: trừ theo thứ tự Đ3 như cũ.
     */
    @Transactional
    public void tru(Integer khoId, LoHang lo, BigDecimal soLuong, BigDecimal tonLoTruoc, Map<Integer, Integer> keDaNhat) {
        int can = soNguyen(soLuong);
        if (khoId == null || lo == null || can <= 0) return;
        List<TonKhoViTri> dong = khoaDong(khoId, lo.getId());
        if (dong.isEmpty()) return; // lô không có trên kệ nào của kho: chỉ có phần chưa có kệ
        int tongKe = dong.stream().mapToInt(t -> Math.max(0, t.getSoLuong() == null ? 0 : t.getSoLuong())).sum();
        int chuaCoKe = Math.max(0, soNguyen(tonLoTruoc) - tongKe);
        Set<Integer> dangKiem = guard.keDangKiemCuaLo(khoId, lo.getId());
        Integer keCuaLo = lo.getViTriKho() == null ? null : lo.getViTriKho().getId();
        List<TonKhoViTri> thuTu = new ArrayList<>(dong);
        // Đ3: kệ của lô, rồi các kệ khác theo mã (cùng thứ tự phiếu nhặt chia kệ)
        thuTu.sort(Comparator.comparing((TonKhoViTri t) -> !Objects.equals(t.getViTriKho().getId(), keCuaLo))
                .thenComparing(t -> t.getViTriKho().getMaViTri() == null ? "" : t.getViTriKho().getMaViTri())
                .thenComparing(t -> t.getViTriKho().getId()));
        // Phần trên kệ phiếu nhặt khác đang giữ (đang nhặt / đã nhặt chờ xuất): trừ sau cùng, để bán quầy hay phiếu không
        // từ phiếu nhặt không ăn vào hàng người nhặt sẽ lấy ở kệ đó
        Map<Integer, Integer> giu = phanBoKeService == null ? Map.of() : phanBoKeService.giuTrenKeCuaLo(khoId, lo.getId());
        if (keDaNhat != null) {
            for (TonKhoViTri t : thuTu) {
                if (can == 0) break;
                Integer goi = keDaNhat.get(t.getViTriKho().getId());
                if (goi == null || goi <= 0 || dangKiem.contains(t.getViTriKho().getId())) continue;
                int co = Math.max(0, t.getSoLuong() == null ? 0 : t.getSoLuong());
                int lay = Math.min(Math.min(co, goi), can);
                if (lay > 0) {
                    t.setSoLuong(co - lay);
                    tonKhoViTriRepository.save(t);
                    can -= lay;
                }
            }
            int tuChuaCoKe = Math.min(can, chuaCoKe);
            can -= tuChuaCoKe;
            chuaCoKe -= tuChuaCoKe;
        }
        // Phần kệ còn tự do (sổ kệ − phần phiếu nhặt giữ)
        for (TonKhoViTri t : thuTu) {
            if (can == 0) break;
            if (dangKiem.contains(t.getViTriKho().getId())) continue;
            int co = Math.max(0, t.getSoLuong() == null ? 0 : t.getSoLuong());
            int lay = Math.min(Math.max(0, co - giu.getOrDefault(t.getViTriKho().getId(), 0)), can);
            if (lay > 0) {
                t.setSoLuong(co - lay);
                tonKhoViTriRepository.save(t);
                can -= lay;
            }
        }
        if (keDaNhat == null) {
            int tuChuaCoKe = Math.min(can, chuaCoKe);
            can -= tuChuaCoKe;
            chuaCoKe -= tuChuaCoKe;
        }
        // Cuối cùng phần đang giữ (dữ liệu lệch / phiếu không theo phân bổ)
        for (TonKhoViTri t : thuTu) {
            if (can == 0) break;
            if (dangKiem.contains(t.getViTriKho().getId())) continue;
            int co = Math.max(0, t.getSoLuong() == null ? 0 : t.getSoLuong());
            int lay = Math.min(co, can);
            if (lay > 0) {
                t.setSoLuong(co - lay);
                tonKhoViTriRepository.save(t);
                can -= lay;
            }
        }
        can -= Math.min(can, chuaCoKe);
        if (can > 0) {
            // Chỉ còn ở kệ đang kiểm kê (chốt chặn đã phải dừng trước đó) hoặc sổ kệ lệch tồn lô
            boolean conOKeKiem = thuTu.stream().anyMatch(t -> dangKiem.contains(t.getViTriKho().getId())
                    && t.getSoLuong() != null && t.getSoLuong() > 0);
            if (conOKeKiem) {
                throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("khoVanHanh.loChiConOKeDangKiemKe", lo.getMaLo()));
            }
            log.warn("[SO-KE] Lô {} ở kho {}: sổ kệ thiếu {} so với tồn lô khi trừ", lo.getId(), khoId, can);
        }
    }

    /**
     * Hàng đã rời kệ nhưng vẫn ở trong kho (đơn / phiếu chuyển bị hủy sau khi nhặt, đặc tả kiểm kê khoanh vùng 8.2 dòng
     * Hoàn kệ): bớt sổ kệ đúng như lúc xuất ({@link #tru}) mà tồn lô giữ nguyên, nên phần vừa bớt thành hàng chưa có kệ
     * (hàng chờ hoàn kệ) tới khi được xếp lại lên kệ. {@code keDaNhat}: [kệ → số] đã nhặt ở từng kệ, phần còn lại đã nhặt
     * ở hàng chưa có kệ; null = không rõ kệ (trừ theo thứ tự Đ3). {@code dangChoHoanKe}: phần chưa có kệ của lô đang là
     * hàng chờ hoàn kệ khác — không coi là chỗ hàng này được lấy ra. Bên gọi đã khóa dòng tồn lô.
     */
    @Transactional
    public void goKhoiKe(Integer khoId, LoHang lo, int soLuong, BigDecimal tonLo, int dangChoHoanKe,
                         Map<Integer, Integer> keDaNhat) {
        if (soLuong <= 0 || khoId == null || lo == null) return;
        BigDecimal ton = tonLo == null ? BigDecimal.ZERO : tonLo;
        if (keDaNhat == null) {
            // Không rõ kệ: bớt theo thứ tự Đ3 như lúc xuất. Hủy đơn từ sàn không được hỏng vì kệ đang kiểm kê (chốt chặn lúc
            // bắt đầu đợt đã loại trường hợp này): phần không bớt được chỉ ghi log
            try {
                tru(khoId, lo, BigDecimal.valueOf(soLuong), ton.subtract(BigDecimal.valueOf(Math.max(0, dangChoHoanKe))), null);
            } catch (CommonException e) {
                log.warn("[SO-KE] Gỡ khỏi kệ lô {} ở kho {}: {}", lo.getId(), khoId, e.getMessage());
            }
            return;
        }
        // Biết kệ: chỉ bớt đúng các kệ đã nhặt; phần còn lại đã nhặt ở hàng chưa có kệ (không ghi gì). Kệ thiếu so với số đã
        // nhặt (sổ kệ đã lệch từ trước) hoặc đang kiểm kê thì ghi log, không bớt sang kệ khác
        List<TonKhoViTri> dong = khoaDong(khoId, lo.getId());
        Set<Integer> dangKiem = guard.keDangKiemCuaLo(khoId, lo.getId());
        int con = soLuong;
        int canTuKe = 0;
        for (Integer so : keDaNhat.values()) canTuKe += so == null ? 0 : Math.max(0, so);
        int daBot = 0;
        for (TonKhoViTri t : dong) {
            Integer goi = keDaNhat.get(t.getViTriKho().getId());
            if (con == 0 || goi == null || goi <= 0) continue;
            if (dangKiem.contains(t.getViTriKho().getId())) continue;
            int co = Math.max(0, t.getSoLuong() == null ? 0 : t.getSoLuong());
            int lay = Math.min(Math.min(co, goi), con);
            if (lay > 0) {
                t.setSoLuong(co - lay);
                tonKhoViTriRepository.save(t);
                con -= lay;
                daBot += lay;
            }
        }
        int tongKe = dong.stream().mapToInt(t -> Math.max(0, t.getSoLuong() == null ? 0 : t.getSoLuong())).sum();
        int chuaCoKeThuong = soNguyen(ton) - Math.max(0, dangChoHoanKe) - tongKe - daBot;
        int tuChuaCoKe = soLuong - Math.min(soLuong, canTuKe);
        if (daBot < Math.min(soLuong, canTuKe) || tuChuaCoKe > Math.max(0, chuaCoKeThuong)) {
            log.warn("[SO-KE] Gỡ khỏi kệ lô {} ở kho {}: cần {} (kệ {}), bớt được ở kệ {}, hàng chưa có kệ thường {}",
                    lo.getId(), khoId, soLuong, keDaNhat, daBot, chuaCoKeThuong);
        }
    }

    /**
     * Nhập {@code soLuong} của lô lên kệ {@code viTri} ở kho {@code khoId}. Kệ null hoặc thuộc kho khác (vd. phiếu nhập
     * hoàn trả về kho không phải kho của kệ lô) thì hàng vào phần chưa có kệ, không ghi gì.
     */
    @Transactional
    public void cong(Integer khoId, ViTriKho viTri, LoHang lo, BienTheSanPham bienThe, BigDecimal soLuong) {
        int them = soNguyen(soLuong);
        if (khoId == null || viTri == null || lo == null || them <= 0) return;
        Integer khoCuaKe = viTri.getKho() != null ? viTri.getKho().getId()
                : viTri.getKhuVucKho() != null && viTri.getKhuVucKho().getKho() != null ? viTri.getKhuVucKho().getKho().getId() : null;
        if (!khoId.equals(khoCuaKe)) return;
        TonKhoViTri t = tonKhoViTriRepository.khoaTheoKeVaLo(viTri.getId(), lo.getId()).orElse(null);
        if (t == null) {
            t = TonKhoViTri.builder().viTriKho(viTri).loHang(lo)
                    .bienTheSanPham(bienThe != null ? bienThe : lo.getBienTheSanPham()).soLuong(0).build();
        } else {
            em.refresh(t, LockModeType.PESSIMISTIC_WRITE);
        }
        t.setSoLuong((t.getSoLuong() == null ? 0 : t.getSoLuong()) + them);
        tonKhoViTriRepository.save(t);
    }

    /** Đặt số trên một cặp kệ–lô (phê duyệt kiểm kê ghi số đếm thực tế). */
    @Transactional
    public void datSo(ViTriKho viTri, LoHang lo, BienTheSanPham bienThe, int soMoi) {
        TonKhoViTri t = tonKhoViTriRepository.khoaTheoKeVaLo(viTri.getId(), lo.getId()).orElse(null);
        if (t == null) {
            if (soMoi == 0) return;
            t = TonKhoViTri.builder().viTriKho(viTri).loHang(lo)
                    .bienTheSanPham(bienThe != null ? bienThe : lo.getBienTheSanPham()).soLuong(0).build();
        } else {
            em.refresh(t, LockModeType.PESSIMISTIC_WRITE);
        }
        t.setSoLuong(soMoi);
        tonKhoViTriRepository.save(t);
    }

    // ───────────────────────────── Xếp kệ / chuyển kệ ─────────────────────────────

    /** Một lô có hàng chưa có kệ ở kho; {@code keChinhId}: kệ chính của lô (lo_hang.vi_tri_kho_id) khi thuộc kho này. */
    public record HangChuaCoKe(Integer loHangId, String maLo, Integer bienTheId, String maSku, BigDecimal tonLo,
                               int trenKe, int chuaCoKe, Integer keChinhId, String keChinh) {
    }

    /**
     * Các lô còn hàng chưa có kệ ở kho, kèm kệ chính của lô nếu thuộc kho (gợi ý kệ ở HangChuaCoKeService). Dòng sổ kệ
     * âm (dữ liệu lệch) tính là 0, như {@link #xepKe}. Kho chưa khai báo kệ nào là kho không quản lý kệ: trả rỗng (menu
     * không có số đếm, chứng từ không nhắc xếp kệ).
     */
    @Transactional(readOnly = true)
    public List<HangChuaCoKe> hangChuaCoKe(Integer khoId) {
        return hangChuaCoKe(khoId, true);
    }

    /** Như {@link #hangChuaCoKe(Integer)}; {@code kiemCoKe} false khi nơi gọi đã biết kho có kệ (khỏi một câu truy vấn). */
    @Transactional(readOnly = true)
    public List<HangChuaCoKe> hangChuaCoKe(Integer khoId, boolean kiemCoKe) {
        if (khoId == null || (kiemCoKe && !khoCoKe(khoId))) return List.of();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT k.lo_hang_id, l.ma_lo, bt.id, bt.ma_sku, k.so_luong_ton,
                       COALESCE((SELECT SUM(GREATEST(t.so_luong, 0)) FROM ton_kho_vi_tri t JOIN vi_tri_kho v ON v.id = t.vi_tri_kho_id
                                  WHERE t.lo_hang_id = k.lo_hang_id AND v.kho_id = k.kho_id), 0) AS tren_ke,
                       CASE WHEN vk.kho_id = k.kho_id THEN vk.id END AS ke_id,
                       CASE WHEN vk.kho_id = k.kho_id THEN vk.ma_vi_tri END AS ke_ma
                  FROM ton_kho_theo_lo k
                  JOIN lo_hang l ON l.id = k.lo_hang_id
                  JOIN bien_the_san_pham bt ON bt.id = l.bien_the_san_pham_id
                  LEFT JOIN vi_tri_kho vk ON vk.id = l.vi_tri_kho_id
                 WHERE k.kho_id = :kho AND k.so_luong_ton >= 1
                 ORDER BY l.ma_lo, k.lo_hang_id
                """).setParameter("kho", khoId).getResultList();
        List<HangChuaCoKe> kq = new ArrayList<>();
        for (Object[] r : rows) {
            BigDecimal ton = (BigDecimal) r[4];
            int trenKe = ((Number) r[5]).intValue();
            int chua = soNguyen(ton) - trenKe;
            if (chua <= 0) continue;
            kq.add(new HangChuaCoKe(((Number) r[0]).intValue(), (String) r[1], ((Number) r[2]).intValue(), (String) r[3],
                    ton, trenKe, chua, r[6] == null ? null : ((Number) r[6]).intValue(), (String) r[7]));
        }
        return kq;
    }

    /** Hàng chưa có kệ của lô ở kho với tồn lô {@code tonLo}: tồn lô − tổng sổ kệ (dòng âm tính 0), không âm. */
    public int chuaCoKe(Integer khoId, Integer loId, BigDecimal tonLo) {
        Number ke = (Number) em.createNativeQuery("""
                SELECT COALESCE(SUM(GREATEST(t.so_luong, 0)), 0) FROM ton_kho_vi_tri t JOIN vi_tri_kho v ON v.id = t.vi_tri_kho_id
                 WHERE v.kho_id = :kho AND t.lo_hang_id = :lo
                """).setParameter("kho", khoId).setParameter("lo", loId).getSingleResult();
        return Math.max(0, soNguyen(tonLo) - (ke == null ? 0 : ke.intValue()));
    }

    /** Kho đã khai báo ít nhất một kệ. */
    public boolean khoCoKe(Integer khoId) {
        return !em.createNativeQuery("SELECT 1 FROM vi_tri_kho WHERE kho_id = :kho LIMIT 1")
                .setParameter("kho", khoId).getResultList().isEmpty();
    }

    /**
     * Đưa {@code soLuong} hàng chưa có kệ của lô lên kệ {@code viTriId} cùng kho. Kệ phải đang hoạt động, còn sức chứa,
     * không đang kiểm kê. Lô chưa có kệ chính thì nhận kệ này làm kệ của lô. Lô có hàng chờ hoàn kệ thì phần xếp được
     * tính cho lệnh hoàn kệ trước ({@link #nhaHoanKe}): đây là bước "cất về kệ" của lệnh, kệ khóa kiểm kê thì chờ hoặc
     * chọn kệ khác (đặc tả kiểm kê khoanh vùng 8.2).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void xepKe(Integer khoId, Integer loId, Integer viTriId, int soLuong) {
        xepKe(khoId, loId, viTriId, soLuong, false);
    }

    /**
     * Như {@link #xepKe(Integer, Integer, Integer, int)}. {@code uuTienHoanKe}: phần xếp là hàng chờ hoàn kệ của lô (dòng
     * ở nhóm Chờ hoàn kệ màn Hàng chưa có kệ) — đóng lệnh trước; false (xếp hàng của phiếu nhập, khách trả): chỉ tính cho
     * lệnh phần vượt quá hàng chưa có kệ thường của lô.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void xepKe(Integer khoId, Integer loId, Integer viTriId, int soLuong, boolean uuTienHoanKe) {
        xepKe(khoId, loId, viTriId, soLuong, uuTienHoanKe, null);
    }

    /**
     * Như {@link #xepKe(Integer, Integer, Integer, int, boolean)}. {@code uuTienPhieuNhap}: id phiếu nhập khách trả đang
     * xếp (màn lọc theo phiếu) — lệnh giữ hàng của phiếu đó đóng trước các lệnh khác của lô, để phiếu vừa xếp hiện đã xếp.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void xepKe(Integer khoId, Integer loId, Integer viTriId, int soLuong, boolean uuTienHoanKe, Integer uuTienPhieuNhap) {
        if (soLuong <= 0) throw new CommonException(ThongDiep.of("khoVanHanh.soLuongXepKePhaiDuong"));
        guard.giuKho(khoId);
        TonKhoTheoLo ton = khoaTonLo(khoId, loId);
        ViTriKho viTri = keCuaKho(khoId, viTriId);
        guard.kiemTraNhapKe(khoId, viTriId, List.of(loId), "xếp hàng lên kệ");
        List<TonKhoViTri> dong = khoaDong(khoId, loId);
        int tongKe = dong.stream().mapToInt(t -> Math.max(0, t.getSoLuong() == null ? 0 : t.getSoLuong())).sum();
        int chuaCoKe = soNguyen(ton.getSoLuongTon()) - tongKe;
        if (soLuong > chuaCoKe) {
            throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("khoVanHanh.loChiConChuaCoKe", ton.getLoHang().getMaLo(), Math.max(0, chuaCoKe)));
        }
        int giuChua = phanBoKeService == null ? 0 : phanBoKeService.giuChuaCoKe(khoId, loId, null);
        if (giuChua > 0 && soLuong > chuaCoKe - giuChua) {
            throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("khoVanHanh.loChuaCoKeDangPhanBoNhat",
                    ton.getLoHang().getMaLo(), giuChua, Math.max(0, chuaCoKe - giuChua)));
        }
        kiemTraSucChua(viTri, soLuong);
        cong(khoId, viTri, ton.getLoHang(), ton.getLoHang().getBienTheSanPham(), BigDecimal.valueOf(soLuong));
        LoHang lo = ton.getLoHang();
        if (lo.getViTriKho() == null) {
            lo.setViTriKho(viTri);
            loHangRepository.save(lo);
        }
        nhaHoanKe(khoId, ton, soLuong, chuaCoKe - giuChua, uuTienHoanKe, uuTienPhieuNhap);
    }

    /**
     * Lô vừa xếp {@code soLuong} lên kệ, phần tính cho hàng chờ hoàn kệ của lô (lệnh cũ trước): đóng hoặc bớt lệnh, nhả
     * phần đang giữ ở so_luong_da_dat để hàng bán lại được, đẩy lại tồn lên sàn sau commit. {@code tuDo}: hàng chưa có kệ
     * xếp được trước lần xếp này (đã trừ phần phiếu nhặt giữ, gồm cả hàng chờ hoàn kệ). {@code uuTienHoanKe} false thì
     * hàng chưa có kệ thường của lô được tính trước, chỉ phần vượt mới đóng lệnh. {@code uuTienPhieuNhap}: lệnh giữ hàng
     * của phiếu nhập khách trả này đóng trước. Dòng tồn lô đã khóa ở {@link #xepKe}. Trả số đã nhả.
     */
    private int nhaHoanKe(Integer khoId, TonKhoTheoLo ton, int soLuong, int tuDo, boolean uuTienHoanKe, Integer uuTienPhieuNhap) {
        if (canhBaoRepository == null || soLuong <= 0) return 0;
        LoHang lo = ton.getLoHang();
        List<Object[]> lenh = new ArrayList<>(canhBaoRepository.khoaChoHoanKeCuaLo(khoId, lo.getId()));
        if (lenh.isEmpty()) return 0;
        if (uuTienPhieuNhap != null) {
            BigDecimal nguon = HoanKeService.nguonPhieuNhap(uuTienPhieuNhap);
            // Sắp xếp ổn định: lệnh của phiếu lên đầu, các lệnh khác giữ thứ tự cũ trước
            lenh.sort(Comparator.comparing((Object[] r) -> !(r.length > 2 && r[2] != null
                    && nguon.compareTo(new BigDecimal(r[2].toString())) == 0)));
        }
        int tongCho = 0;
        for (Object[] r : lenh) tongCho += r[1] == null ? 0 : Math.max(0, soNguyen(new BigDecimal(r[1].toString())));
        int thuong = Math.max(0, tuDo - tongCho);
        int con = Math.min(tongCho, uuTienHoanKe ? soLuong : Math.max(0, soLuong - thuong));
        if (con <= 0) return 0;
        NguoiDungAuthInfo nguoi = SecurityContextHolder.getUser();
        Integer nguoiId = nguoi != null ? nguoi.getId() : null;
        Instant bayGio = Instant.now();
        int nha = 0;
        for (Object[] r : lenh) {
            if (con == 0) break;
            Integer id = ((Number) r[0]).intValue();
            int cho = r[1] == null ? 0 : soNguyen(new BigDecimal(r[1].toString()));
            int lay = Math.min(Math.max(0, cho), con);
            if (lay >= cho) {
                canhBaoRepository.danhDauDaCatKe(id, bayGio, nguoiId);
            } else {
                canhBaoRepository.datSoChoHoanKe(id, BigDecimal.valueOf(cho - lay));
            }
            con -= lay;
            nha += lay;
        }
        if (nha > 0) {
            BigDecimal dat = ton.getSoLuongDaDat() == null ? BigDecimal.ZERO : ton.getSoLuongDaDat();
            ton.setSoLuongDaDat(dat.subtract(BigDecimal.valueOf(nha)).max(BigDecimal.ZERO));
            tonKhoTheoLoRepository.save(ton);
            if (eventPublisher != null && lo.getBienTheSanPham() != null) {
                eventPublisher.publishEvent(new InventoryRestockedEvent(this, lo.getBienTheSanPham().getId(),
                        BigDecimal.valueOf(nha), khoId));
            }
        }
        return nha;
    }

    private TonKhoTheoLo khoaTonLo(Integer khoId, Integer loId) {
        List<Integer> ids = tonKhoTheoLoRepository.findIdsByKhoAndLots(khoId, List.of(loId));
        if (ids.isEmpty()) throw new CommonException(HttpStatus.NOT_FOUND, ThongDiep.of("khoVanHanh.khoKhongCoLoDaChon"));
        TonKhoTheoLo ton = tonKhoTheoLoRepository.lockLotsForUpdateByIds(ids).get(0);
        em.refresh(ton, LockModeType.PESSIMISTIC_WRITE);
        return ton;
    }

    private ViTriKho keCuaKho(Integer khoId, Integer viTriId) {
        ViTriKho viTri = viTriKhoRepository.khoaTheoId(viTriId)
                .orElseThrow(() -> new CommonException(HttpStatus.NOT_FOUND, ThongDiep.of("khoVanHanh.keDaChonKhongTimThay")));
        if (viTri.getKho() == null || !khoId.equals(viTri.getKho().getId())) {
            throw new CommonException(HttpStatus.FORBIDDEN, ThongDiep.of("khoVanHanh.keKhongThuocKho", viTri.getMaViTri()));
        }
        String tt = viTri.getTrangThai();
        if (tt != null && !IKiemKe.KE_HOAT_DONG.equals(tt) && !IKiemKe.KE_DAY_HANG.equals(tt)) {
            throw new CommonException(HttpStatus.CONFLICT, IKiemKe.KE_KHOA_KIEM_KE.equals(tt)
                    ? ThongDiep.of("khoVanHanh.keDangKiemKe", viTri.getMaViTri())
                    : ThongDiep.of("khoVanHanh.keDangBaoTri", viTri.getMaViTri()));
        }
        return viTri;
    }

    /**
     * Kệ còn chỗ cho {@code them} sản phẩm: sức chứa − đang chứa − hàng chờ nhập (số đạt của lô đã khóa vào kệ ở phiếu
     * nhập chưa nhập kho, đã giữ chỗ từ lúc khóa lô; cùng luật với nhập kho và chuyển kệ).
     */
    private void kiemTraSucChua(ViTriKho viTri, int them) {
        Integer sucChua = viTri.getSucChuaToiDa();
        if (sucChua == null || sucChua <= 0) return;
        Integer dang = tonKhoViTriRepository.sumDangChuaByViTriId(viTri.getId());
        Long cho = chiTietPhieuNhapKhoRepository == null ? null : chiTietPhieuNhapKhoRepository.sumChoNhapTheoViTri(viTri.getId(), null);
        int dangChua = (dang == null ? 0 : dang) + (cho == null ? 0 : cho.intValue());
        if (dangChua + them > sucChua) {
            throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("khoVanHanh.keConChoCho", viTri.getMaViTri(), Math.max(0, sucChua - dangChua)));
        }
    }
}
