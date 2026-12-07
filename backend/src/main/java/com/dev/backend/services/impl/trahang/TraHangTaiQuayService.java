package com.dev.backend.services.impl.trahang;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.variables.IKiemKe;
import com.dev.backend.constant.variables.IRoleType;
import com.dev.backend.constant.variables.ITrangThaiDonBanHang;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.dto.trahang.TraHangDto;
import com.dev.backend.entities.*;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.repository.*;
import com.dev.backend.services.impl.entities.PosCatalogService;
import com.dev.backend.services.impl.kiemke.KhoaKiemKeGuard;
import com.dev.backend.utils.PublicAssetUrl;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Phần ĐỌC của trả hàng tại quầy (đặc tả BA bước 1–2): tìm hóa đơn gốc theo mã hoặc số điện thoại, dựng khối thông
 * tin đơn + bảng dòng hàng, biên bản trả. Kèm các hàm kiểm dùng chung với {@link TraHangTaiQuayTransaction} và
 * {@link DuyetTraHangService}. Không phụ thuộc hai lớp đó (tránh vòng bean).
 */
@Service
public class TraHangTaiQuayService {

    public static final String TRA_MOT_PHAN = "tra_mot_phan";
    public static final String DA_TRA_HET = "da_tra_het";
    private static final int TOI_DA_KET_QUA_TIM = 20;
    private static final int TOI_DA_GAN_DAY = 50;
    private static final int TOI_DA_LICH_SU = 200;
    /** Mốc xa nhất của danh sách Phiếu đã trả tại quầy (ngày lịch, tính cả hôm nay). */
    private static final int TOI_DA_NGAY_LICH_SU = 30;
    private static final ZoneId MUI_GIO = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired
    private EntityManager em;
    @Autowired
    private PosCatalogService posCatalogService;
    @Autowired(required = false)
    private KhoaKiemKeGuard khoaKiemKeGuard;
    @Autowired
    private PhieuTraHangRepository phieuTraHangRepository;
    @Autowired
    private ChiTietPhieuTraHangRepository chiTietRepository;
    @Autowired
    private YeuCauDuyetTraHangRepository yeuCauRepository;
    @Autowired
    private ChiTietPhieuTraHangLoRepository chiTietLoRepository;
    @Autowired
    private PhanQuyenNguoiDungKhoRepository phanQuyenNguoiDungKhoRepository;

    // ================= Bước 1: tra cứu =================

    /**
     * Tìm hóa đơn POS đã thanh toán theo mã hóa đơn (khớp đúng) hoặc số điện thoại khách (mới nhất trước, tối đa 20).
     * Không thấy → MSG-RET-01.
     */
    @Transactional(readOnly = true)
    public List<TraHangDto.DonTomTat> tim(String q, Integer khoNhanId) {
        posCatalogService.authorizeWarehouse(khoNhanId);
        String tuKhoa = q == null ? "" : q.trim();
        if (tuKhoa.isEmpty()) throw khongTimThay();
        List<DonBanHang> ds = new ArrayList<>();
        DonBanHang theoMa = em.createQuery("select d from DonBanHang d where d.soDonHang = :ma", DonBanHang.class)
                .setParameter("ma", tuKhoa.toUpperCase(Locale.ROOT)).getResultStream().findFirst().orElse(null);
        if (theoMa != null && laDonHopLe(theoMa)) {
            ds.add(theoMa);
        } else {
            String so = tuKhoa.replaceAll("[\\s.\\-]", "");
            if (so.matches("\\+?\\d{8,15}")) {
                if (so.startsWith("+84")) so = "0" + so.substring(3);
                @SuppressWarnings("unchecked")
                List<Number> ids = em.createNativeQuery("""
                        SELECT d.id FROM don_ban_hang d
                          JOIN khach_hang k ON k.id = d.khach_hang_id
                         WHERE REPLACE(REPLACE(REPLACE(k.so_dien_thoai, ' ', ''), '.', ''), '-', '') = :sdt
                           AND d.loai_chung_tu = 'don_ban_hang' AND d.trang_thai = 5
                           AND d.trang_thai_thanh_toan = 'da_thanh_toan'
                           AND EXISTS (SELECT 1 FROM pos_payment p WHERE p.don_ban_hang_id = d.id)
                         ORDER BY COALESCE(d.ngay_giao_hang, d.ngay_dat_hang) DESC, d.id DESC
                         LIMIT 20
                        """).setParameter("sdt", so).getResultList();
                for (Number id : ids) ds.add(em.find(DonBanHang.class, id.intValue()));
            }
        }
        if (ds.isEmpty()) throw khongTimThay();
        Instant bayGio = Instant.now();
        List<TraHangDto.DonTomTat> kq = new ArrayList<>();
        for (DonBanHang d : ds.subList(0, Math.min(ds.size(), TOI_DA_KET_QUA_TIM))) {
            KhachHang kh = d.getKhachHang();
            String tt = trangThaiTraHang(d.getId());
            kq.add(new TraHangDto.DonTomTat(d.getId(), d.getSoDonHang(), thanhToanLuc(d),
                    TraHangQuyTac.hanTraDen(thanhToanLuc(d)), d.getKhoXuat() == null ? null : d.getKhoXuat().getTenKho(), d.getTongCong(),
                    kh == null ? null : kh.getTenKhachHang(), kh == null ? null : TraHangQuyTac.cheSoDienThoai(kh.getSoDienThoai()),
                    tt, !DA_TRA_HET.equals(tt), TraHangQuyTac.quaHan(thanhToanLuc(d), bayGio)));
        }
        return kq;
    }

