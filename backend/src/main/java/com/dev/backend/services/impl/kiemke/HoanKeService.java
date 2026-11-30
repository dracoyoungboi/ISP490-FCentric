package com.dev.backend.services.impl.kiemke;

import com.dev.backend.entities.BienTheSanPham;
import com.dev.backend.entities.CanhBao;
import com.dev.backend.entities.DanhSachNhatHang;
import com.dev.backend.entities.Kho;
import com.dev.backend.entities.LoHang;
import com.dev.backend.entities.PhieuNhapKho;
import com.dev.backend.entities.TonKhoTheoLo;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.repository.CanhBaoRepository;
import com.dev.backend.repository.TonKhoTheoLoRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Lệnh hoàn kệ theo đặc tả kiểm kê khoanh vùng 8.2 (dòng Hoàn kệ): hàng chờ hoàn kệ chưa nằm trong sổ kệ, cất về kệ là
 * cộng vào sổ của kệ được chọn. Khi đơn bán / phiếu chuyển kho bị hủy sau khi đã nhặt:
 * <ol>
 *   <li>bớt sổ kệ ở đúng nơi đã nhặt ({@link SoTonKeService#goKhoiKe}); tồn lô giữ nguyên nên hàng thành hàng chưa có kệ;</li>
 *   <li>giữ phần đó ở so_luong_da_dat: quầy, phân bổ nhặt, chuyển kho và tồn đẩy lên sàn đều trừ phần này, nên hàng
 *   đang ở khu đóng gói không bị bán cho tới khi được cất lại;</li>
 *   <li>ghi lệnh HOAN_KE_CHO_CAT có lô (nguong_canh_bao = id phiếu nhặt, so_luong_hien_tai = số còn chờ cất).</li>
 * </ol>
 * Cất về kệ là xếp kệ ở màn Hàng chưa có kệ ({@link SoTonKeService#xepKe}): lệnh đóng dần, phần giữ được nhả.
 * Phần không biết lô (lệnh tạo trước bản này, quét vượt phân bổ) ghi lệnh không có lô như cũ: sổ kệ không đổi, không
 * giữ hàng, cất xong chỉ cần xác nhận để đóng lệnh.
 * <p>
 * Hàng khách trả nhập bằng phiếu nhập hoàn trả từ phiếu xuất cũng đi lệnh này ({@link #lenhKhachTra}): nhập kho cộng tồn
 * lô nhưng không lên kệ nào, giữ tới khi xếp kệ. Nguồn của lệnh ở nguong_canh_bao: số dương là id phiếu nhặt, số âm là
 * −id phiếu nhập khách trả (không thêm cột).
 */
@Service
@RequiredArgsConstructor
public class HoanKeService {

    static final String LOAI = "HOAN_KE_CHO_CAT";

    /** nguong_canh_bao của lệnh giữ hàng khách trả: −id phiếu nhập (lệnh của phiếu nhặt ghi id dương). */
    public static BigDecimal nguonPhieuNhap(Integer phieuNhapId) {
        return BigDecimal.valueOf(-phieuNhapId.longValue());
    }

    /**
     * Lệnh giữ hàng khách trả vừa nhập kho (phiếu nhập hoàn trả từ phiếu xuất, kho có kệ): {@code soLuong} của lô đã cộng
     * vào tồn lô và so_luong_da_dat, chưa ghi ở kệ nào. Xếp kệ ở màn Hàng chưa có kệ đóng lệnh và nhả phần giữ
     * ({@link SoTonKeService#xepKe}). Bên gọi lưu lệnh trong giao dịch nhập kho.
     */
    public static CanhBao lenhKhachTra(PhieuNhapKho phieu, BienTheSanPham bienThe, LoHang lo, int soLuong) {
        return CanhBao.builder()
                .loaiCanhBao(LOAI)
                .bienTheSanPham(bienThe)
                .kho(phieu.getKho())
                .loHang(lo)
                .soLuongHienTai(BigDecimal.valueOf(soLuong))
                .nguongCanhBao(nguonPhieuNhap(phieu.getId()))
                .trangThai(0)
                .build();
    }

    /**
     * Một phần hàng phải cất lại. {@code keDaNhat}: [kệ → số] đã nhặt ở từng kệ, phần còn lại của {@code soLuong} nhặt ở
     * hàng chưa có kệ; null = phân bổ chưa chia kệ, không biết hàng lấy ở kệ nào.
     */
    public record PhanHoan(LoHang lo, Map<Integer, Integer> keDaNhat, int soLuong) {
    }

    private final CanhBaoRepository canhBaoRepository;
    private final TonKhoTheoLoRepository tonKhoTheoLoRepository;
    private final SoTonKeService soTonKe;
    private final KhoaKiemKeGuard guard;

    @PersistenceContext
    private EntityManager em;

    /**
     * Khóa trước cho cả lần hủy: mutex kho (chia sẻ) rồi mọi dòng tồn của các lô theo PK tăng dần — cùng thứ tự với xuất kho
     * (mutex → tồn lô → dòng kệ phiếu nhặt), gọi TRƯỚC {@link PhanBoKeService#layKeDaNhat} / cắt phân bổ / {@link #taoLenh}
     * để hai luồng không khóa chéo nhau (xuất đơn A cùng lúc sàn hủy đơn B của cùng phiếu nhặt), và các mã hàng của một lần
     * hủy không khóa lô lệch thứ tự với quầy / xuất kho.
     */
    @Transactional
    public void khoaTruoc(Integer khoId, Collection<Integer> loIds) {
        if (khoId == null || loIds == null || loIds.isEmpty()) return;
        guard.giuKho(khoId);
        List<Integer> ids = tonKhoTheoLoRepository.findIdsByKhoAndLots(khoId, new ArrayList<>(new TreeSet<>(loIds)))
                .stream().sorted().toList();
        if (!ids.isEmpty()) tonKhoTheoLoRepository.lockLotsForUpdateByIds(ids);
    }

    /**
     * Ghi lệnh hoàn kệ của một mã hàng trong giao dịch của bên gọi (hủy đơn trong phiếu nhặt, hủy phiếu chuyển kho), sau
     * khi phân bổ nhặt của phần này đã được cắt hoặc dòng kệ đã nhặt đã được lấy ra ({@link PhanBoKeService#layKeDaNhat}).
     * {@code phan}: các phần biết lô; {@code chuaRoLo}: số không biết lô. Mỗi lô một lệnh. Trả tổng số đã ghi lệnh (có lô và
     * không lô — kể cả phần lô không còn dòng tồn), để bên gọi không ghi thêm lệnh cho phần đó.
     */
    @Transactional
    public int taoLenh(DanhSachNhatHang pickList, BienTheSanPham bienThe, List<PhanHoan> phan, int chuaRoLo) {
        if (pickList == null || bienThe == null) return 0;
        Kho kho = pickList.getKhoXuat();
        int khongLo = Math.max(0, chuaRoLo);
        List<PhanHoan> locLo = phan == null ? List.of() : phan.stream()
                .filter(p -> p != null && p.lo() != null && p.lo().getId() != null && p.soLuong() > 0).toList();
        // Kho chưa khai báo kệ nào (kho không quản lý kệ): không có kệ để cất lại nên không giữ hàng — giữ thì không Xếp kệ
        // được, cũng không có phần lệch để xác nhận, hàng kẹt mãi. Như hàng khách trả vào kho không kệ: bán được ngay; chỉ
        // ghi lệnh không lô để nhắc mang hàng về chỗ cất
        boolean khoKhongKe = kho != null && !locLo.isEmpty() && !soTonKe.khoCoKe(kho.getId());
        if (khoKhongKe) khongLo += locLo.stream().mapToInt(PhanHoan::soLuong).sum();
        List<PhanHoan> coLo = khoKhongKe ? List.of() : locLo;
        int daGhi = 0;
        if (kho != null && !coLo.isEmpty()) {
            Integer khoId = kho.getId();
            guard.giuKho(khoId);
            Map<Integer, TonKhoTheoLo> ton = khoaTon(khoId, coLo);
            Map<Integer, Integer> dangCho = new HashMap<>();
            List<Object[]> choCu = ton.isEmpty() ? List.of() : canhBaoRepository.sumChoHoanKeTheoLo(khoId, new ArrayList<>(ton.keySet()));
            for (Object[] r : choCu) {
                if (r[0] != null) dangCho.put(((Number) r[0]).intValue(), r[1] == null ? 0 : SoTonKeService.soNguyen(new BigDecimal(r[1].toString())));
            }
            Map<Integer, Integer> theoLo = new LinkedHashMap<>();
            for (PhanHoan p : coLo) {
                Integer loId = p.lo().getId();
                TonKhoTheoLo t = ton.get(loId);
                if (t == null) {
                    // Lô không còn dòng tồn ở kho (dữ liệu lệch): không giữ được, ghi kiểu cũ
                    khongLo += p.soLuong();
                    continue;
                }
                soTonKe.goKhoiKe(khoId, t.getLoHang(), p.soLuong(), t.getSoLuongTon(), dangCho.getOrDefault(loId, 0), p.keDaNhat());
                dangCho.merge(loId, p.soLuong(), Integer::sum);
                theoLo.merge(loId, p.soLuong(), Integer::sum);
            }
            for (Map.Entry<Integer, Integer> e : theoLo.entrySet()) {
                TonKhoTheoLo t = ton.get(e.getKey());
                BigDecimal dat = t.getSoLuongDaDat() == null ? BigDecimal.ZERO : t.getSoLuongDaDat();
                t.setSoLuongDaDat(dat.add(BigDecimal.valueOf(e.getValue())));
                tonKhoTheoLoRepository.save(t);
                canhBaoRepository.save(lenh(pickList, bienThe, t.getLoHang(), e.getValue()));
                daGhi += e.getValue();
            }
        }
        if (khongLo > 0) canhBaoRepository.save(lenh(pickList, bienThe, null, khongLo));
        return daGhi + khongLo;
    }

    /**
     * Phần lệch của lô (tổng lệnh chờ − hàng chưa có kệ của lô, không âm) chia cho các lệnh chờ theo thứ tự cũ trước, mỗi
     * lệnh tối đa số còn chờ của nó: lệnh id → phần "Xác nhận đã cất" nhả được ở lệnh đó. {@code lenh}: [id, số còn chờ]
     * của mọi lệnh chờ có lô của lô, cũ trước. Lệnh không có phần lệch không có trong kết quả. Màn Hàng chưa có kệ hiện đúng
     * phần này ({@link #phanLech}) và {@link #dongPhanLech} nhả đúng phần này, bấm dòng nào trước cũng vậy.
     */
    static Map<Integer, Integer> chiaLech(List<int[]> lenh, int chuaCoKe) {
        int tongCho = lenh.stream().mapToInt(l -> Math.max(0, l[1])).sum();
        int con = Math.max(0, tongCho - Math.max(0, chuaCoKe));
        Map<Integer, Integer> kq = new LinkedHashMap<>();
        for (int[] l : lenh) {
            if (con <= 0) break;
            int lay = Math.min(Math.max(0, l[1]), con);
            if (lay > 0) kq.put(l[0], lay);
            con -= lay;
        }
        return kq;
    }

    /**
     * Phần lệch của các lệnh chờ có lô của các lô ở kho ({@link #chiaLech}), cho khối nhắc lệnh hoàn kệ cũ ở màn Hàng chưa
     * có kệ: lệnh có lô chỉ hiện khi có phần lệch, ghi đúng số đó. Đọc thường, không khóa (chỉ để hiện; bấm xác nhận thì
     * {@link #dongPhanLech} tính lại trên dòng đã khóa).
     */
    @Transactional(readOnly = true)
    public Map<Integer, Integer> phanLech(Integer khoId, Collection<Integer> loIds) {
        if (khoId == null || loIds == null || loIds.isEmpty() || em == null) return Map.of();
        List<Integer> lo = new ArrayList<>(new TreeSet<>(loIds));
        @SuppressWarnings("unchecked")
        List<Object[]> dongLenh = em.createNativeQuery("""
                SELECT id, lo_hang_id, so_luong_hien_tai FROM canh_bao
                 WHERE kho_id = :kho AND loai_canh_bao = 'HOAN_KE_CHO_CAT' AND trang_thai = 0 AND lo_hang_id IN (:lo)
                 ORDER BY id
                """).setParameter("kho", khoId).setParameter("lo", lo).getResultList();
        @SuppressWarnings("unchecked")
        List<Object[]> dongTon = em.createNativeQuery("""
                SELECT t.lo_hang_id, t.so_luong_ton,
                       COALESCE((SELECT SUM(GREATEST(tv.so_luong, 0)) FROM ton_kho_vi_tri tv JOIN vi_tri_kho v ON v.id = tv.vi_tri_kho_id
                                  WHERE v.kho_id = t.kho_id AND tv.lo_hang_id = t.lo_hang_id), 0)
                  FROM ton_kho_theo_lo t
                 WHERE t.kho_id = :kho AND t.lo_hang_id IN (:lo)
                """).setParameter("kho", khoId).setParameter("lo", lo).getResultList();
        Map<Integer, Integer> chuaCoKe = new HashMap<>();
        for (Object[] r : dongTon) {
            int ton = r[1] == null ? 0 : SoTonKeService.soNguyen(new BigDecimal(r[1].toString()));
            chuaCoKe.put(((Number) r[0]).intValue(), Math.max(0, ton - ((Number) r[2]).intValue()));
        }
        Map<Integer, List<int[]>> theoLo = new LinkedHashMap<>();
        for (Object[] r : dongLenh) {
            int cho = r[2] == null ? 0 : SoTonKeService.soNguyen(new BigDecimal(r[2].toString()));
            theoLo.computeIfAbsent(((Number) r[1]).intValue(), k -> new ArrayList<>()).add(new int[]{((Number) r[0]).intValue(), cho});
        }
        Map<Integer, Integer> kq = new HashMap<>();
        theoLo.forEach((loId, ds) -> kq.putAll(chiaLech(ds, chuaCoKe.getOrDefault(loId, 0))));
        return kq;
    }

    /**
     * Đóng tay phần lệch của lệnh có lô: lô không còn đủ hàng chưa có kệ cho các lệnh đang chờ (sổ kệ / tồn lô bị sửa ở nơi
     * khác), phần thiếu không xếp kệ được nữa nên lệnh bớt (hoặc đóng) đúng phần lệch chia cho lệnh này ({@link #chiaLech})
     * và nhả phần giữ tương ứng. Lô còn đủ hàng chưa có kệ thì phải cất bằng Xếp kệ: từ chối. Trả số đã nhả.
     * Bên gọi chạy ở READ COMMITTED (NhatHangServiceImpl.xacNhanHoanKe): sau khi khóa dòng tồn lô, sổ kệ đọc thường là số
     * mới nhất (mọi luồng ghi sổ kệ của lô khóa dòng tồn lô trước); lệnh của lô khóa và đọc lại, không dùng số đọc lúc mở.
     */
    @Transactional
    public int dongPhanLech(CanhBao cb, Integer nguoiId) {
        Integer khoId = cb.getKho().getId();
        LoHang lo = cb.getLoHang();
        guard.giuKho(khoId);
        Map<Integer, TonKhoTheoLo> ton = khoaTon(khoId, List.of(new PhanHoan(lo, null, 1)));
        TonKhoTheoLo t = ton.get(lo.getId());
        int chuaCoKe = t == null ? 0 : soTonKe.chuaCoKe(khoId, lo.getId(), t.getSoLuongTon());
        // Lệnh chờ của lô, khóa dòng, số mới nhất, cũ trước
        List<int[]> lenh = new ArrayList<>();
        for (Object[] r : canhBaoRepository.khoaChoHoanKeCuaLo(khoId, lo.getId())) {
            lenh.add(new int[]{((Number) r[0]).intValue(), r[1] == null ? 0 : SoTonKeService.soNguyen(new BigDecimal(r[1].toString()))});
        }
        int[] cuaLenh = lenh.stream().filter(l -> l[0] == cb.getId()).findFirst().orElse(null);
        if (cuaLenh == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nhiemVuHoanKeDaXacNhan"), HttpStatus.CONFLICT, null);
        }
        int nha = chiaLech(lenh, chuaCoKe).getOrDefault(cb.getId(), 0);
        if (nha <= 0) {
            throw new CommonException(ThongDiep.of("khoVanHanh.lenhHoanKeCatBangXepKe", lo.getMaLo()), HttpStatus.CONFLICT, null);
        }
        int cho = cuaLenh[1];
        int doi = nha >= cho
                ? canhBaoRepository.danhDauDaCatKe(cb.getId(), Instant.now(), nguoiId)
                : canhBaoRepository.datSoChoHoanKe(cb.getId(), BigDecimal.valueOf(cho - nha));
        if (doi == 0) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nhiemVuHoanKeDaXacNhan"), HttpStatus.CONFLICT, null);
        }
        if (t != null && nha > 0) {
            BigDecimal dat = t.getSoLuongDaDat() == null ? BigDecimal.ZERO : t.getSoLuongDaDat();
            t.setSoLuongDaDat(dat.subtract(BigDecimal.valueOf(nha)).max(BigDecimal.ZERO));
            tonKhoTheoLoRepository.save(t);
        }
        return nha;
    }

    /** Lệnh chờ cất kệ (trang_thai mặc định 0 ở CSDL). {@code lo} null: lệnh không có lô (sổ kệ không đổi). */
    static CanhBao lenh(DanhSachNhatHang pickList, BienTheSanPham bienThe, LoHang lo, int soLuong) {
        return CanhBao.builder()
                .loaiCanhBao(LOAI)
                .bienTheSanPham(bienThe)
                .kho(pickList.getKhoXuat())
                .loHang(lo)
                .soLuongHienTai(BigDecimal.valueOf(soLuong))
                .nguongCanhBao(BigDecimal.valueOf(pickList.getId()))
                .trangThai(0)
                .build();
    }

    /** Khóa dòng tồn của các lô ở kho theo PK tăng dần (cùng thứ tự mọi luồng ghi tồn), nạp lại số mới nhất. */
    private Map<Integer, TonKhoTheoLo> khoaTon(Integer khoId, List<PhanHoan> coLo) {
        List<Integer> loIds = new ArrayList<>(new TreeSet<>(coLo.stream().map(p -> p.lo().getId()).toList()));
        List<Integer> ids = tonKhoTheoLoRepository.findIdsByKhoAndLots(khoId, loIds).stream().sorted().toList();
        Map<Integer, TonKhoTheoLo> kq = new HashMap<>();
        if (ids.isEmpty()) return kq;
        for (TonKhoTheoLo t : tonKhoTheoLoRepository.lockLotsForUpdateByIds(ids)) {
            if (em != null) em.refresh(t, LockModeType.PESSIMISTIC_WRITE);
            kq.put(t.getLoHang().getId(), t);
        }
        return kq;
    }
}