    /**
     * Hóa đơn POS đã thanh toán còn trong hạn trả (GBR-RET 03 ngày), mới nhất trước, tối đa 50: danh sách chọn nhanh
     * khi màn trả hàng chưa chọn hóa đơn. {@code moiCuaHang} = false: chỉ hóa đơn bán tại chính cửa hàng nhận;
     * true: mọi cửa hàng (trả chéo, như tìm theo mã). Hóa đơn đã trả hết vẫn trả về (conTraDuoc = false) để thu ngân
     * thấy vì sao không trả được nữa.
     */
    @Transactional(readOnly = true)
    public List<TraHangDto.DonTomTat> ganDay(Integer khoNhanId, boolean moiCuaHang) {
        posCatalogService.authorizeWarehouse(khoNhanId);
        Instant bayGio = Instant.now();
        // JPQL trên thuộc tính Instant của thực thể: cùng cách đổi múi giờ với lúc ghi, không so chuỗi giờ thô
        // Lọc "có giao dịch POS" ngay trong câu truy vấn (đơn sàn đã giao cũng hoàn thành + đã thanh toán, lọc sau
        // giới hạn số dòng thì chúng chiếm chỗ làm danh sách thiếu). Khách và kho lấy kèm, không hỏi từng đơn.
        String jpql = "select d from DonBanHang d left join fetch d.khachHang join fetch d.khoXuat k"
                + " where d.loaiChungTu = 'don_ban_hang' and d.trangThai = :hoanThanh"
                + " and d.trangThaiThanhToan = 'da_thanh_toan'"
                + " and coalesce(d.ngayGiaoHang, d.ngayDatHang) >= :tu"
                + " and exists (select 1 from PosPayment p where p.donBanHangId = d.id)"
                + (moiCuaHang ? "" : " and k.id = :kho")
                + " order by coalesce(d.ngayGiaoHang, d.ngayDatHang) desc, d.id desc";
        var query = em.createQuery(jpql, DonBanHang.class)
                .setParameter("hoanThanh", ITrangThaiDonBanHang.HOAN_THANH)
                .setParameter("tu", TraHangQuyTac.conHanTu(bayGio))
                .setMaxResults(TOI_DA_GAN_DAY);
        if (!moiCuaHang) query.setParameter("kho", khoNhanId);
        List<DonBanHang> ds = query.getResultList();
        if (ds.isEmpty()) return List.of();
        List<Integer> ids = ds.stream().map(DonBanHang::getId).toList();
        // Trạng thái trả (cột không ánh xạ trên thực thể): một truy vấn gộp
        Map<Integer, String> trangThaiTra = new HashMap<>();
        for (Object o : em.createNativeQuery("SELECT id, trang_thai_tra_hang FROM don_ban_hang WHERE id IN (:ids)")
                .setParameter("ids", ids).getResultList()) {
            Object[] r = (Object[]) o;
            trangThaiTra.put(((Number) r[0]).intValue(), r[1] == null ? null : String.valueOf(r[1]));
        }
        List<TraHangDto.DonTomTat> kq = new ArrayList<>();
        for (DonBanHang d : ds) {
            KhachHang kh = d.getKhachHang();
            String tt = trangThaiTra.get(d.getId());
            kq.add(new TraHangDto.DonTomTat(d.getId(), d.getSoDonHang(), thanhToanLuc(d),
                    TraHangQuyTac.hanTraDen(thanhToanLuc(d)), d.getKhoXuat().getTenKho(),
                    d.getTongCong(), kh == null ? null : kh.getTenKhachHang(),
                    kh == null ? null : TraHangQuyTac.cheSoDienThoai(kh.getSoDienThoai()),
                    tt, !DA_TRA_HET.equals(tt), TraHangQuyTac.quaHan(thanhToanLuc(d), bayGio)));
        }
        return kq;
    }

    /** Khối thông tin đơn gốc + bảng dòng hàng cho cửa hàng nhận {@code khoNhanId} (đặc tả BA mục V.1–V.2). */
    @Transactional(readOnly = true)
    public TraHangDto.DonGoc donGoc(Integer donId, Integer khoNhanId) {
        posCatalogService.authorizeWarehouse(khoNhanId);
        DonBanHang don = donId == null ? null : em.find(DonBanHang.class, donId);
        kiemDonHopLe(don);
        Kho khoNhan = em.find(Kho.class, khoNhanId);
        Instant bayGio = Instant.now();
        Instant thanhToan = thanhToanLuc(don);
        boolean quaHan = TraHangQuyTac.quaHan(thanhToan, bayGio);

        Map<Integer, BigDecimal> daTra = daTraTheoDong(don.getId());
        Map<Integer, BigDecimal> daHoan = daHoanTheoDong(don.getId());
        List<Integer> bienTheIds = don.getChiTietDonBanHangs().stream().map(c -> c.getBienTheSanPham().getId()).toList();
        // Đợt kiểm kê đang giữ khóa ở cửa hàng nhận: đánh dấu kệ và mã chưa nhận lại hàng Đạt được để màn báo ngay
        // (chốt chặn thật vẫn là KhoaKiemKeGuard lúc xác nhận). Đọc thường như các đường chỉ hiển thị khác.
        KhoaKiemKeGuard.TrangThaiKhoa khoa = khoaKiemKeGuard == null ? null : khoaKiemKeGuard.trangThaiHienThi(khoNhanId);
        boolean coKhoa = khoa != null && !khoa.trong();
        List<TraHangDto.Ke> ke = keCuaKho(khoNhanId);
        if (coKhoa) {
            ke = ke.stream().map(k -> new TraHangDto.Ke(k.id(), k.ma(), k.conCho(), khoa.keDangKhoaToan(k.id()))).toList();
        }
        Map<Integer, Integer> keGoiY = keGoiY(khoNhanId, don.getId(), bienTheIds, ke);
        List<TraHangDto.Dong> dong = new ArrayList<>();
        for (ChiTietDonBanHang ct : don.getChiTietDonBanHangs()) {
            BienTheSanPham bt = ct.getBienTheSanPham();
            BigDecimal tra = daTra.getOrDefault(ct.getId(), BigDecimal.ZERO);
            String anh = bt.getAnhBienThe() != null && bt.getAnhBienThe().getTepTin() != null
                    ? PublicAssetUrl.toHttps(bt.getAnhBienThe().getTepTin().getDuongDan()) : null;
            dong.add(new TraHangDto.Dong(ct.getId(), bt.getId(), bt.getMaSku(),
                    bt.getSanPham() == null ? bt.getMaSku() : bt.getSanPham().getTenSanPham(),
                    bt.getMauSac() == null ? null : bt.getMauSac().getTenMau(),
                    bt.getSize() == null ? null : bt.getSize().getTenSize(), anh,
                    ct.getSoLuongDat(), tra, ct.getSoLuongDat().subtract(tra).max(BigDecimal.ZERO), ct.getDonGia(),
                    TraHangQuyTac.donGiaThucTra(ct.getThanhTien(), ct.getTienGiamGia(), ct.getSoLuongDat()),
                    keGoiY.get(bt.getId()),
                    TraHangQuyTac.tienHoan(ct.getThanhTien(), ct.getTienGiamGia(), ct.getSoLuongDat(), tra,
                            daHoan.getOrDefault(ct.getId(), BigDecimal.ZERO), ct.getSoLuongDat().subtract(tra).max(BigDecimal.ZERO)),
                    coKhoa && khoa.danhMucDangKhoa(bt.getSanPham() == null || bt.getSanPham().getDanhMuc() == null
                            ? null : bt.getSanPham().getDanhMuc().getId())));
        }

        KhachHang kh = don.getKhachHang();
        List<TraHangDto.PhieuDaTra> daCo = phieuTraHangRepository.findByDonBanHangIdOrderByIdAsc(don.getId()).stream()
                .map(p -> new TraHangDto.PhieuDaTra(p.getId(), p.getSoPhieu(), p.getNgayTao(), p.getTongTienHoan(),
                        tenKho(p.getKhoNhanId())))
                .toList();
        return new TraHangDto.DonGoc(don.getId(), don.getSoDonHang(), thanhToan,
                TraHangQuyTac.hanTraDen(thanhToan), TraHangQuyTac.soNgayDaQua(thanhToan, bayGio), quaHan,
                don.getKhoXuat().getId(), don.getKhoXuat().getTenKho(), khoNhan.getId(), khoNhan.getTenKho(),
                !Objects.equals(don.getKhoXuat().getId(), khoNhan.getId()),
                don.getNguoiTao() == null ? null : tenNguoi(don.getNguoiTao()),
                kh == null ? null : kh.getTenKhachHang(),
                kh == null ? null : TraHangQuyTac.cheSoDienThoai(kh.getSoDienThoai()),
                don.getTongCong(), phuongThucGoc(don.getId()), trangThaiTraHang(don.getId()),
                !ke.isEmpty(), ke, dong, quaHan ? duyetHieuLuc(don.getId(), khoNhanId, bayGio) : null,
                laQuanLyCuaHang(khoNhanId), daCo);
    }

    /** Biên bản trả hàng (in 02 liên): người có quyền ở cửa hàng nhận hoặc cửa hàng bán, hoặc quản trị viên. */
    @Transactional(readOnly = true)
    public TraHangDto.PhieuChiTiet phieu(Integer id) {
        PhieuTraHang p = id == null ? null : phieuTraHangRepository.findById(id).orElse(null);
        if (p == null) throw new CommonException(HttpStatus.NOT_FOUND, ThongDiep.of("traHang.phieuKhongTonTai"));
        if (!coQuyenKho(p.getKhoNhanId()) && !coQuyenKho(p.getKhoBanId())) {
            throw new CommonException(HttpStatus.FORBIDDEN, ThongDiep.of("traHang.khongCoQuyenXemPhieu"));
        }
        return bienBan(p);
    }

    /**
     * Các phiếu trả của một đơn bán, cũ trước (cột Chứng từ liên quan ở Chi tiết đơn bán hàng). Không kiểm quyền kho
     * ở đây: màn chi tiết đơn đã kiểm phạm vi xem đơn trước khi gọi. Tên chủ tài khoản luôn bỏ (màn không hiện).
     * {@code xemTaiChinh} = false (vai trò kho, không có quyền xem biên bản ở POS): bỏ thêm ngân hàng, số tài khoản, mã
     * giao dịch và người / lý do duyệt quá hạn; vẫn giữ cách hoàn và số tiền hoàn (đã hiện ở khối tiền của đơn).
     */
    @Transactional(readOnly = true)
    public List<TraHangDto.PhieuChiTiet> phieuCuaDon(Integer donBanHangId, boolean xemTaiChinh) {
        return phieuTraHangRepository.findByDonBanHangIdOrderByIdAsc(donBanHangId).stream()
                .map(this::bienBan)
                .map(p -> anChoManDon(p, xemTaiChinh))
                .toList();
    }

    static TraHangDto.PhieuChiTiet anChoManDon(TraHangDto.PhieuChiTiet p, boolean xemTaiChinh) {
        return new TraHangDto.PhieuChiTiet(p.id(), p.soPhieu(), p.ngayTao(), p.soPhieuNhap(), p.donBanHangId(),
                p.soDonHang(), p.thanhToanLuc(), p.khoBan(), p.khoNhan(), p.traCheo(), p.khachHang(), p.soDienThoai(),
                p.nguoiLap(), p.quaHan(), xemTaiChinh ? p.nguoiDuyet() : null, xemTaiChinh ? p.lyDoDuyet() : null,
                p.phuongThucHoan(), xemTaiChinh ? p.nganHang() : null, xemTaiChinh ? p.soTaiKhoan() : null, null,
                xemTaiChinh ? p.maGiaoDich() : null, p.tongSoLuong(), p.soLuongDat(), p.soLuongLoi(),
                p.tongTienHoan(), p.ghiChu(), p.dong());
    }

    private TraHangDto.PhieuChiTiet bienBan(PhieuTraHang p) {
        DonBanHang don = em.find(DonBanHang.class, p.getDonBanHangId());
        KhachHang kh = don.getKhachHang();
        List<TraHangDto.DongPhieu> dong = new ArrayList<>();
        for (ChiTietPhieuTraHang c : chiTietRepository.findByPhieuTraHangIdOrderByIdAsc(p.getId())) {
            BienTheSanPham bt = em.find(BienTheSanPham.class, c.getBienTheSanPhamId());
            ViTriKho ke = c.getViTriKhoId() == null ? null : em.find(ViTriKho.class, c.getViTriKhoId());
            dong.add(new TraHangDto.DongPhieu(bt.getSanPham() == null ? bt.getMaSku() : bt.getSanPham().getTenSanPham(),
                    bt.getMaSku(), bt.getMauSac() == null ? null : bt.getMauSac().getTenMau(),
                    bt.getSize() == null ? null : bt.getSize().getTenSize(), c.getSoLuong(), c.getDonGiaHoan(),
                    c.getThanhTienHoan(), c.getTinhTrang(), ke == null ? null : ke.getMaViTri(), c.getLyDo(),
                    c.getNhomLoi(), c.getGhiChu()));
        }
        String soPn = p.getPhieuNhapKhoId() == null ? null
                : em.find(PhieuNhapKho.class, p.getPhieuNhapKhoId()).getSoPhieuNhap();
        NguoiDung lap = em.find(NguoiDung.class, p.getNguoiLapId());
        NguoiDung duyet = p.getNguoiDuyetId() == null ? null : em.find(NguoiDung.class, p.getNguoiDuyetId());
        return new TraHangDto.PhieuChiTiet(p.getId(), p.getSoPhieu(), p.getNgayTao(), soPn, don.getId(),
                don.getSoDonHang(), thanhToanLuc(don), tenKho(p.getKhoBanId()), tenKho(p.getKhoNhanId()),
                !Objects.equals(p.getKhoBanId(), p.getKhoNhanId()),
                kh == null ? null : kh.getTenKhachHang(), kh == null ? null : TraHangQuyTac.cheSoDienThoai(kh.getSoDienThoai()),
                lap == null ? null : tenNguoi(lap), Boolean.TRUE.equals(p.getQuaHan()),
                duyet == null ? null : tenNguoi(duyet), p.getLyDoDuyet(), p.getPhuongThucHoan(), p.getNganHang(),
                cheSoTaiKhoan(p.getSoTaiKhoan()), p.getTenChuTaiKhoan(), p.getMaGiaoDich(), p.getTongSoLuong(),
                p.getSoLuongDat(), p.getSoLuongLoi(), p.getTongTienHoan(), p.getGhiChu(), dong);
    }

    /**
     * Biên bản theo mã phiếu RET-YYYYMMDD-XXXX (khách cầm biên bản quay lại, quầy quét hoặc gõ mã vào ô tìm). Cùng
     * quyền xem với {@link #phieu(Integer)}.
     */
    @Transactional(readOnly = true)
    public TraHangDto.PhieuChiTiet phieuTheoMa(String ma) {
        String soPhieu = ma == null ? "" : ma.trim().toUpperCase(Locale.ROOT);
        PhieuTraHang p = soPhieu.isEmpty() ? null : phieuTraHangRepository.findBySoPhieu(soPhieu).orElse(null);
        if (p == null) throw new CommonException(HttpStatus.NOT_FOUND, ThongDiep.of("traHang.phieuKhongTonTai"));
        return phieu(p.getId());
    }

    // ================= Phiếu đã trả (lịch sử tại quầy) =================

    /**
     * Phiếu trả NHẬN tại cửa hàng {@code khoNhanId} (nơi chi tiền hoàn, nhập hàng Đạt), theo lịch Việt Nam:
     * <ul>
     *   <li>mốc nhanh {@code soNgay}: 1 = từ 00:00 hôm nay, 7 = hôm nay và 6 ngày trước (chặn 1–30);</li>
     *   <li>hoặc khoảng tùy chọn {@code tuNgay}–{@code denNgay} (cả hai ngày, tối đa 1 năm, không sau hôm nay) để
     *       xem phiếu cũ hơn 30 ngày.</li>
     * </ul>
     * {@code q} lọc thêm theo mã hóa đơn gốc, mã phiếu, tên khách (chứa) hoặc số điện thoại khách (khớp đủ số, như ô tìm
     * hóa đơn: không dò được số điện thoại đang che từng phần). Mới nhất trước, tối đa 200 dòng; số tổng (tiền mặt /
     * chuyển khoản) tính trên cả khoảng sau lọc để đối soát tiền chi ra. Chỉ cửa hàng đang chọn: nhân viên không xem
     * tiền hoàn của cửa hàng mình không phụ trách.
     */
    @Transactional(readOnly = true)
    public TraHangDto.LichSuPhieu lichSu(Integer khoNhanId, int soNgay, LocalDate tuNgay, LocalDate denNgay, String q) {
        posCatalogService.authorizeWarehouse(khoNhanId);
        LocalDate homNay = LocalDate.now(MUI_GIO);
        LocalDate tuLich;
        LocalDate denLich;
        if (tuNgay != null || denNgay != null) {
            if (tuNgay == null || denNgay == null) throw loiKhoangNgay("traHang.khoangNgayThieu");
            if (tuNgay.isAfter(denNgay)) throw loiKhoangNgay("traHang.khoangNgayNguoc");
            if (denNgay.isAfter(homNay)) throw loiKhoangNgay("traHang.khoangNgayTuongLai");
            if (!denNgay.isBefore(tuNgay.plusYears(1))) throw loiKhoangNgay("traHang.khoangNgayQuaDai");
            tuLich = tuNgay;
            denLich = denNgay;
        } else {
            int n = Math.max(1, Math.min(soNgay, TOI_DA_NGAY_LICH_SU));
            tuLich = homNay.minusDays(n - 1L);
            denLich = homNay;
        }
        Instant tu = tuLich.atStartOfDay(MUI_GIO).toInstant();
        Instant den = denLich.plusDays(1).atStartOfDay(MUI_GIO).toInstant();

        // Điều kiện lọc dùng chung cho danh sách và số tổng
        StringBuilder dk = new StringBuilder(" from PhieuTraHang p where p.khoNhanId = :kho"
                + " and p.ngayTao >= :tu and p.ngayTao < :den");
        Map<String, Object> thamSo = new HashMap<>();
        thamSo.put("kho", khoNhanId);
        thamSo.put("tu", tu);
        thamSo.put("den", den);
        String tuKhoa = q == null ? "" : q.trim();
        if (!tuKhoa.isEmpty()) {
            String so = tuKhoa.replaceAll("[\\s.\\-]", "");
            if (so.matches("\\+?\\d{8,15}")) {
                if (so.startsWith("+84")) so = "0" + so.substring(3);
                dk.append(" and exists (select 1 from DonBanHang d join d.khachHang k where d.id = p.donBanHangId"
                        + " and replace(replace(replace(k.soDienThoai, ' ', ''), '.', ''), '-', '') = :sdt)");
                thamSo.put("sdt", so);
            } else {
                dk.append(" and (lower(p.soPhieu) like :mau escape '!' or exists (select 1 from DonBanHang d"
                        + " left join d.khachHang k where d.id = p.donBanHangId and (lower(d.soDonHang) like :mau escape '!'"
                        + " or lower(k.tenKhachHang) like :mau escape '!')))");
                String thoat = tuKhoa.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_");
                thamSo.put("mau", "%" + thoat + "%");
            }
        }

        var truyVanDs = em.createQuery("select p" + dk + " order by p.ngayTao desc, p.id desc", PhieuTraHang.class);
        thamSo.forEach(truyVanDs::setParameter);
        List<PhieuTraHang> ds = truyVanDs.setMaxResults(TOI_DA_LICH_SU + 1).getResultList();
        boolean conNua = ds.size() > TOI_DA_LICH_SU;
        if (conNua) ds = ds.subList(0, TOI_DA_LICH_SU);

        var truyVanTong = em.createQuery("select count(p), sum(p.tongSoLuong),"
                + " sum(case when p.phuongThucHoan = :tm then p.tongTienHoan else 0 end),"
                + " sum(case when p.phuongThucHoan = :ck then p.tongTienHoan else 0 end)" + dk);
        thamSo.forEach(truyVanTong::setParameter);
        Object[] tong = (Object[]) truyVanTong
                .setParameter("tm", PhieuTraHang.HOAN_TIEN_MAT).setParameter("ck", PhieuTraHang.HOAN_CHUYEN_KHOAN)
                .getSingleResult();
        BigDecimal tienMat = soThapPhan(tong[2]);
        BigDecimal chuyenKhoan = soThapPhan(tong[3]);

        // Đơn gốc (kèm khách) và người lập: mỗi loại một truy vấn, không hỏi từng phiếu
        Map<Integer, DonBanHang> don = new HashMap<>();
        Map<Integer, String> nguoi = new HashMap<>();
        if (!ds.isEmpty()) {
            Set<Integer> donIds = new HashSet<>();
            Set<Integer> nguoiIds = new HashSet<>();
            for (PhieuTraHang p : ds) {
                donIds.add(p.getDonBanHangId());
                nguoiIds.add(p.getNguoiLapId());
            }
            em.createQuery("select d from DonBanHang d left join fetch d.khachHang where d.id in :ids", DonBanHang.class)
                    .setParameter("ids", donIds).getResultList().forEach(d -> don.put(d.getId(), d));
            em.createQuery("select n from NguoiDung n where n.id in :ids", NguoiDung.class)
                    .setParameter("ids", nguoiIds).getResultList().forEach(nd -> nguoi.put(nd.getId(), tenNguoi(nd)));
        }
        Map<Integer, String> tenKho = new HashMap<>();
        List<TraHangDto.PhieuTomTat> kq = new ArrayList<>();
        for (PhieuTraHang p : ds) {
            DonBanHang d = don.get(p.getDonBanHangId());
            KhachHang kh = d == null ? null : d.getKhachHang();
            boolean traCheo = !Objects.equals(p.getKhoBanId(), p.getKhoNhanId());
            kq.add(new TraHangDto.PhieuTomTat(p.getId(), p.getSoPhieu(), p.getNgayTao(), p.getDonBanHangId(),
                    d == null ? null : d.getSoDonHang(),
                    kh == null ? null : kh.getTenKhachHang(),
                    kh == null ? null : TraHangQuyTac.cheSoDienThoai(kh.getSoDienThoai()),
                    traCheo, traCheo ? tenKho.computeIfAbsent(p.getKhoBanId(), this::tenKho) : null,
                    Boolean.TRUE.equals(p.getQuaHan()), p.getTongSoLuong(), p.getSoLuongLoi(), p.getTongTienHoan(),
                    p.getPhuongThucHoan(), nguoi.get(p.getNguoiLapId())));
        }
        return new TraHangDto.LichSuPhieu(tu, kq, ((Number) tong[0]).longValue(), soThapPhan(tong[1]), tienMat,
                chuyenKhoan, tienMat.add(chuyenKhoan), conNua);
    }

    private static CommonException loiKhoangNgay(String khoa) {
        return new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of(khoa));
    }

    /** Tổng SUM của JPQL: null khi không có dòng, kiểu số tùy trình điều khiển. */
    private static BigDecimal soThapPhan(Object v) {
        if (v == null) return BigDecimal.ZERO;
        if (v instanceof BigDecimal b) return b;
        return new BigDecimal(v.toString());
    }

    // ================= kiểm dùng chung =================

    /** Lúc thanh toán của hóa đơn POS: ngày giao (= lúc bán tại quầy), thiếu thì ngày đặt. */
    public static Instant thanhToanLuc(DonBanHang d) {
        return d.getNgayGiaoHang() != null ? d.getNgayGiaoHang() : d.getNgayDatHang();
    }

    /** GBR-RET-01: chỉ nhận trả hóa đơn bán tại quầy đã hoàn tất thanh toán. Không đạt → MSG-RET-01. */
    public void kiemDonHopLe(DonBanHang don) {
        if (don == null || !laDonHopLe(don)) throw khongTimThay();
    }

    private boolean laDonHopLe(DonBanHang d) {
        return "don_ban_hang".equals(d.getLoaiChungTu())
                && Integer.valueOf(ITrangThaiDonBanHang.HOAN_THANH).equals(d.getTrangThai())
                && "da_thanh_toan".equals(d.getTrangThaiThanhToan())
                && d.getKhoXuat() != null
                && !em.createNativeQuery("SELECT 1 FROM pos_payment WHERE don_ban_hang_id = :id LIMIT 1")
                .setParameter("id", d.getId()).getResultList().isEmpty();
    }

    private static CommonException khongTimThay() {
        return new CommonException(HttpStatus.NOT_FOUND, ThongDiep.of("traHang.khongTimThayDon"));
    }

    public Map<Integer, BigDecimal> daTraTheoDong(Integer donId) {
        Map<Integer, BigDecimal> m = new HashMap<>();
        for (Object[] r : chiTietRepository.daTraTheoDong(donId)) m.put((Integer) r[0], (BigDecimal) r[1]);
        return m;
    }

    public Map<Integer, BigDecimal> daHoanTheoDong(Integer donId) {
        Map<Integer, BigDecimal> m = new HashMap<>();
        for (Object[] r : chiTietRepository.daHoanTheoDong(donId)) m.put((Integer) r[0], (BigDecimal) r[1]);
        return m;
    }

    public String trangThaiTraHang(Integer donId) {
        List<?> r = em.createNativeQuery("SELECT trang_thai_tra_hang FROM don_ban_hang WHERE id = :id")
                .setParameter("id", donId).getResultList();
        return r.isEmpty() || r.get(0) == null ? null : String.valueOf(r.get(0));
    }

    /**
     * Kệ đang hoạt động (kể cả kệ báo đầy — xếp kệ tự kiểm sức chứa) của kho, theo mã, kèm số còn xếp thêm được. Số
     * đang chứa tính như chốt chặn lúc xếp kệ (SoTonKeService.kiemTraSucChua) để màn hình không mở chỗ mà máy chủ chặn.
     */
    public List<TraHangDto.Ke> keCuaKho(Integer khoId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT v.id, v.ma_vi_tri, v.suc_chua_toi_da,
                       COALESCE((SELECT SUM(t.so_luong) FROM ton_kho_vi_tri t WHERE t.vi_tri_kho_id = v.id), 0)
                  FROM vi_tri_kho v
                 WHERE v.kho_id = :kho AND (v.trang_thai IS NULL OR v.trang_thai IN (:hd, :day))
                 ORDER BY v.ma_vi_tri
                """).setParameter("kho", khoId).setParameter("hd", IKiemKe.KE_HOAT_DONG)
                .setParameter("day", IKiemKe.KE_DAY_HANG).getResultList();
        return rows.stream().map(r -> new TraHangDto.Ke(((Number) r[0]).intValue(), (String) r[1],
                conCho(r[2] == null ? null : ((Number) r[2]).intValue(), ((Number) r[3]).intValue()), false)).toList();
    }

    /** Số còn xếp thêm được; null khi kệ không đặt sức chứa (cùng quy ước SoTonKeService.kiemTraSucChua). */
    static Integer conCho(Integer sucChua, int dangChua) {
        if (sucChua == null || sucChua <= 0) return null;
        return Math.max(0, sucChua - dangChua);
    }

    static boolean conChoXep(TraHangDto.Ke ke) {
        return ke != null && !ke.dangKiemKe() && (ke.conCho() == null || ke.conCho() > 0);
    }

    public Set<Integer> keHoatDongCuaKho(Integer khoId) {
        Set<Integer> s = new HashSet<>();
        keCuaKho(khoId).forEach(k -> s.add(k.id()));
        return s;
    }

    /** Kho có khai báo kệ (kho không quản lý kệ thì không bắt chọn kệ). */
    public boolean khoCoKe(Integer khoId) {
        return !em.createNativeQuery("SELECT 1 FROM vi_tri_kho WHERE kho_id = :kho LIMIT 1")
                .setParameter("kho", khoId).getResultList().isEmpty();
    }

    /**
     * Kệ chọn sẵn cho hàng Đạt theo biến thể (bienTheId → viTriId), chỉ kệ còn chỗ trong {@code ke} (kệ dùng được của
     * cửa hàng nhận):
     * <ol>
     *   <li>kệ đang chứa mã nhiều nhất;</li>
     *   <li>không có thì kệ chính của lô sẽ nhận hàng trả, theo đúng thứ tự chia lô lúc xác nhận (lô xuất sau cùng
     *   trước, TraHangTaiQuayTransaction.loConTraTheoBienThe) — kệ cũ đã bán hết thì hàng vẫn về kệ của lô.</li>
     * </ol>
     * Lúc bán hệ thống không ghi hàng lấy ở kệ nào (sổ kệ trừ theo thứ tự kệ chính của lô trước), nên đây là kệ gần
     * nhất với "kệ cũ" mà không cần lưu thêm.
     */
    private Map<Integer, Integer> keGoiY(Integer khoId, Integer donId, Collection<Integer> bienTheIds,
                                         List<TraHangDto.Ke> ke) {
        Map<Integer, Integer> m = new HashMap<>();
        if (bienTheIds.isEmpty() || ke.isEmpty()) return m;
        Map<Integer, TraHangDto.Ke> keTheoId = new HashMap<>();
        ke.forEach(k -> keTheoId.put(k.id(), k));
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT t.bien_the_san_pham_id, t.vi_tri_kho_id, SUM(t.so_luong) AS sl
                  FROM ton_kho_vi_tri t JOIN vi_tri_kho v ON v.id = t.vi_tri_kho_id
                 WHERE v.kho_id = :kho AND t.bien_the_san_pham_id IN (:bt) AND t.so_luong > 0
                 GROUP BY t.bien_the_san_pham_id, t.vi_tri_kho_id
                 ORDER BY sl DESC, t.vi_tri_kho_id
                """).setParameter("kho", khoId).setParameter("bt", bienTheIds).getResultList();
        for (Object[] r : rows) {
            int viTri = ((Number) r[1]).intValue();
            if (conChoXep(keTheoId.get(viTri))) m.putIfAbsent(((Number) r[0]).intValue(), viTri);
        }
        if (m.keySet().containsAll(bienTheIds)) return m;
        // Kệ chính của các lô đơn đã xuất còn trả được (lô xuất sau cùng trước), trừ phần đã trả các lần trước
        Map<String, BigDecimal> daTraLo = new HashMap<>();
        for (Object[] r : chiTietLoRepository.daTraTheoLo(donId)) daTraLo.put(r[0] + ":" + r[1], (BigDecimal) r[2]);
        @SuppressWarnings("unchecked")
        List<Object[]> lo = em.createNativeQuery("""
                SELECT ct.bien_the_san_pham_id, ct.lo_hang_id, SUM(ct.so_luong_xuat), MAX(ct.id) AS cuoi, l.vi_tri_kho_id
                  FROM chi_tiet_phieu_xuat_kho ct
                  JOIN phieu_xuat_kho px ON px.id = ct.phieu_xuat_kho_id
                  JOIN lo_hang l ON l.id = ct.lo_hang_id
                 WHERE px.don_ban_hang_id = :don AND px.trang_thai = 3
                 GROUP BY ct.bien_the_san_pham_id, ct.lo_hang_id, l.vi_tri_kho_id
                 ORDER BY cuoi DESC
                """).setParameter("don", donId).getResultList();
        for (Object[] r : lo) {
            int bt = ((Number) r[0]).intValue();
            if (m.containsKey(bt) || r[4] == null) continue;
            BigDecimal con = ((BigDecimal) r[2]).subtract(daTraLo.getOrDefault(bt + ":" + r[1], BigDecimal.ZERO));
            int viTri = ((Number) r[4]).intValue();
            if (con.signum() > 0 && conChoXep(keTheoId.get(viTri))) m.put(bt, viTri);
        }
        return m;
    }

    /**
     * "Quản lý cửa hàng" (Store Manager) của kho: quản trị viên, hoặc quản lý kho có phân quyền hiệu lực ở kho đó. Hệ
     * thống chưa có vai trò cửa hàng trưởng riêng.
     */
    public boolean laQuanLyCuaHang(Integer khoId) {
        NguoiDungAuthInfo u = SecurityContextHolder.getUser();
        if (u == null || u.getVaiTro() == null) return false;
        if (u.getVaiTro().contains(IRoleType.quan_tri_vien)) return true;
        return u.getVaiTro().contains(IRoleType.quan_ly_kho)
                && phanQuyenNguoiDungKhoRepository.coHieuLucTaiKho(u.getId(), khoId, Instant.now());
    }

    private boolean coQuyenKho(Integer khoId) {
        NguoiDungAuthInfo u = SecurityContextHolder.getUser();
        if (u == null) return false;
        if (u.getVaiTro() != null && u.getVaiTro().contains(IRoleType.quan_tri_vien)) return true;
        return khoId != null && phanQuyenNguoiDungKhoRepository.coHieuLucTaiKho(u.getId(), khoId, Instant.now());
    }

    private TraHangDto.DuyetHieuLuc duyetHieuLuc(Integer donId, Integer khoId, Instant bayGio) {
        NguoiDungAuthInfo u = SecurityContextHolder.getUser();
        if (u == null) return null;
        return yeuCauRepository.findByDonBanHangIdAndTrangThaiIn(donId, List.of(YeuCauDuyetTraHang.DA_DUYET)).stream()
                .filter(y -> Objects.equals(y.getKhoId(), khoId) && Objects.equals(y.getNguoiYeuCauId(), u.getId())
                        && y.getDuyetLuc() != null && y.getDuyetLuc().plus(TraHangQuyTac.HIEU_LUC_DUYET).isAfter(bayGio))
                .max(Comparator.comparing(YeuCauDuyetTraHang::getDuyetLuc))
                .map(y -> {
                    NguoiDung nd = y.getNguoiDuyetId() == null ? null : em.find(NguoiDung.class, y.getNguoiDuyetId());
                    return new TraHangDto.DuyetHieuLuc(y.getId(), nd == null ? null : tenNguoi(nd),
                            y.getDuyetLuc().plus(TraHangQuyTac.HIEU_LUC_DUYET));
                })
                .orElse(null);
    }

    /** Phương thức thanh toán gốc: CASH | PAYOS | KET_HOP (tiền mặt + QR). */
    private String phuongThucGoc(Integer donId) {
        @SuppressWarnings("unchecked")
        List<Object[]> r = em.createNativeQuery("""
                SELECT phuong_thuc, tien_mat_truoc FROM pos_payment WHERE don_ban_hang_id = :id ORDER BY id DESC LIMIT 1
                """).setParameter("id", donId).getResultList();
        if (r.isEmpty()) return null;
        String pt = String.valueOf(r.get(0)[0]);
        if ("PAYOS".equals(pt) && r.get(0)[1] != null && ((BigDecimal) r.get(0)[1]).signum() > 0) return "KET_HOP";
        return pt;
    }

    public String tenKho(Integer khoId) {
        Kho k = khoId == null ? null : em.find(Kho.class, khoId);
        return k == null ? null : k.getTenKho();
    }

    public static String tenNguoi(NguoiDung nd) {
        return nd.getHoTen() != null && !nd.getHoTen().isBlank() ? nd.getHoTen().trim() : nd.getTenDangNhap();
    }

    /** Biên bản giao khách: chỉ hiện 4 số cuối tài khoản nhận hoàn. */
    private static String cheSoTaiKhoan(String stk) {
        if (stk == null || stk.length() <= 4) return stk;
        return "•••• " + stk.substring(stk.length() - 4);
    }
}
