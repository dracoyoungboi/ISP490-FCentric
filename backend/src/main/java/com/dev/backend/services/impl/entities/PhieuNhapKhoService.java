package com.dev.backend.services.impl.entities;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.enums.TrangThaiPhieuNhap;
import com.dev.backend.constant.variables.IRoleType;
import com.dev.backend.dto.request.ChiTietPhieuNhapKhoCreating;
import com.dev.backend.dto.request.KhaiBaoLoRequest;
import com.dev.backend.dto.request.PhieuNhapKhoCreating;
import com.dev.backend.dto.response.customize.ChiTietLoiLoHangDto;
import com.dev.backend.dto.response.customize.LoHangKhaiBaoDto;
import com.dev.backend.dto.response.entities.ChiTietPhieuNhapKhoDto;
import com.dev.backend.dto.response.entities.PhieuNhapKhoItemDto;
import com.dev.backend.entities.*;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.repository.*;
import com.dev.backend.services.impl.BaseServiceImpl;
import com.dev.backend.dto.request.LyDoHuyRequest;
import com.dev.backend.services.impl.multitable.DieuHanhHeThongServiceImpl;
import com.dev.backend.utils.KhoDangChon;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.dev.backend.constant.variables.IHanhDong;
import com.dev.backend.constant.variables.ITable;
import com.dev.backend.event.InventoryRestockedEvent;
import com.dev.backend.utils.SauCommit;
import com.dev.backend.services.impl.kiemke.HoanKeService;
import com.dev.backend.services.impl.kiemke.KhoaKiemKeGuard;
import org.springframework.http.HttpStatus;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.i18n.LoiChungException;

@Service
public class PhieuNhapKhoService extends BaseServiceImpl<PhieuNhapKho, Integer> {
    @Autowired
    private EntityManager entityManager;

    /** Liên kết có thể trống trên phiếu nhập: phiếu nhập chuyển kho, khách trả tại quầy không có đơn mua / nhà cung cấp. */
    private static final java.util.Set<String> LIEN_KET_CO_THE_TRONG = java.util.Set.of("donMuaHang", "nhaCungCap");

    /**
     * Bộ lọc danh sách nối đơn mua / nhà cung cấp bằng LEFT JOIN (dùng lại một phép nối cho mọi điều kiện): nối ngầm của
     * bộ lọc chung là INNER JOIN, nên gõ từ khóa ở ô tìm (số phiếu HOẶC số đơn mua) làm rơi mọi phiếu không có đơn mua dù
     * số phiếu khớp.
     */
    @Override
    protected jakarta.persistence.criteria.Path<?> getFieldPath(jakarta.persistence.criteria.Root<PhieuNhapKho> root, String fieldName) {
        String[] parts = fieldName.split("\\.");
        if (parts.length < 2 || !LIEN_KET_CO_THE_TRONG.contains(parts[0])) return super.getFieldPath(root, fieldName);
        jakarta.persistence.criteria.Join<?, ?> noi = root.getJoins().stream()
                .filter(j -> j.getAttribute().getName().equals(parts[0]) && j.getJoinType() == jakarta.persistence.criteria.JoinType.LEFT)
                .findFirst()
                .orElseGet(() -> root.join(parts[0], jakarta.persistence.criteria.JoinType.LEFT));
        jakarta.persistence.criteria.Path<?> path = noi.get(parts[1]);
        for (int i = 2; i < parts.length; i++) path = path.get(parts[i]);
        return path;
    }

    @Autowired
    private DonMuaHangRepository donMuaHangRepository;

    /** Thông báo M6 (hủy biên bản) / M7 (đơn mua nhận đủ); test dựng tay không có thì bỏ qua. */
    @Autowired(required = false)
    private ThongBaoMuaHangService thongBaoMuaHangService;

    @Autowired(required = false)
    private ThongBaoXuatKhoService thongBaoXuatKhoService;

    @Autowired
    private ChiTietPhieuNhapKhoRepository chiTietPhieuNhapKhoRepository;

    @Autowired
    private LoHangRepository loHangRepository;

    @Autowired
    private TonKhoTheoLoRepository tonKhoTheoLoRepository;

    @Autowired
    private NguoiDungRepository nguoiDungRepository;

    @Autowired
    private LichSuGiaoDichKhoRepository lichSuGiaoDichKhoRepository;

    @Autowired
    private ChiTietDonMuaHangRepository chiTietDonMuaHangRepository;

    @Autowired
    private PhieuXuatKhoRepository phieuXuatKhoRepository;

    @Autowired
    private SanPhamQuanAoService sanPhamQuanAoService;

    @Autowired
    private DonBanHangRepository donBanHangRepository;

    @Autowired
    private ViTriKhoRepository viTriKhoRepository;

    @Autowired
    private TonKhoViTriRepository tonKhoViTriRepository;

    /** Chốt chặn của kiểm kê khoanh vùng; null khi unit test dựng tay. */
    @Autowired(required = false)
    private KhoaKiemKeGuard khoaKiemKeGuard;

    @Autowired
    private BienBanTraHangNccRepository bienBanTraHangNccRepository;

    @Autowired
    private LichSuThayDoiService lichSuThayDoiService;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private ChiTietLoiLoHangRepository chiTietLoiLoHangRepository;

    /** Kệ của lô xếp nhiều kệ; null khi unit test dựng tay (khi đó lô chỉ một kệ như trước). */
    @Autowired(required = false)
    private LoHangKeNhapRepository loHangKeNhapRepository;

    /** Kệ người nhận chọn khi khách trả tại quầy (phiếu nhập PN-RET của quầy); null khi unit test dựng tay. */
    @Autowired(required = false)
    private PhieuTraHangRepository phieuTraHangRepository;

    @Autowired(required = false)
    private ChiTietPhieuTraHangRepository chiTietPhieuTraHangRepository;

    /**
     * Lệnh hoàn kệ giữ hàng khách trả chờ xếp kệ (phiếu nhập hoàn trả từ phiếu xuất vào kho có kệ); null khi unit test
     * dựng tay — khi đó nhập như kho không có kệ (không giữ hàng).
     */
    @Autowired(required = false)
    private CanhBaoRepository canhBaoRepository;

    @Autowired
    private ChiTietTraHangNccRepository chiTietTraHangNccRepository;

    @Autowired
    private MaVachNhaCungCapRepository maVachNhaCungCapRepository;

    @Autowired
    private CauHinhHeThongRepository cauHinhHeThongRepository;

    @Autowired
    private com.dev.backend.services.BienBanTraHangService bienBanTraHangService;

    @Autowired
    private TemSanPhamService temSanPhamService;

    /** Ngày sản xuất so theo lịch Việt Nam (FE gửi nửa đêm UTC của ngày được chọn). */
    private static final ZoneId MUI_GIO_VN = ZoneId.of("Asia/Ho_Chi_Minh");

    /**
     * Ngày sản xuất sớm nhất được nhận: chỉ để chặn dữ liệu nhập nhầm (vd. máy quét gõ mã kệ vào ô ngày thành năm 0102),
     * không phải quy tắc nghiệp vụ.
     */
    private static final LocalDate NSX_SOM_NHAT = LocalDate.of(2000, 1, 1);

    /** Đơn mua đã nhận đủ (constants/donMuaHang.js: 5 = "Đã nhận đủ"; 4 là "Không chấp nhận báo giá"). */
    private static final int DON_MUA_DA_NHAN_DU = 5;
    /** Đơn mua đang vận chuyển (đã chấp nhận báo giá, chờ nhận hàng). */
    private static final int DON_MUA_DANG_VAN_CHUYEN = 3;

    /**
     * Đơn mua còn nhận hàng (tạo phiếu nhập) được: chỉ đang vận chuyển (3). Đã nhận đủ (5): mọi dòng đã hết còn thiếu,
     * không còn gì để nhập nên 409 "đã nhận đủ" ngay, không để người dùng chọn hàng rồi mới báo vượt. Đã đóng nhận thiếu
     * (6) / đã hủy (7) — DonMuaHangService.ketThucDon — thì 409 "không nhập thêm được"; trạng thái khác 400 như trước.
     * Chỉ kiểm lúc tạo phiếu: phiếu nháp tạo khi đơn còn chờ hàng vẫn nhập kho theo kiểm tra vượt số đặt.
     */
    private static void kiemTraDonConNhanHang(DonMuaHang don, Integer trangThai) {
        ThongDiep cauKetThuc = cauDonDaKetThuc(don, trangThai);
        if (cauKetThuc != null) {
            throw new CommonException(HttpStatus.CONFLICT, cauKetThuc);
        }
        if (Objects.equals(trangThai, DON_MUA_DA_NHAN_DU)) {
            throw new CommonException(HttpStatus.CONFLICT, don.getSoDonMua() == null || don.getSoDonMua().isBlank()
                    ? ThongDiep.of("chungTuKho.donMuaNayDaNhanDu")
                    : ThongDiep.of("chungTuKho.donMuaDaNhanDu", don.getSoDonMua()));
        }
        if (trangThai == null || trangThai != DON_MUA_DANG_VAN_CHUYEN) {
            throw new CommonException(HttpStatus.BAD_REQUEST,
                    ThongDiep.of("chungTuKho.donMuaKhongChoNhanHang", don.getSoDonMua()));
        }
    }

    /** Câu báo khi đơn mua đã đóng (6) / đã hủy (7): không tạo phiếu nhập, không nhập kho thêm. Trạng thái khác: null. */
    private static ThongDiep cauDonDaKetThuc(DonMuaHang don, Integer trangThai) {
        boolean daDong = Objects.equals(trangThai, DonMuaHangService.TRANG_THAI_DA_DONG);
        boolean daHuy = !daDong && Objects.equals(trangThai, DonMuaHangService.TRANG_THAI_DA_HUY);
        if (!daDong && !daHuy) return null;
        if (don == null || don.getSoDonMua() == null || don.getSoDonMua().isBlank()) {
            return daDong ? ThongDiep.of("chungTuKho.donMuaNayDaDong") : ThongDiep.of("chungTuKho.donMuaNayDaHuy");
        }
        return daDong ? ThongDiep.of("chungTuKho.donMuaDaDong", don.getSoDonMua()) : ThongDiep.of("chungTuKho.donMuaDaHuy", don.getSoDonMua());
    }

    /**
     * Khóa dòng đơn mua (SELECT … FOR UPDATE) và nạp lại từ CSDL. Chỉ gọi SAU khi đã khóa các dòng đơn
     * (khoaTheoDonMua): cùng thứ tự với DonMuaHangService.ketThucDon (dòng đơn trước, đơn sau) nên không vòng chờ; đơn
     * vừa được đóng / hủy ở giao dịch khác thì thấy trạng thái mới thay vì bản đã nạp trước khi chờ khóa.
     */
    private void khoaVaNapLaiDonMua(DonMuaHang don) {
        entityManager.refresh(don, LockModeType.PESSIMISTIC_WRITE);
    }

    /** Số phiếu Nháp đang giữ nêu tối đa trong câu báo tạo phiếu vượt phần còn lại. */
    private static final int SO_PHIEU_GIU_TOI_DA_TRONG_CAU = 5;

    /** Tên trạng thái lô trong câu báo. */
    private static Object tenTrangThaiLo(String trangThai) {
        if ("HOAT_DONG".equals(trangThai)) return ThongDiep.of("chungTuKho.ttLoHoatDong");
        if ("TAM_KHOA".equals(trangThai)) return ThongDiep.of("chungTuKho.ttLoTamKhoa");
        return trangThai == null || trangThai.isBlank() ? ThongDiep.of("chungTuKho.ttLoKhongXacDinh") : trangThai;
    }

    @Override
    protected EntityManager getEntityManager() {
        return entityManager;
    }

    public PhieuNhapKhoService(PhieuNhapKhoRepository repository) {
        super(repository);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PhieuNhapKho createDraft(PhieuNhapKhoCreating request) {
        // Lỗi dữ liệu gửi lên / không đúng kho là lỗi nghiệp vụ (4xx có câu tiếng Việt), không phải lỗi máy chủ
        if (request.getDonMuaHangId() == null) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.chuaChonDonMua"));
        }
        if (request.getChiTietPhieuNhapKhos() == null
                || request.getChiTietPhieuNhapKhos().isEmpty()) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.dsSanPhamNhapRong"));
        }

        // Mỗi dòng: có biến thể, số lượng nguyên dương; mỗi biến thể một dòng (hai dòng cùng biến thể làm phiếu giữ
        // gấp đôi phần còn lại của đơn mà chỉ nhập được một dòng)
        java.util.Set<Integer> bienTheDaCo = new java.util.HashSet<>();
        for (ChiTietPhieuNhapKhoCreating dong : request.getChiTietPhieuNhapKhos()) {
            if (dong == null || dong.getBienTheSanPhamId() == null) {
                throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.dongNhapThieuBienThe"));
            }
            if (dong.getSoLuongDuKienNhap() != null && dong.getSoLuongDuKienNhap().stripTrailingZeros().scale() > 0) {
                throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.soLuongNhapNguyen"));
            }
            if (!bienTheDaCo.add(dong.getBienTheSanPhamId())) {
                throw new CommonException(HttpStatus.BAD_REQUEST,
                        ThongDiep.of("chungTuKho.bienTheHaiDong", dong.getBienTheSanPhamId()));
            }
        }

        DonMuaHang donMuaHang = donMuaHangRepository.findById(request.getDonMuaHangId())
                .orElseThrow(() -> new CommonException(HttpStatus.NOT_FOUND, ThongDiep.of("chungTuKho.donMuaKhongTimThay")));
        kiemTraDonConNhanHang(donMuaHang, donMuaHang.getTrangThai());
        var currentUser = SecurityContextHolder.getUser();
        boolean isAdmin = currentUser.getVaiTro().contains(IRoleType.quan_tri_vien);
        Integer currentKhoId = SecurityContextHolder.getKhoId();
        if (!isAdmin) {
            if (currentKhoId == null) {
                throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.chuaChonKhoLamViec"));
            }

            if (donMuaHang.getKhoNhap() == null
                    || !donMuaHang.getKhoNhap().getId().equals(currentKhoId)) {
                throw new CommonException(HttpStatus.FORBIDDEN, donMuaHang.getKhoNhap() != null
                        ? ThongDiep.of("chungTuKho.donMuaNhapVeKho", donMuaHang.getSoDonMua(), donMuaHang.getKhoNhap().getTenKho())
                        : ThongDiep.of("chungTuKho.donMuaNhapVeKhoKhac", donMuaHang.getSoDonMua()));
            }
        }

        // Khóa các dòng đơn mua: hai phiếu tạo cùng lúc cho một đơn không cùng giữ phần còn lại
        chiTietDonMuaHangRepository.khoaTheoDonMua(donMuaHang.getId());
        // Rồi khóa đơn, kiểm lại trạng thái: đơn vừa được đóng / hủy trong lúc chờ khóa thì không tạo phiếu nháp (ketThucDon
        // chỉ chặn phiếu nháp đã có trước khi nó khóa)
        khoaVaNapLaiDonMua(donMuaHang);
        kiemTraDonConNhanHang(donMuaHang, donMuaHang.getTrangThai());

        int retry = 0;
        int maxRetry = 5;
        while (true) {
            try {
                PhieuNhapKho phieuNhapKho = PhieuNhapKho.builder()
                        .soPhieuNhap(generateSoPhieu())
                        .donMuaHang(donMuaHang)
                        .nhaCungCap(donMuaHang.getNhaCungCap())
                        .ngayNhap(null)
                        .kho(donMuaHang.getKhoNhap())
                        .ghiChu(request.getGhiChu())
                        .trangThai(TrangThaiPhieuNhap.DRAFT.getValue())
                        .tongTien(BigDecimal.ZERO)
                        .build();

                phieuNhapKho = repository.save(phieuNhapKho);

                BigDecimal tongTien = BigDecimal.ZERO;
                for (ChiTietPhieuNhapKhoCreating item : request.getChiTietPhieuNhapKhos()) {
                    ChiTietDonMuaHang ctPo = donMuaHang.getChiTietDonMuaHangs().stream()
                            .filter(poItem ->
                                    poItem.getBienTheSanPham().getId()
                                            .equals(item.getBienTheSanPhamId())
                            )
                            .findFirst()
                            .orElseThrow(() ->
                                    new CommonException(HttpStatus.BAD_REQUEST,
                                            ThongDiep.of("chungTuKho.bienTheKhongCoTrongDonMua", item.getBienTheSanPhamId(), donMuaHang.getSoDonMua()))
                            );

                    BigDecimal soLuongNhap = item.getSoLuongDuKienNhap();
                    if (soLuongNhap == null
                            || soLuongNhap.compareTo(BigDecimal.ZERO) <= 0) {
                        throw new CommonException(HttpStatus.BAD_REQUEST,
                                ThongDiep.of("chungTuKho.soLuongNhapCuaSkuPhaiDuong", ctPo.getBienTheSanPham().getMaSku()));
                    }
                    BigDecimal soLuongDat = ctPo.getSoLuongDat();
                    BigDecimal soLuongDaNhan =
                            ctPo.getSoLuongDaNhan() != null
                                    ? ctPo.getSoLuongDaNhan()
                                    : BigDecimal.ZERO;
                    // Phiếu Nháp khác của cùng đơn đã giữ một phần (chưa nhập kho nên chưa vào "đã nhận")
                    BigDecimal daGiu = chiTietPhieuNhapKhoRepository.sumDuKienPhieuNhapCungDon(
                            donMuaHang.getId(), ctPo.getBienTheSanPham().getId());
                    if (daGiu == null) daGiu = BigDecimal.ZERO;
                    // "Đã nhận" gồm cả hàng lỗi đã chốt trừ tiền (không giao nữa): còn lại = đặt − đã nhận − đang giữ
                    BigDecimal soLuongConLai =
                            soLuongDat.subtract(soLuongDaNhan).subtract(daGiu);
                    if (soLuongNhap.compareTo(soLuongConLai) > 0) {
                        // Nêu số phiếu Nháp đang giữ để người dùng mở phiếu đó kiểm đếm tiếp thay vì tạo phiếu mới
                        String maSku = ctPo.getBienTheSanPham().getMaSku();
                        String conLai = soLuongConLai.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString();
                        ThongDiep cauVuot = ThongDiep.of("chungTuKho.nhapVuotConLai", maSku, conLai);
                        if (daGiu.signum() > 0) {
                            List<String> dsPhieu = chiTietPhieuNhapKhoRepository.soPhieuNhapGiuCungDon(
                                    donMuaHang.getId(), ctPo.getBienTheSanPham().getId());
                            String soDaGiu = daGiu.stripTrailingZeros().toPlainString();
                            if (dsPhieu == null || dsPhieu.isEmpty()) {
                                cauVuot = ThongDiep.of("chungTuKho.nhapVuotConLaiPhieuKhacGiu", maSku, conLai, soDaGiu);
                            } else {
                                String tenPhieu = dsPhieu.size() <= SO_PHIEU_GIU_TOI_DA_TRONG_CAU ? String.join(", ", dsPhieu)
                                        : String.join(", ", dsPhieu.subList(0, SO_PHIEU_GIU_TOI_DA_TRONG_CAU)) + "…";
                                cauVuot = ThongDiep.of("chungTuKho.nhapVuotConLaiPhieuGiu", maSku, conLai, tenPhieu, soDaGiu);
                            }
                        }
                        throw new CommonException(HttpStatus.BAD_REQUEST, cauVuot);
                    }
                    ChiTietPhieuNhapKho ct = ChiTietPhieuNhapKho.builder()
                            .phieuNhapKho(phieuNhapKho)
                            .bienTheSanPham(ctPo.getBienTheSanPham())
                            .soLuongNhap(soLuongNhap)
                            .donGia(ctPo.getDonGia())
                            .loHang(null)
                            .build();
                    chiTietPhieuNhapKhoRepository.save(ct);
                    tongTien = tongTien.add(
                            ctPo.getDonGia().multiply(soLuongNhap)
                    );
                }
                phieuNhapKho.setTongTien(tongTien);
                repository.save(phieuNhapKho);
                return phieuNhapKho;
            } catch (org.springframework.dao.DataIntegrityViolationException ex) {
                if (isDuplicateSoPhieu(ex) && retry < maxRetry) {
                    retry++;
                    continue;
                }
                throw ex;
            }
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void completePhieuNhap(Integer phieuNhapKhoId, Integer nguoiNhapId) {
        // Khóa dòng phiếu trước tiên: hai người bấm nhập kho cùng lúc thì người sau thấy phiếu đã hoàn tất
        PhieuNhapKho phieu = ((PhieuNhapKhoRepository) repository).khoaTheoId(phieuNhapKhoId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.phieuNhapKhongTimThay")));

        KhoDangChon.kiemTra(phieu.getKho(), "Phiếu nhập " + phieu.getSoPhieuNhap());
        // Phiếu nhập của luồng chuyển kho chỉ lập và hoàn tất ở màn Nhận hàng của phiếu chuyển (trừ kho trung chuyển, chốt
        // phiếu chuyển). Hoàn tất ở đây sẽ cộng hàng mà không trừ trung chuyển, phiếu chuyển còn nhận được lần nữa.
        if (phieu.getPhieuChuyenKho() != null) {
            throw new CommonException(ThongDiep.of("chungTuKho.phieuNhapChuyenKhoNhanOManChuyen"));
        }

        if (phieu.getTrangThai() != 0) {
            throw new CommonException(ThongDiep.of("chungTuKho.phieuKhongTheNhapKho"));
        }
        // Khóa các dòng đơn mua trước khi đọc số "đã nhận" (hai phiếu của cùng đơn nhập kho cùng lúc), rồi khóa đơn và
        // đọc lại trạng thái: đơn đã đóng (nhận thiếu) / đã hủy thì không nhập thêm
        if (phieu.getDonMuaHang() != null) {
            chiTietDonMuaHangRepository.khoaTheoDonMua(phieu.getDonMuaHang().getId());
            khoaVaNapLaiDonMua(phieu.getDonMuaHang());
            ThongDiep cauKetThuc = cauDonDaKetThuc(phieu.getDonMuaHang(), phieu.getDonMuaHang().getTrangThai());
            if (cauKetThuc != null) {
                throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("chungTuKho.cauKemHuyPhieuNhapNhap", cauKetThuc));
            }
        }

        List<ChiTietPhieuNhapKho> danhSachNhapTheoLo = chiTietPhieuNhapKhoRepository.findAllByPhieuNhapKhoIdAndCoLo(phieuNhapKhoId);
        // Lô xếp nhiều kệ: hàng đạt lên từng kệ theo lo_hang_ke_nhap thay vì cả lô lên kệ chính
        Map<Integer, List<LoHangKeNhap>> keNhapTheoLo = keNhapTheoLo(danhSachNhapTheoLo.stream()
                .map(ct -> ct.getLoHang().getId()).distinct().toList());

        // 0. Phiếu từ đơn mua: tồn kho cộng theo số trên dòng phiếu, còn kiểm đủ và "đã nhận" của đơn tính theo số trên lô.
        // Khóa lô luôn ghi hai số bằng nhau; lô tạo trước khi có kiểm đếm có thể lệch hoặc đã Hoạt động khi phiếu còn nháp,
        // nhập tiếp sẽ cộng tồn khác số đơn mua ghi nhận. Phiếu hoàn trả dùng lô thật đã xuất (số trên lô là số nhập ban đầu)
        // nên không kiểm ở đây.
        if (phieu.getDonMuaHang() != null) {
            // Báo mọi lô sai trong một lần (theo thứ tự dòng), để người dùng không phải xóa lô rồi bấm nhập kho nhiều lần
            List<ThongDiep> loSai = new ArrayList<>();
            boolean coLoKhongTamKhoa = false;
            for (ChiTietPhieuNhapKho ct : danhSachNhapTheoLo.stream()
                    .sorted(Comparator.comparing(ChiTietPhieuNhapKho::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList()) {
                LoHang lo = ct.getLoHang();
                BigDecimal soTrenDong = ct.getSoLuongNhap() != null ? ct.getSoLuongNhap() : BigDecimal.ZERO;
                if (!"TAM_KHOA".equals(lo.getTrangThai())) {
                    coLoKhongTamKhoa = true;
                    loSai.add(ThongDiep.of("chungTuKho.loSaiTrangThai", lo.getMaLo(), ct.getBienTheSanPham().getMaSku(), tenTrangThaiLo(lo.getTrangThai())));
                } else if (lo.getSoLuongNhap() != null && soTrenDong.compareTo(BigDecimal.valueOf(lo.getSoLuongNhap())) != 0) {
                    loSai.add(ThongDiep.of("chungTuKho.loSaiLechSo",
                            lo.getMaLo(), ct.getBienTheSanPham().getMaSku(), soTrenDong.stripTrailingZeros().toPlainString(), lo.getSoLuongNhap()));
                } else if (keNhapTheoLo.containsKey(lo.getId())) {
                    // Lô nhiều kệ: tổng các kệ phải bằng số đạt vào tồn (backend cũ sửa lô mà không biết các kệ)
                    int tongKe = keNhapTheoLo.get(lo.getId()).stream().mapToInt(LoHangKeNhap::getSoLuong).sum();
                    if (soTrenDong.compareTo(BigDecimal.valueOf(tongKe)) != 0) {
                        loSai.add(ThongDiep.of("chungTuKho.loSaiLechKe",
                                lo.getMaLo(), ct.getBienTheSanPham().getMaSku(), tongKe, soTrenDong.stripTrailingZeros().toPlainString()));
                    }
                }
            }
            if (!loSai.isEmpty()) {
                // Lô không ở Tạm khóa không xóa được ở phiếu nháp (xoaLo chặn): chỉ còn cách hủy phiếu
                ThongDiep dsLoSai = loSai.stream()
                        .reduce((truoc, sau) -> ThongDiep.of("chungTuKho.noiDanhSach", truoc, sau)).orElseThrow();
                throw new CommonException(HttpStatus.CONFLICT, coLoKhongTamKhoa
                        ? ThongDiep.of("chungTuKho.loSaiHuyPhieu", dsLoSai)
                        : loSai.size() == 1 ? ThongDiep.of("chungTuKho.loSaiXoaLo", dsLoSai) : ThongDiep.of("chungTuKho.loSaiXoaCacLo", dsLoSai));
            }
        }

        // 1. CHỐT CHẶN AN TOÀN (SAFETY LOCK): Kiểm tra hàng lỗi QC và biên bản RTV
        // Chỉ phiếu từ đơn mua có hàng không đạt: lô của phiếu do chính lần kiểm đếm của phiếu tạo. Phiếu khách trả dùng lô
        // thật đã xuất, số không đạt trên lô là của lần nhập từ nhà cung cấp trước kia (phiếu không có NCC nên không lập
        // được biên bản, không hủy được: tính số đó vào thì phiếu kẹt Nháp mãi)
        int tongLoi = phieu.getDonMuaHang() == null ? 0 : danhSachNhapTheoLo.stream()
                .mapToInt(ct -> ct.getLoHang().getSoLuongLoi() != null ? ct.getLoHang().getSoLuongLoi() : 0)
                .sum();
        BienBanTraHangNcc bienBanRtv = bienBanTraHangNccRepository.findByPhieuNhapKho_Id(phieuNhapKhoId)
                .filter(BienBanTraHangNcc::dangHieuLuc).orElse(null);
        if (tongLoi > 0 && bienBanRtv == null) {
            throw new CommonException(HttpStatus.CONFLICT,
                    ThongDiep.of("chungTuKho.chuaPhatHanhRtv", tongLoi));
        }
        // Biên bản phát hành xong mà lô lỗi bị xóa / khóa lại: dòng biên bản không còn khớp lô, lý do, số lượng
        if (bienBanRtv != null && !bienBanTraHangService.khopHangLoiHienTai(bienBanRtv)) {
            int loiTrenBienBan = bienBanRtv.getTongSoLuongLoi() != null ? bienBanRtv.getTongSoLuongLoi() : 0;
            throw new CommonException(HttpStatus.CONFLICT,
                    ThongDiep.of("chungTuKho.bienBanRtvKhongKhop", bienBanRtv.getMaBienBan(), loiTrenBienBan, tongLoi));
        }
        // Biên bản chưa ghi người giao hàng đã ký là chưa gửi nhà cung cấp: nhập kho thì số lỗi khóa lại khi nhà cung cấp chưa biết
        if (bienBanRtv != null && bienBanTraHangService.choNguoiGiaoKy(bienBanRtv)) {
            throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("chungTuKho.bienBanChoKyTruocNhapKho", bienBanRtv.getMaBienBan()));
        }
        // Hàng lỗi không cộng vào "đã nhận" của đơn mua: nằm trong còn thiếu cho tới khi nhà cung cấp chọn trừ tiền
        // (BienBanTraHangServiceImpl: lúc trả lời trên cổng, lúc nhập kho, quá hạn hoặc đóng đơn) hoặc hàng bù về ở phiếu
        // nhập sau

        // 2. Kiểm tra hoàn tất kiểm đếm cho toàn bộ dòng dự kiến nhập (draft items)
        for (ChiTietPhieuNhapKho ctDraft : phieu.getChiTietPhieuNhapKhos()) {
            if (ctDraft.getLoHang() == null) {
                int canNhap = ctDraft.getSoLuongNhap() != null ? ctDraft.getSoLuongNhap().intValue() : 0;
                int datQc = danhSachNhapTheoLo.stream()
                        .filter(ct -> ct.getBienTheSanPham().getId().equals(ctDraft.getBienTheSanPham().getId()))
                        .mapToInt(ct -> ct.getLoHang().getSoLuongNhap() != null ? ct.getLoHang().getSoLuongNhap() : ct.getSoLuongNhap().intValue())
                        .sum();
                int loiQc = danhSachNhapTheoLo.stream()
                        .filter(ct -> ct.getBienTheSanPham().getId().equals(ctDraft.getBienTheSanPham().getId()))
                        .mapToInt(ct -> ct.getLoHang().getSoLuongLoi() != null ? ct.getLoHang().getSoLuongLoi() : 0)
                        .sum();
                if (datQc + loiQc > canNhap) {
                    throw new CommonException(HttpStatus.CONFLICT,
                            ThongDiep.of("chungTuKho.daKhoaLoVuotCanNhap", ctDraft.getBienTheSanPham().getMaSku(), (datQc + loiQc), canNhap));
                }
                boolean daXong = "DA_HOAN_TAT".equals(ctDraft.getTrangThaiKiemDem()) || (datQc + loiQc >= canNhap);
                if (!daXong && canNhap > 0) {
                    throw new CommonException(HttpStatus.BAD_REQUEST,
                            ThongDiep.of("chungTuKho.chuaKiemDemDu", ctDraft.getBienTheSanPham().getMaSku(), (datQc + loiQc), canNhap));
                }
            }
        }

        NguoiDung nguoiNhap = nguoiDungRepository.findById(nguoiNhapId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.nguoiNhapKhongTimThay")));

        Kho kho = phieu.getKho();
        BigDecimal tongTien = BigDecimal.ZERO;
        // Phiếu khách trả (hoàn từ phiếu xuất, không đơn mua) vào kho có kệ: hàng không tự lên kệ nào mà vào Hàng chưa có
        // kệ, bị giữ không bán tới khi người kho mang lên kệ và bấm Xếp kệ. Kho chưa khai báo kệ nào thì khu nhận cũng là
        // chỗ cất: nhập là bán được ngay
        boolean giuChoXepKe = phieu.getDonMuaHang() == null && canhBaoRepository != null
                && viTriKhoRepository.existsByKho_Id(kho.getId());

        // Chốt chặn kiểm kê (BR-STK-13): giữ mutex kho TRƯỚC khi khóa dòng tồn; kệ đích đang khóa, kho đang kiểm toàn bộ
        // hoặc lô thuộc danh mục đang kiểm thì dừng (hàng chưa vào kho)
        if (khoaKiemKeGuard != null) {
            khoaKiemKeGuard.giuKho(kho.getId());
            for (ChiTietPhieuNhapKho ct : danhSachNhapTheoLo) {
                if (ct.getSoLuongNhap() == null || ct.getSoLuongNhap().signum() <= 0) continue;
                LoHang lo = ct.getLoHang();
                // Lô nhiều kệ: kiểm từng kệ hàng sẽ lên, không chỉ kệ chính
                List<KeLen> keLen = giuChoXepKe ? List.of() : keLenCuaLo(lo, ct.getSoLuongNhap().intValue(), keNhapTheoLo, kho);
                if (keLen.isEmpty()) {
                    khoaKiemKeGuard.kiemTraNhapKho(kho.getId(), List.of(lo.getId()), "nhập hàng vào kho");
                }
                for (KeLen ke : keLen) {
                    khoaKiemKeGuard.kiemTraNhapKe(kho.getId(), ke.ke().getId(), List.of(lo.getId()), "nhập hàng lên kệ");
                }
            }
        }

        // Khóa các dòng tồn theo lô sẽ ghi, thứ tự PK ổn định (chống lost update với POS checkout).
        List<Integer> lotIdsToLock = danhSachNhapTheoLo.stream()
                .map(ct -> ct.getLoHang().getId())
                .distinct()
                .sorted()
                .toList();
        if (!lotIdsToLock.isEmpty()) {
            tonKhoTheoLoRepository.lockLotsForUpdateByLotIds(lotIdsToLock);
        }

        // donMuaHang sẽ là null nếu đây là phiếu Nhập Hoàn Trả (Return)
        DonMuaHang donMuaHang = phieu.getDonMuaHang();

        // Khởi tạo Set để lưu các ID Sản phẩm cha cần cập nhật giá
        Set<Integer> sanPhamIdsCanCapNhat = new HashSet<>();

        // Map lưu tổng số lượng PO đã xử lý (Đạt + Lỗi) theo từng biến thể để trừ Incoming chính xác
        Map<Integer, BigDecimal> poQtyHandledPerVariant = new HashMap<>();
        // Hàng khách trả đang giữ chờ xếp kệ theo lô (một lệnh mỗi lô), kèm dòng phiếu của lô
        Map<Integer, Integer> giuTheoLo = new LinkedHashMap<>();
        Map<Integer, ChiTietPhieuNhapKho> dongCuaLo = new HashMap<>();

        for (ChiTietPhieuNhapKho ct : danhSachNhapTheoLo) {
            LoHang loHang = ct.getLoHang();
            BigDecimal soLuongNhap = ct.getSoLuongNhap(); // Số lượng ĐẠT nhập kho

            // 1. Chuyển trạng thái lô từ TAM_KHOA sang HOAT_DONG
            loHang.setTrangThai("HOAT_DONG");
            loHangRepository.save(loHang);

            // Lô chỉ có hàng lỗi: không có gì vào tồn, không cộng vào "đã nhận" của đơn mua
            if (soLuongNhap == null || soLuongNhap.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            // 2. Ghi nhận số lượng ĐẠT lên sổ kệ (ton_kho_vi_tri) khi kệ của lô thuộc đúng kho nhập (sổ kệ phải đi cùng tồn
            // lô ở kho, xem SoTonKeService). Lô nhiều kệ: mỗi kệ một dòng sổ kệ theo phần đã xếp lúc khóa lô. Phiếu khách
            // trả không ghi kệ nào: hàng vào phần chưa có kệ của kho nhập
            List<KeLen> keLen = giuChoXepKe ? List.of() : keLenCuaLo(loHang, soLuongNhap.intValue(), keNhapTheoLo, kho);
            for (KeLen ke : keLen) {
                TonKhoViTri tkvt = tonKhoViTriRepository.findByViTriKho_IdAndLoHang_Id(ke.ke().getId(), loHang.getId())
                        .orElse(TonKhoViTri.builder()
                                .viTriKho(ke.ke())
                                .loHang(loHang)
                                .bienTheSanPham(ct.getBienTheSanPham())
                                .soLuong(0)
                                .build());
                tkvt.setSoLuong(tkvt.getSoLuong() + ke.soLuong());
                tonKhoViTriRepository.save(tkvt);
            }

            // 3. Cập nhật On Hand trong ton_kho_theo_lo (chỉ tăng số lượng ĐẠT)
            TonKhoTheoLo tonKho = tonKhoTheoLoRepository.findByKho_IdAndLoHang_Id(kho.getId(), loHang.getId())
                    .orElse(TonKhoTheoLo.builder()
                            .kho(kho)
                            .loHang(loHang)
                            .soLuongTon(BigDecimal.ZERO)
                            .soLuongDaDat(BigDecimal.ZERO)
                            .build());

            BigDecimal soLuongTruoc = tonKho.getSoLuongTon();
            BigDecimal soLuongSau = soLuongTruoc.add(soLuongNhap);

            tonKho.setSoLuongTon(soLuongSau);
            tonKho.setNgayNhapGanNhat(Instant.now());
            tonKho.setLanCapNhatCuoi(Instant.now());
            if (giuChoXepKe) {
                // Giữ ở so_luong_da_dat như hàng chờ hoàn kệ: quầy, phân bổ nhặt, chuyển kho và tồn đẩy lên sàn đều trừ phần này
                int giu = soLuongNhap.setScale(0, java.math.RoundingMode.HALF_UP).intValue();
                BigDecimal dat = tonKho.getSoLuongDaDat() == null ? BigDecimal.ZERO : tonKho.getSoLuongDaDat();
                tonKho.setSoLuongDaDat(dat.add(BigDecimal.valueOf(giu)));
                giuTheoLo.merge(loHang.getId(), giu, Integer::sum);
                dongCuaLo.putIfAbsent(loHang.getId(), ct);
            }
            tonKhoTheoLoRepository.save(tonKho);

            // Tích lũy số lượng ĐẠT của biến thể từ các lô (hàng lỗi xử lý theo biên bản trả hàng)
            int slDatLo = loHang.getSoLuongNhap() != null ? loHang.getSoLuongNhap() : soLuongNhap.intValue();
            poQtyHandledPerVariant.merge(ct.getBienTheSanPham().getId(), BigDecimal.valueOf(slDatLo), BigDecimal::add);

            // Ghi lịch sử giao dịch kho
            String ghiChuLS = donMuaHang != null
                    ? "Nhập kho từ phiếu: " + phieu.getSoPhieuNhap() + " (Kệ: " + moTaKeNhap(loHang, keLen) + ")"
                    : "Nhập hoàn trả (Return) từ phiếu: " + phieu.getSoPhieuNhap();

            LichSuGiaoDichKho history = LichSuGiaoDichKho.builder()
                    .ngayGiaoDich(Instant.now())
                    .loaiGiaoDich("nhap_kho")
                    .loaiThamChieu("phieu_nhap_kho")
                    .idThamChieu(phieu.getId())
                    .bienTheSanPham(ct.getBienTheSanPham())
                    .loHang(loHang)
                    .kho(kho)
                    .soLuong(soLuongNhap)
                    .soLuongTruoc(soLuongTruoc)
                    .soLuongSau(soLuongSau)
                    .giaVon(ct.getDonGia())
                    .nguoiDung(nguoiNhap)
                    .ghiChu(ghiChuLS)
                    .build();
            lichSuGiaoDichKhoRepository.save(history);
            sanPhamIdsCanCapNhat.add(ct.getBienTheSanPham().getSanPham().getId());

            // Kích hoạt phát tán InventoryRestockedEvent cho SKU có số lượng Đạt nhập kho (hàng khách trả đang giữ chưa bán
            // được: đẩy tồn khi xếp kệ nhả phần giữ)
            if (eventPublisher != null && !giuChoXepKe && soLuongNhap.compareTo(BigDecimal.ZERO) > 0) {
                try {
                    eventPublisher.publishEvent(new InventoryRestockedEvent(this, ct.getBienTheSanPham().getId(), soLuongNhap, kho.getId()));
                } catch (Exception ex) {
                    // Log warning mà không làm gián đoạn transaction
                }
            }

            // Cộng tổng tiền cho phiếu
            tongTien = tongTien.add(soLuongNhap.multiply(ct.getDonGia()));
        }
        // Một lệnh giữ mỗi lô: màn Hàng chưa có kệ xếp lô này thì đóng lệnh, nhả phần giữ
        for (Map.Entry<Integer, Integer> e : giuTheoLo.entrySet()) {
            ChiTietPhieuNhapKho ct = dongCuaLo.get(e.getKey());
            if (e.getValue() > 0) {
                canhBaoRepository.save(HoanKeService.lenhKhachTra(phieu, ct.getBienTheSanPham(), ct.getLoHang(), e.getValue()));
            }
        }

        // Đơn mua vừa chuyển sang nhận đủ (báo người mua sau khi lưu)
        boolean vuaNhanDu = false;
        // 4. CẬP NHẬT CÂN BẰNG TỒN KHO: Incoming -= Q_PO (giải phóng nghĩa vụ nhận hàng theo PO)
        if (donMuaHang != null) {
            for (Map.Entry<Integer, BigDecimal> entry : poQtyHandledPerVariant.entrySet()) {
                Integer btId = entry.getKey();
                BigDecimal totalPoHandled = entry.getValue();

                ChiTietDonMuaHang ctPo = donMuaHang.getChiTietDonMuaHangs().stream()
                        .filter(item -> item.getBienTheSanPham().getId().equals(btId))
                        .findFirst()
                        .orElse(null);

                if (ctPo != null) {
                    BigDecimal daNhanHienTai = ctPo.getSoLuongDaNhan() != null ? ctPo.getSoLuongDaNhan() : BigDecimal.ZERO;
                    BigDecimal sauKhiNhan = daNhanHienTai.add(totalPoHandled);
                    // Bất biến của dòng đơn: đã nhận (hàng đạt + hàng lỗi đã trừ tiền) không vượt số đặt
                    if (ctPo.getSoLuongDat() != null && sauKhiNhan.compareTo(ctPo.getSoLuongDat()) > 0) {
                        throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("chungTuKho.nhanVuotSoDat",
                                donMuaHang.getSoDonMua(), ctPo.getBienTheSanPham().getMaSku(),
                                daNhanHienTai.stripTrailingZeros().toPlainString(),
                                ctPo.getSoLuongDat().stripTrailingZeros().toPlainString(),
                                totalPoHandled.stripTrailingZeros().toPlainString()));
                    }
                    ctPo.setSoLuongDaNhan(sauKhiNhan);
                    chiTietDonMuaHangRepository.save(ctPo);
                }
            }
        }

        phieu.setTongTien(tongTien);
        phieu.setTrangThai(TrangThaiPhieuNhap.COMPLETED.getValue());
        phieu.setNguoiNhap(nguoiNhap);
        phieu.setNgayNhap(Instant.now());
        repository.save(phieu);
        // Số lỗi đã khóa: nhà cung cấp đã chọn trừ tiền trên cổng thì áp vào đơn mua ngay (trước khi xét nhận đủ); chưa
        // trả lời thì báo bộ phận mua hàng
        if (bienBanRtv != null && donMuaHang != null) {
            bienBanTraHangService.khiNhapKho(bienBanRtv, phieu, nguoiNhapId);
        }
        if (donMuaHang != null) {
            // Chốt trạng thái PO nếu tất cả biến thể hết còn thiếu; hàng lỗi chờ nhà cung cấp xác nhận / chờ giao bù vẫn là
            // còn thiếu nên đơn chưa nhận đủ
            boolean allDone = donMuaHang.getChiTietDonMuaHangs().stream()
                    .allMatch(item -> item.conThieu().signum() == 0);
            // Phiếu nhập thêm cho đơn đã nhận đủ (tạo nháp vẫn cho) thì không báo lại
            vuaNhanDu = allDone && !Objects.equals(donMuaHang.getTrangThai(), DON_MUA_DA_NHAN_DU);
            if (allDone) {
                donMuaHang.setTrangThai(DON_MUA_DA_NHAN_DU);
            }
            donMuaHangRepository.save(donMuaHang);
        }
        if (vuaNhanDu && thongBaoMuaHangService != null) {
            thongBaoMuaHangService.donMuaDaNhanDu(donMuaHang, phieu, nguoiNhap);
        }

        // Ghi nhật ký kiểm toán LichSuThayDoi sau khi commit thành công
        Integer phieuId = phieu.getId();
        String soPhieuNhap = phieu.getSoPhieuNhap();
        SauCommit.chay("Ghi nhật ký hoàn tất nhập kho " + soPhieuNhap, () -> lichSuThayDoiService.createGiaoDichRieng(
                LichSuThayDoi.builder()
                        .loaiThamChieu(ITable.phieu_nhap_kho)
                        .idThamChieu(phieuId)
                        .kho(kho)
                        .hanhDong(IHanhDong.nhap_kho)
                        .giaTriMoi("trang_thai = 3 (Hoàn tất)")
                        .nguoiThucHien(nguoiNhap)
                        .ngayThucHien(Instant.now())
                        .ghiChu("Hoàn tất nhập kho cho phiếu " + soPhieuNhap + " (Tổng lỗi: " + tongLoi + ")")
                        .build()));

        entityManager.flush();
        for (Integer spId : sanPhamIdsCanCapNhat) {
            sanPhamQuanAoService.recalculatePriceAndStatus(spId);
        }
    }

    /**
     * Hàng lỗi của phiếu đã trả ngay cho người giao hàng: biên bản là chứng từ của hàng đã rời kho nên không sửa
     * kiểm đếm, không hủy phiếu được nữa, chỉ còn xác nhận nhập kho.
     */
    private void chanKhiDaTraNgay(PhieuNhapKho phieu, String khoaThongDiep) {
        BienBanTraHangNcc traNgay = bienBanTraHangService.bienBanTraNgayCuaPhieu(phieu.getId());
        if (traNgay != null) {
            throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of(khoaThongDiep, traNgay.getMaBienBan()));
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void huyPhieuNhap(Integer id, String lyDo) {
        String lyDoHuy = LyDoHuyRequest.batBuoc(lyDo);
        PhieuNhapKho phieu = ((PhieuNhapKhoRepository) repository).khoaTheoId(id)
                .orElseThrow(() -> new CommonException(HttpStatus.NOT_FOUND, ThongDiep.of("chungTuKho.phieuNhapKhongTimThay")));

        if (phieu.getSoPhieuNhap().startsWith("PN-RET-")) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.phieuHoanTraKhongHuy"));
        }

        KhoDangChon.kiemTra(phieu.getKho(), "Phiếu nhập " + phieu.getSoPhieuNhap());

        if (phieu.getTrangThai() == TrangThaiPhieuNhap.COMPLETED.getValue()) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.phieuDaHoanThanhKhongHuy"));
        }
        if (phieu.getTrangThai() == TrangThaiPhieuNhap.CANCELLED.getValue()) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.phieuNhapDaHuyTruocDo"));
        }
        chanKhiDaTraNgay(phieu, "chungTuKho.phieuDaTraNgayKhongHuy");

        // Phiếu từ đơn mua: lô do kiểm đếm tạo (TAM_KHOA) chưa vào tồn kho — bỏ hết để giải phóng mã lô và chỗ
        // "chờ nhập" trên kệ, hủy biên bản trả hàng. Phiếu chuyển kho mang lô THẬT của kho nguồn (đang có tồn,
        // lịch sử): không được xóa, chỉ đổi trạng thái phiếu như trước.
        if (phieu.getDonMuaHang() != null) {
            for (ChiTietPhieuNhapKho ct : chiTietPhieuNhapKhoRepository.findAllByPhieuNhapKhoIdAndCoLo(id)) {
                LoHang lo = ct.getLoHang();
                if (!"TAM_KHOA".equals(lo.getTrangThai())) continue;
                chiTietLoiLoHangRepository.deleteByLoHangId(lo.getId());
                if (loHangKeNhapRepository != null) loHangKeNhapRepository.xoaCuaLo(lo.getId());
                chiTietTraHangNccRepository.boLienKetLo(lo.getId());
                chiTietPhieuNhapKhoRepository.delete(ct);
                loHangRepository.delete(lo);
            }
            // Biên bản hủy theo phiếu nhưng giữ lại (số biên bản đã cấp không được cấp lại cho phiếu khác)
            com.dev.backend.dto.response.entities.NguoiDungAuthInfo nguoiHuy = SecurityContextHolder.getUser();
            bienBanTraHangService.huyTheoPhieuNhap(phieu, nguoiHuy == null ? null : nguoiHuy.getId());
            for (ChiTietPhieuNhapKho dong : phieu.getChiTietPhieuNhapKhos()) {
                if (dong.getLoHang() == null) {
                    dong.setSoLuongDatQc(0);
                    dong.setSoLuongLoiQc(0);
                    dong.setTrangThaiKiemDem("CHO_KIEM_DEM");
                }
            }
        }

        phieu.setTrangThai(TrangThaiPhieuNhap.CANCELLED.getValue());
        // Lý do hủy bắt buộc lưu vào ghi chú của chính phiếu (lịch sử chứng từ không ghi vào nhật ký)
        String ghiChuCu = phieu.getGhiChu();
        phieu.setGhiChu((ghiChuCu != null && !ghiChuCu.isBlank() ? ghiChuCu.trim() + " | " : "") + "Lý do hủy: " + lyDoHuy);
        repository.save(phieu);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void khaiBaoLo(Integer phieuNhapKhoId, KhaiBaoLoRequest request) {
        // Thứ tự khóa chung của mọi thao tác trên phiếu: dòng phiếu → dòng dự kiến → dòng kệ.
        // Khóa dòng phiếu đầu tiên: khóa lô không chạy chen với nhập kho / hủy phiếu / xóa lô của cùng phiếu
        // (trạng thái phiếu đọc ra là trạng thái mới nhất), và các thao tác không khóa ngược thứ tự nhau (hết deadlock).
        PhieuNhapKho phieu = ((PhieuNhapKhoRepository) repository).khoaTheoId(phieuNhapKhoId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.phieuNhapKhongTimThay")));
        List<ChiTietPhieuNhapKho> dongDuKien = request.getBienTheSanPhamId() != null
                ? chiTietPhieuNhapKhoRepository.khoaDongDuKien(phieuNhapKhoId, request.getBienTheSanPhamId())
                : List.of();
        KhoDangChon.kiemTra(phieu.getKho(), "Phiếu nhập " + phieu.getSoPhieuNhap());

        if (phieu.getSoPhieuNhap().startsWith("PN-RET-")) {
            throw new CommonException(ThongDiep.of("chungTuKho.phieuHoanTraKhongSuaLo"));
        }

        if (phieu.getTrangThai() == TrangThaiPhieuNhap.CANCELLED.getValue()) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.phieuNhapDaHuyKhongKhoaLo", phieu.getSoPhieuNhap()));
        }
        if (phieu.getTrangThai() != TrangThaiPhieuNhap.DRAFT.getValue()) {
            throw new CommonException(ThongDiep.of("chungTuKho.chiKhaiBaoLoKhiNhap"));
        }
        chanKhiDaTraNgay(phieu, "chungTuKho.phieuDaTraNgayKhongSuaLo");

        String maLo = request.getMaLo() != null ? request.getMaLo().trim() : "";
        if (maLo.isEmpty()) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.maLoTrong"));
        }
        if (maLo.length() > 50) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.maLoToiDa"));
        }
        // Tem lô in ra bị quét nhầm sẽ thành thẻ lệnh (FC-KHOA-LO, FC-DAT…); mã lô có chứa FC- thường là máy quét
        // gõ nhầm thẻ lệnh vào ô Mã lô (LO-…-04FC-KHOA-LO): chặn cả hai
        if (maLo.toUpperCase().contains(com.dev.backend.utils.MaVachUtils.TIEN_TO_THE_LENH)) {
            throw new CommonException(HttpStatus.BAD_REQUEST,
                    ThongDiep.of("chungTuKho.maLoChuaTienToTheLenh", com.dev.backend.utils.MaVachUtils.TIEN_TO_THE_LENH));
        }

        if (dongDuKien.isEmpty()) {
            throw new CommonException(ThongDiep.of("chungTuKho.sanPhamKhongThuocPhieu"));
        }
        ChiTietPhieuNhapKho dongDraft = dongDuKien.get(0);

        Optional<ChiTietPhieuNhapKho> existingCtOpt = chiTietPhieuNhapKhoRepository
                .findByPhieuNhapKho_IdAndBienTheSanPham_IdAndLoHang_MaLo(phieuNhapKhoId, request.getBienTheSanPhamId(), maLo);
        // Màn khai báo lô cũ (KhaiBaoLo.jsx) sửa lô chỉ gửi mã lô, ngày sản xuất, số đạt, ghi chú. Không gửi số không đạt
        // (và lý do) thì giữ số không đạt + chi tiết lỗi của lô; không gửi kệ thì giữ kệ của lô — không xóa mất hàng
        // không đạt và kệ đã khóa ở màn kiểm đếm.
        LoHang loDangSua = Boolean.TRUE.equals(request.getTaoMoi())
                ? null : existingCtOpt.map(ChiTietPhieuNhapKho::getLoHang).orElse(null);
        boolean giuLoiCu = loDangSua != null && request.getSoLuongLoi() == null
                && (request.getChiTietLoi() == null || request.getChiTietLoi().isEmpty())
                && (request.getLyDoLoi() == null || request.getLyDoLoi().isBlank());

        BigDecimal soLuongCanNhap = dongDraft.getSoLuongNhap();
        BigDecimal soLuongNhap = request.getSoLuongNhap() != null ? request.getSoLuongNhap() : BigDecimal.ZERO;
        // Kệ cũ của lô chỉ dùng lại khi lô còn hàng đạt cần lên kệ: lô 0 đạt mà kệ cũ nay bảo trì không bị từ chối oan
        Integer viTriKhoId = request.getViTriKhoId() != null ? request.getViTriKhoId()
                : loDangSua != null && loDangSua.getViTriKho() != null && soLuongNhap.signum() > 0
                        ? loDangSua.getViTriKho().getId() : null;
        BigDecimal soLuongLoi = request.getSoLuongLoi() != null ? request.getSoLuongLoi()
                : giuLoiCu && loDangSua.getSoLuongLoi() != null ? BigDecimal.valueOf(loDangSua.getSoLuongLoi()) : BigDecimal.ZERO;

        if (soLuongNhap.compareTo(BigDecimal.ZERO) < 0 || soLuongLoi.compareTo(BigDecimal.ZERO) < 0) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.soDatLoiKhongAm"));
        }
        if (soLuongNhap.stripTrailingZeros().scale() > 0 || soLuongLoi.stripTrailingZeros().scale() > 0) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.soDatLoiNguyen"));
        }
        if (soLuongNhap.add(soLuongLoi).compareTo(BigDecimal.ZERO) <= 0) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.tongDatLoiPhaiDuong"));
        }
        // So bằng BigDecimal trước khi đổi sang int: số rất lớn không bị tràn thành số nhỏ hoặc âm
        if (soLuongNhap.add(soLuongLoi).compareTo(soLuongCanNhap) > 0) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.loVuotCanNhapPo",
                    soLuongNhap.add(soLuongLoi).stripTrailingZeros().toPlainString(), soLuongCanNhap.intValue()));
        }
        soLuongNhap = BigDecimal.valueOf(soLuongNhap.intValueExact());
        soLuongLoi = BigDecimal.valueOf(soLuongLoi.intValueExact());

        // Ngày sản xuất: bắt buộc (khóa duy nhất của lô gồm ngày sản xuất), không sau hôm nay, quy về đầu ngày
        // theo lịch Việt Nam (lưu nửa đêm UTC của ngày đó như frontend gửi) để so trùng và lưu nhất quán.
        if (request.getNgaySanXuat() == null) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.chonNgaySanXuat"));
        }
        LocalDate ngaySanXuat = LocalDate.ofInstant(request.getNgaySanXuat(), MUI_GIO_VN);
        if (ngaySanXuat.isAfter(LocalDate.now(MUI_GIO_VN))) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.ngaySanXuatTuongLai"));
        }
        if (ngaySanXuat.isBefore(NSX_SOM_NHAT)) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.ngaySanXuatKhongHopLe"));
        }
        Instant nsx = ngaySanXuat.atStartOfDay(ZoneOffset.UTC).toInstant();

        // Hàng không đạt phải có lý do (lưu theo lô để biên bản trả hàng đọc từ máy chủ); giữ lỗi cũ thì không thay chi tiết
        List<ChiTietLoiLoHang> dsLoi = giuLoiCu ? List.of() : chuanHoaChiTietLoi(request, soLuongLoi.intValue());

        if (Boolean.TRUE.equals(request.getTaoMoi()) && existingCtOpt.isPresent()) {
            throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("chungTuKho.maLoDaCoTrongPhieu", maLo));
        }
        Integer loDangSuaId = existingCtOpt.map(ct -> ct.getLoHang().getId()).orElse(null);

        // Khóa duy nhất của lô là (biến thể, mã lô, ngày sản xuất): báo rõ thay vì để CSDL trả lỗi trùng khóa
        for (LoHang loCungMa : loHangRepository.findByBienTheSanPham_IdAndMaLo(request.getBienTheSanPhamId(), maLo)) {
            if (loCungMa.getId().equals(loDangSuaId)) continue;
            if (Objects.equals(loCungMa.getNgaySanXuat(), nsx)) {
                throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("chungTuKho.maLoNsxDaDung", maLo));
            }
        }

        // Kệ cho hàng đạt: từng phần (kệ, số đạt) theo thứ tự quét, phần đầu là kệ chính của lô. Lô một kệ có một phần
        // mang cả số đạt; lô chỉ có hàng không đạt có thể vẫn gắn kệ (phần số 0); lô không lên kệ thì danh sách rỗng.
        List<PhanKe> phanKe = phanKeCuaLo(request, loDangSua, viTriKhoId, soLuongNhap.intValue(), maLo);

        // Lô có hàng đạt phải lên kệ khi kho đã có kệ đang hoạt động (kho chưa dựng kệ thì nhập kho chưa gắn kệ)
        if (phanKe.isEmpty() && soLuongNhap.signum() > 0
                && (viTriKhoRepository.existsByKho_IdAndTrangThai(phieu.getKho().getId(), "HOAT_DONG")
                    || viTriKhoRepository.existsByKho_IdAndTrangThai(phieu.getKho().getId(), "DAY_HANG"))) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.chonKeChoLo", soLuongNhap.intValue(), maLo));
        }

        // Kiểm tra và xác thực các kệ. Khóa dòng kệ theo thứ tự id: hai lô lên cùng kệ cùng lúc chạy tuần tự (lô sau thấy
        // "chờ nhập" của lô trước), và hai lô nhiều kệ khóa chéo nhau không bị deadlock.
        Map<Integer, ViTriKho> keDaKhoa = new HashMap<>();
        for (Integer keId : phanKe.stream().map(PhanKe::viTriKhoId).distinct().sorted().toList()) {
            ViTriKho ke = viTriKhoRepository.khoaTheoId(keId)
                    .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.viTriKeKhongTimThay", keId)));
            if (!ke.getKhuVucKho().getKho().getId().equals(phieu.getKho().getId())) {
                throw new CommonException(HttpStatus.FORBIDDEN, ThongDiep.of("chungTuKho.viTriKeKhacKhoPhieuNhap"));
            }
            if (ke.getTrangThai() != null && !"HOAT_DONG".equalsIgnoreCase(ke.getTrangThai())
                    && !"DAY_HANG".equalsIgnoreCase(ke.getTrangThai())) {
                // Không viết "bị khóa": giao diện coi câu có cụm đó là tài khoản bị khóa và đăng xuất
                throw new CommonException(HttpStatus.BAD_REQUEST, "KHOA_KIEM_KE".equalsIgnoreCase(ke.getTrangThai())
                        ? ThongDiep.of("chungTuKho.keDangKiemKeChonKhac", ke.getMaViTri())
                        : ThongDiep.of("chungTuKho.viTriKeTamKhoa"));
            }
            keDaKhoa.put(keId, ke);
        }
        for (PhanKe phan : phanKe) {
            ViTriKho ke = keDaKhoa.get(phan.viTriKhoId());
            if (ke.getSucChuaToiDa() == null || ke.getSucChuaToiDa() <= 0 || phan.soLuong() <= 0) continue;
            Integer tonTrenKe = tonKhoViTriRepository.sumDangChuaByViTriId(ke.getId());
            int dangChua = tonTrenKe != null ? tonTrenKe : 0;
            // Lô đã khóa của các phiếu chưa nhập kho cũng sẽ lên kệ này (cả phần của lô nhiều kệ)
            Long choNhapTrenKe = chiTietPhieuNhapKhoRepository.sumChoNhapTheoViTri(ke.getId(), loDangSuaId);
            int choNhap = choNhapTrenKe != null ? choNhapTrenKe.intValue() : 0;
            if (dangChua + choNhap + phan.soLuong() > ke.getSucChuaToiDa()) {
                int conTrong = Math.max(0, ke.getSucChuaToiDa() - dangChua - choNhap);
                throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of(
                        phanKe.size() > 1 ? "chungTuKho.keKhongDuChoPhan" : "chungTuKho.keKhongDuCho",
                        ke.getMaViTri(), conTrong, phan.soLuong(), ke.getSucChuaToiDa(), dangChua, choNhap));
            }
        }
        // Kệ chính của lô (lo_hang.vi_tri_kho_id)
        ViTriKho viTri = phanKe.isEmpty() ? null : keDaKhoa.get(phanKe.get(0).viTriKhoId());

        List<ChiTietPhieuNhapKho> dsLoHienTai = chiTietPhieuNhapKhoRepository.findDeclaredLots(phieuNhapKhoId, request.getBienTheSanPhamId());

        int tongDatCu = 0;
        int tongLoiCu = 0;
        for (ChiTietPhieuNhapKho ct : dsLoHienTai) {
            if (existingCtOpt.isPresent() && ct.getId().equals(existingCtOpt.get().getId())) {
                continue; // bỏ qua bản ghi cũ nếu đang sửa
            }
            tongDatCu += (ct.getLoHang().getSoLuongNhap() != null ? ct.getLoHang().getSoLuongNhap() : ct.getSoLuongNhap().intValue());
            tongLoiCu += (ct.getLoHang().getSoLuongLoi() != null ? ct.getLoHang().getSoLuongLoi() : 0);
        }

        int tongKiemDemSau = tongDatCu + tongLoiCu + soLuongNhap.intValue() + soLuongLoi.intValue();
        if (tongKiemDemSau > soLuongCanNhap.intValue()) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.tongKiemDemVuotPo", tongKiemDemSau, soLuongCanNhap.intValue()));
        }

        LoHang loDaLuu;
        try {
            if (existingCtOpt.isPresent()) {
                ChiTietPhieuNhapKho ct = existingCtOpt.get();
                ct.setSoLuongNhap(soLuongNhap);
                ct.setGhiChu(request.getGhiChu());
                LoHang lo = ct.getLoHang();
                lo.setNgaySanXuat(nsx);
                lo.setViTriKho(viTri);
                lo.setSoLuongNhap(soLuongNhap.intValue());
                lo.setSoLuongConLai(soLuongNhap.intValue());
                lo.setSoLuongLoi(soLuongLoi.intValue());
                lo.setTrangThai("TAM_KHOA");
                lo.setGhiChu(request.getGhiChu());
                // Lô đã có (UPDATE, đổi được ngày sản xuất): đẩy lệnh xuống CSDL ngay để trùng khóa duy nhất của lô báo
                // lỗi tại đây (409 bên dưới) thay vì lúc commit, ngoài try/catch
                loDaLuu = loHangRepository.saveAndFlush(lo);
                chiTietPhieuNhapKhoRepository.save(ct);
                if (!giuLoiCu) {
                    chiTietLoiLoHangRepository.deleteByLoHangId(lo.getId());
                }
            } else {
                // Khóa chính tự tăng: lệnh INSERT chạy ngay ở save, trùng khóa duy nhất của lô báo lỗi tại đây
                loDaLuu = loHangRepository.save(LoHang.builder()
                        .bienTheSanPham(dongDraft.getBienTheSanPham())
                        .maLo(maLo)
                        .ngaySanXuat(nsx)
                        .viTriKho(viTri)
                        .soLuongNhap(soLuongNhap.intValue())
                        .soLuongConLai(soLuongNhap.intValue())
                        .soLuongLoi(soLuongLoi.intValue())
                        .trangThai("TAM_KHOA")
                        .giaVon(dongDraft.getDonGia())
                        .nhaCungCap(phieu.getNhaCungCap())
                        .ghiChu(request.getGhiChu())
                        .build());

                chiTietPhieuNhapKhoRepository.save(ChiTietPhieuNhapKho.builder()
                        .phieuNhapKho(phieu)
                        .bienTheSanPham(dongDraft.getBienTheSanPham())
                        .loHang(loDaLuu)
                        .soLuongNhap(soLuongNhap)
                        .donGia(dongDraft.getDonGia())
                        .ghiChu(request.getGhiChu())
                        .build());
            }
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            // Hai phiếu khác nhau khóa cùng (biến thể, mã lô, ngày sản xuất) cùng lúc: kiểm tra trùng ở trên không
            // thấy nhau, máy sau vướng khóa duy nhất unique_bien_the_lo. Lỗi ràng buộc khác vẫn ném nguyên.
            if (isDuplicateLoHang(ex)) {
                throw new CommonException(HttpStatus.CONFLICT, ThongDiep.of("chungTuKho.maLoNsxVuaDung", maLo));
            }
            throw ex;
        }
        for (ChiTietLoiLoHang loi : dsLoi) {
            loi.setLoHang(loDaLuu);
        }
        if (!dsLoi.isEmpty()) {
            chiTietLoiLoHangRepository.saveAll(dsLoi);
        }
        // Lô nhiều kệ ghi từng phần vào lo_hang_ke_nhap; lô một kệ không có dòng (kệ và số đạt nằm trên lô). Sửa lô thì
        // ghi lại từ đầu.
        if (loHangKeNhapRepository != null) {
            if (existingCtOpt.isPresent()) {
                loHangKeNhapRepository.xoaCuaLo(loDaLuu.getId());
            }
            if (phanKe.size() > 1) {
                List<LoHangKeNhap> dong = new ArrayList<>();
                for (PhanKe phan : phanKe) {
                    dong.add(LoHangKeNhap.builder().loHang(loDaLuu).viTriKho(keDaKhoa.get(phan.viTriKhoId())).soLuong(phan.soLuong()).build());
                }
                loHangKeNhapRepository.saveAll(dong);
            }
        }

        // Cập nhật số lượng đạt/lỗi tổng và trạng thái kiểm đếm của dòng draft
        int tongDatMoi = tongDatCu + soLuongNhap.intValue();
        int tongLoiMoi = tongLoiCu + soLuongLoi.intValue();
        dongDraft.setSoLuongDatQc(tongDatMoi);
        dongDraft.setSoLuongLoiQc(tongLoiMoi);
        dongDraft.setSoLuongYeuCau(soLuongCanNhap.intValue());
        if (tongDatMoi + tongLoiMoi >= soLuongCanNhap.intValue()) {
            dongDraft.setTrangThaiKiemDem("DA_HOAN_TAT");
        } else if (tongDatMoi + tongLoiMoi > 0) {
            dongDraft.setTrangThaiKiemDem("DANG_KIEM_DEM");
        } else {
            dongDraft.setTrangThaiKiemDem("CHO_KIEM_DEM");
        }
        chiTietPhieuNhapKhoRepository.save(dongDraft);
    }

    /** Một phần hàng đạt của lô xếp vào một kệ. */
    private record PhanKe(Integer viTriKhoId, int soLuong) {}

    /**
     * Các kệ của lô khi khóa / sửa lô, theo thứ tự quét (phần đầu là kệ chính).
     * <ul>
     *   <li>Gửi {@code phanKe}: mỗi kệ một dòng, số đạt nguyên dương, tổng bằng số đạt của lô.</li>
     *   <li>Gửi {@code viTriKhoId} (hoặc sửa lô một kệ mà không gửi kệ): một phần mang cả số đạt.</li>
     *   <li>Màn khai báo lô cũ sửa lô nhiều kệ mà không gửi kệ: giữ các kệ cũ nếu số đạt không đổi; đổi số đạt thì báo
     *   lỗi (không biết chia lại vào kệ nào).</li>
     * </ul>
     */
    private List<PhanKe> phanKeCuaLo(KhaiBaoLoRequest request, LoHang loDangSua, Integer viTriKhoId, int soDat, String maLo) {
        List<KhaiBaoLoRequest.PhanKeRequest> gui = request.getPhanKe();
        if (gui != null && !gui.isEmpty()) {
            List<PhanKe> ds = new ArrayList<>();
            Set<Integer> daCo = new HashSet<>();
            long tong = 0;
            for (KhaiBaoLoRequest.PhanKeRequest dong : gui) {
                if (dong == null || dong.getViTriKhoId() == null || dong.getSoLuong() == null || dong.getSoLuong() <= 0) {
                    throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.phanKeSoKhongHopLe"));
                }
                if (!daCo.add(dong.getViTriKhoId())) {
                    throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.phanKeTrungKe", maLo));
                }
                tong += dong.getSoLuong();
                ds.add(new PhanKe(dong.getViTriKhoId(), dong.getSoLuong()));
            }
            if (tong != soDat) {
                throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.phanKeTongKhongKhop", tong, maLo, soDat));
            }
            return ds;
        }
        if (request.getViTriKhoId() == null && loDangSua != null && soDat > 0 && loHangKeNhapRepository != null) {
            List<LoHangKeNhap> cu = loHangKeNhapRepository.theoLo(List.of(loDangSua.getId()));
            if (!cu.isEmpty()) {
                int tongCu = cu.stream().mapToInt(LoHangKeNhap::getSoLuong).sum();
                if (tongCu != soDat) {
                    throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.loNhieuKeKhongDoiSoDat", maLo));
                }
                return cu.stream().map(k -> new PhanKe(k.getViTriKho().getId(), k.getSoLuong())).toList();
            }
        }
        return viTriKhoId == null ? List.of() : List.of(new PhanKe(viTriKhoId, soDat));
    }

    /** Một phần hàng đạt của lô lên một kệ lúc nhập kho. */
    private record KeLen(ViTriKho ke, int soLuong) {}

    private static boolean keThuocKho(ViTriKho ke, Kho kho) {
        return ke != null && (ke.getKho() != null ? kho.getId().equals(ke.getKho().getId())
                : ke.getKhuVucKho() != null && ke.getKhuVucKho().getKho() != null
                && kho.getId().equals(ke.getKhuVucKho().getKho().getId()));
    }

    /**
     * Hàng đạt của lô lên những kệ nào khi nhập kho: lô nhiều kệ theo các phần đã xếp lúc khóa lô (tổng khớp số đạt),
     * lô một kệ lên kệ của lô. Kệ không thuộc kho nhập (phiếu nhập hoàn trả về kho khác) thì hàng vào phần chưa có kệ.
     */
    private List<KeLen> keLenCuaLo(LoHang lo, int soDat, Map<Integer, List<LoHangKeNhap>> keNhapTheoLo, Kho kho) {
        if (soDat <= 0) return List.of();
        List<LoHangKeNhap> phan = keNhapTheoLo.get(lo.getId());
        if (phan != null && phan.stream().mapToInt(LoHangKeNhap::getSoLuong).sum() == soDat) {
            return phan.stream().filter(k -> keThuocKho(k.getViTriKho(), kho)).map(k -> new KeLen(k.getViTriKho(), k.getSoLuong())).toList();
        }
        return keThuocKho(lo.getViTriKho(), kho) ? List.of(new KeLen(lo.getViTriKho(), soDat)) : List.of();
    }

    /** Ghi chú lịch sử nhập kho: "B-03-01" hoặc "B-03-01 150, B-03-02 1" (lưu tiếng Việt như các ghi chú khác). */
    private static String moTaKeNhap(LoHang lo, List<KeLen> keLen) {
        if (keLen.size() > 1) {
            return String.join(", ", keLen.stream().map(k -> k.ke().getMaViTri() + " " + k.soLuong()).toList());
        }
        return lo.getViTriKho() != null ? lo.getViTriKho().getMaViTri() : "Chưa gắn kệ";
    }

    /** Các kệ của những lô xếp nhiều kệ, theo lô; lô một kệ không có trong kết quả. */
    private Map<Integer, List<LoHangKeNhap>> keNhapTheoLo(Collection<Integer> loIds) {
        if (loHangKeNhapRepository == null || loIds == null || loIds.isEmpty()) return Map.of();
        Map<Integer, List<LoHangKeNhap>> theoLo = new HashMap<>();
        for (LoHangKeNhap k : loHangKeNhapRepository.theoLo(loIds)) {
            theoLo.computeIfAbsent(k.getLoHang().getId(), id -> new ArrayList<>()).add(k);
        }
        return theoLo;
    }

    /**
     * Chi tiết hàng không đạt của lô, tổng phải bằng {@code soLuongLoi}. Cùng lý do thì gộp một dòng
     * (không phân biệt hoa thường và khoảng trắng thừa: "Bung chỉ" và "bung  chỉ" là một lý do, giữ cách viết đầu tiên).
     * Không gửi {@code chiTietLoi} thì dùng {@code lyDoLoi} cũ cho cả số lỗi; có lỗi mà không có lý do thì báo lỗi.
     */
    private List<ChiTietLoiLoHang> chuanHoaChiTietLoi(KhaiBaoLoRequest request, int soLuongLoi) {
        Map<String, ChiTietLoiLoHang> theoLyDo = new LinkedHashMap<>();
        if (request.getChiTietLoi() != null && !request.getChiTietLoi().isEmpty()) {
            long tong = 0;
            for (KhaiBaoLoRequest.ChiTietLoiRequest dong : request.getChiTietLoi()) {
                if (dong == null) continue;
                String lyDo = dong.getLyDo() != null ? dong.getLyDo().trim().replaceAll("\\s+", " ") : "";
                if (lyDo.isEmpty()) {
                    throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.dongLoiCanLyDo"));
                }
                if (lyDo.length() > 50) {
                    throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.lyDoLoiToiDa"));
                }
                if (dong.getSoLuong() == null || dong.getSoLuong() <= 0) {
                    throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.soLoiTheoLyDoPhaiDuong", lyDo));
                }
                if (dong.getSoLuong() > soLuongLoi) {
                    throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.soLoiTheoLyDoVuot", lyDo, soLuongLoi));
                }
                String ghiChu = dong.getGhiChu() != null && !dong.getGhiChu().isBlank() ? dong.getGhiChu().trim() : null;
                tong += dong.getSoLuong();
                String khoa = lyDo.toLowerCase(java.util.Locale.ROOT);
                ChiTietLoiLoHang cu = theoLyDo.get(khoa);
                if (cu == null) {
                    theoLyDo.put(khoa, ChiTietLoiLoHang.builder().lyDo(lyDo).soLuong(dong.getSoLuong()).ghiChu(ghiChu).build());
                } else {
                    cu.setSoLuong(cu.getSoLuong() + dong.getSoLuong());
                    if (ghiChu != null) cu.setGhiChu(cu.getGhiChu() == null ? ghiChu : cu.getGhiChu() + "; " + ghiChu);
                }
            }
            if (tong != soLuongLoi) {
                throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.tongLoiTheoLyDoKhongKhop", tong, soLuongLoi));
            }
        } else if (soLuongLoi > 0) {
            String lyDo = request.getLyDoLoi() != null ? request.getLyDoLoi().trim().replaceAll("\\s+", " ") : "";
            if (lyDo.isEmpty()) {
                throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.canChonLyDoLoi", soLuongLoi));
            }
            // Báo lỗi thay vì cắt bớt: lý do bị cắt ngầm sẽ khác lý do người kiểm đã chọn trên biên bản
            if (lyDo.length() > 50) {
                throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.lyDoLoiToiDa"));
            }
            theoLyDo.put(lyDo, ChiTietLoiLoHang.builder().lyDo(lyDo).soLuong(soLuongLoi).build());
        }
        for (ChiTietLoiLoHang dong : theoLyDo.values()) {
            if (dong.getGhiChu() != null && dong.getGhiChu().length() > 255) {
                dong.setGhiChu(dong.getGhiChu().substring(0, 255));
            }
        }
        return new ArrayList<>(theoLyDo.values());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void hoanTatKiemDemBienThe(Integer phieuNhapKhoId, Integer bienTheSanPhamId) {
        PhieuNhapKho phieu = ((PhieuNhapKhoRepository) repository).khoaTheoId(phieuNhapKhoId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.phieuNhapKhongTimThay")));
        KhoDangChon.kiemTra(phieu.getKho(), "Phiếu nhập " + phieu.getSoPhieuNhap());
        if (phieu.getTrangThai() != TrangThaiPhieuNhap.DRAFT.getValue()) {
            throw new CommonException(ThongDiep.of("chungTuKho.chiHoanTatKiemDemKhiNhap"));
        }
        chanKhiDaTraNgay(phieu, "chungTuKho.phieuDaTraNgayKhongSuaLo");
        ChiTietPhieuNhapKho dongDraft = chiTietPhieuNhapKhoRepository
                .findFirstByPhieuNhapKho_IdAndBienTheSanPham_IdAndLoHangIsNull(phieuNhapKhoId, bienTheSanPhamId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.bienTheKhongThuocPhieuNhap")));

        List<ChiTietPhieuNhapKho> dsLo = chiTietPhieuNhapKhoRepository.findDeclaredLots(phieuNhapKhoId, bienTheSanPhamId);
        int tongDat = dsLo.stream()
                .mapToInt(ct -> ct.getLoHang().getSoLuongNhap() != null ? ct.getLoHang().getSoLuongNhap() : ct.getSoLuongNhap().intValue())
                .sum();
        int tongLoi = dsLo.stream()
                .mapToInt(ct -> ct.getLoHang().getSoLuongLoi() != null ? ct.getLoHang().getSoLuongLoi() : 0)
                .sum();
        int tongKiemDem = tongDat + tongLoi;
        int soLuongPo = dongDraft.getSoLuongNhap().intValue();

        if (tongKiemDem < soLuongPo) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.tongKiemDemChuaDu", tongKiemDem, soLuongPo));
        }

        dongDraft.setSoLuongDatQc(tongDat);
        dongDraft.setSoLuongLoiQc(tongLoi);
        dongDraft.setTrangThaiKiemDem("DA_HOAN_TAT");
        chiTietPhieuNhapKhoRepository.save(dongDraft);
    }

    @Transactional(readOnly = true)
    public List<LoHangKhaiBaoDto> getDanhSachLoDaKhaiBao(Integer phieuNhapKhoId, Integer bienTheSanPhamId) {
        PhieuNhapKho phieu = repository.findById(phieuNhapKhoId)
                .orElseThrow(() -> new CommonException(HttpStatus.NOT_FOUND, ThongDiep.of("chungTuKho.phieuNhapKhongTimThay")));
        KhoDangChon.kiemTraXem(phieu.getKho(), "Phiếu nhập " + phieu.getSoPhieuNhap());

        List<ChiTietPhieuNhapKho> dsLo = chiTietPhieuNhapKhoRepository.findDeclaredLots(phieuNhapKhoId, bienTheSanPhamId);
        // Số nhập là số trên DÒNG phiếu này (số vào tồn khi nhập kho), không phải số trên lô: phiếu chuyển kho, khách trả dùng
        // lô thật của kho gửi (số trên lô là số nhập ban đầu từ nhà cung cấp), lô tạo trước khi có kiểm đếm mang số 0. Khóa lô
        // của phiếu đơn mua ghi hai số bằng nhau. Hàng không đạt chỉ có ở phiếu đơn mua (như getDetail / completePhieuNhap).
        boolean tuDonMua = phieu.getDonMuaHang() != null;
        Map<Integer, List<ChiTietLoiLoHangDto>> loiTheoLo = new HashMap<>();
        List<Integer> loIds = dsLo.stream().map(ct -> ct.getLoHang().getId()).toList();
        if (tuDonMua && !loIds.isEmpty()) {
            for (ChiTietLoiLoHang loi : chiTietLoiLoHangRepository.findByLoHangIds(loIds)) {
                loiTheoLo.computeIfAbsent(loi.getLoHang().getId(), k -> new ArrayList<>())
                        .add(ChiTietLoiLoHangDto.builder().lyDo(loi.getLyDo()).soLuong(loi.getSoLuong()).ghiChu(loi.getGhiChu()).build());
            }
        }
        Map<Integer, List<LoHangKeNhap>> keNhapTheoLo = keNhapTheoLo(loIds);
        // Phiếu khách trả đã nhập kho: hàng lên kệ nào lúc nhập (trả tại quầy: kệ người nhận chọn; hoàn từ phiếu xuất: giữ
        // chờ xếp kệ, kho không có kệ thì không dùng kệ). Phiếu đơn mua / chuyển kho đã có kệ của lô và phanKe, không tính
        // thêm. Phiếu hoàn từ phiếu xuất nhập trước khi có bước xếp kệ (không lệnh giữ, kho có kệ) tự cộng vào kệ của lô lúc
        // đó mà không lưu kệ nào: kệ của lô có thể đã đổi sau (chuyển kệ, xếp kệ cho lô chưa có kệ) nên không nêu kệ (null)
        boolean khachTraDaNhap = !tuDonMua && phieu.getPhieuChuyenKho() == null
                && Integer.valueOf(TrangThaiPhieuNhap.COMPLETED.getValue()).equals(phieu.getTrangThai());
        List<ViTriKho> keTraTaiQuay = khachTraDaNhap ? keTraTaiQuay(phieuNhapKhoId, bienTheSanPhamId) : null;
        // Lệnh giữ hàng của phiếu theo lô; phiếu không có lệnh nào là phiếu nhập trước khi có bước xếp kệ, hoặc vào kho
        // không có kệ
        Map<Integer, CanhBao> lenhGiu = khachTraDaNhap && keTraTaiQuay == null ? lenhGiuTheoLo(phieuNhapKhoId) : Map.of();
        boolean khoKhongKe = khachTraDaNhap && keTraTaiQuay == null && lenhGiu.isEmpty()
                && !viTriKhoRepository.existsByKho_Id(phieu.getKho().getId());
        return dsLo.stream()
                .map(ct -> {
                    LoHang lo = ct.getLoHang();
                    List<LoHangKhaiBaoDto.PhanKeDto> keKhiNhap = null;
                    String nguonKe = null;
                    Integer choXepKe = null;
                    Instant xepKeLuc = null;
                    if (khachTraDaNhap) {
                        int soNhap = ct.getSoLuongNhap() != null ? ct.getSoLuongNhap().intValue() : 0;
                        if (keTraTaiQuay != null) {
                            nguonKe = "KE_DA_CHON";
                            // Một kệ: cả số của dòng lên kệ đó; mã hàng trả ở hai dòng khác kệ thì chỉ nêu các kệ
                            keKhiNhap = keTraTaiQuay.stream().map(k -> LoHangKhaiBaoDto.PhanKeDto.builder()
                                    .viTriKhoId(k.getId()).maViTri(k.getMaViTri())
                                    .soLuong(keTraTaiQuay.size() == 1 ? soNhap : null).build()).toList();
                        } else if (!lenhGiu.isEmpty()) {
                            nguonKe = "GIU_CHO_XEP_KE";
                            keKhiNhap = List.of();
                            CanhBao lenh = lenhGiu.get(lo.getId());
                            boolean conCho = lenh != null && Integer.valueOf(0).equals(lenh.getTrangThai());
                            choXepKe = conCho && lenh.getSoLuongHienTai() != null
                                    ? lenh.getSoLuongHienTai().setScale(0, java.math.RoundingMode.HALF_UP).intValue() : 0;
                            xepKeLuc = lenh != null && !conCho ? lenh.getNgayXuLy() : null;
                        } else if (khoKhongKe) {
                            nguonKe = "KHO_KHONG_KE";
                            keKhiNhap = List.of();
                        }
                    }
                    return LoHangKhaiBaoDto.builder()
                            .chiTietPhieuNhapKhoId(ct.getId())
                            .loHangId(lo.getId())
                            .maLo(lo.getMaLo())
                            .ngaySanXuat(lo.getNgaySanXuat())
                            .soLuongNhap(BigDecimal.valueOf(ct.getSoLuongNhap() != null ? ct.getSoLuongNhap().intValue() : 0))
                            .soLuongLoi(BigDecimal.valueOf(tuDonMua && lo.getSoLuongLoi() != null ? lo.getSoLuongLoi() : 0))
                            .viTriKhoId(lo.getViTriKho() != null ? lo.getViTriKho().getId() : null)
                            .maViTri(lo.getViTriKho() != null ? lo.getViTriKho().getMaViTri() : null)
                            .trangThai(lo.getTrangThai())
                            .ghiChu(ct.getGhiChu())
                            .chiTietLoi(loiTheoLo.getOrDefault(lo.getId(), List.of()))
                            .phanKe(keNhapTheoLo.getOrDefault(lo.getId(), List.of()).stream()
                                    .map(k -> LoHangKhaiBaoDto.PhanKeDto.builder()
                                            .viTriKhoId(k.getViTriKho().getId())
                                            .maViTri(k.getViTriKho().getMaViTri())
                                            .soLuong(k.getSoLuong())
                                            .build())
                                    .toList())
                            .keKhiNhap(keKhiNhap)
                            .nguonKeKhiNhap(nguonKe)
                            .choXepKe(choXepKe)
                            .xepKeLuc(xepKeLuc)
                            .build();
                })
                .toList();
    }

    /**
     * Lệnh giữ hàng chờ xếp kệ của phiếu khách trả, theo lô (HoanKeService.lenhKhachTra: mỗi lô một lệnh lúc nhập kho);
     * rỗng khi phiếu không có lệnh nào.
     */
    private Map<Integer, CanhBao> lenhGiuTheoLo(Integer phieuNhapKhoId) {
        if (canhBaoRepository == null) return Map.of();
        Map<Integer, CanhBao> kq = new HashMap<>();
        for (CanhBao cb : canhBaoRepository.lenhCuaPhieuNhap(HoanKeService.nguonPhieuNhap(phieuNhapKhoId))) {
            if (cb.getLoHang() != null) kq.putIfAbsent(cb.getLoHang().getId(), cb);
        }
        return kq;
    }

    /**
     * Kệ người nhận chọn cho hàng đạt của một mã hàng khi khách trả tại quầy, nếu phiếu nhập này do phiếu trả tại quầy lập
     * (theo thứ tự dòng trả, không trùng); null khi phiếu nhập không phải của quầy (hoàn từ phiếu xuất). Rỗng: kho không
     * quản lý kệ, hàng vào phần chưa có kệ.
     */
    private List<ViTriKho> keTraTaiQuay(Integer phieuNhapKhoId, Integer bienTheSanPhamId) {
        if (phieuTraHangRepository == null || chiTietPhieuTraHangRepository == null) return null;
        PhieuTraHang phieuTra = phieuTraHangRepository.findFirstByPhieuNhapKhoIdOrderByIdAsc(phieuNhapKhoId).orElse(null);
        if (phieuTra == null) return null;
        List<Integer> keIds = chiTietPhieuTraHangRepository.findByPhieuTraHangIdOrderByIdAsc(phieuTra.getId()).stream()
                .filter(d -> bienTheSanPhamId.equals(d.getBienTheSanPhamId()) && ChiTietPhieuTraHang.DAT.equals(d.getTinhTrang()))
                .map(ChiTietPhieuTraHang::getViTriKhoId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (keIds.isEmpty()) return List.of();
        Map<Integer, ViTriKho> theoId = new HashMap<>();
        viTriKhoRepository.findAllById(keIds).forEach(k -> theoId.put(k.getId(), k));
        return keIds.stream().map(theoId::get).filter(Objects::nonNull).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void xoaLo(Integer phieuNhapKhoId, Integer chiTietId) {
        // Khóa dòng phiếu trước (cùng thứ tự với khóa lô / nhập kho / hủy phiếu): xóa lô không chạy chen với nhập kho
        PhieuNhapKho phieu = ((PhieuNhapKhoRepository) repository).khoaTheoId(phieuNhapKhoId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.phieuKhongTimThay")));
        KhoDangChon.kiemTra(phieu.getKho(), "Phiếu nhập " + phieu.getSoPhieuNhap());

        if (phieu.getSoPhieuNhap().startsWith("PN-RET-")) {
            throw new CommonException(ThongDiep.of("chungTuKho.phieuHoanTraKhongXoaLo"));
        }

        if (phieu.getTrangThai() != TrangThaiPhieuNhap.DRAFT.getValue()) {
            throw new CommonException(ThongDiep.of("chungTuKho.chiXoaLoKhiNhap"));
        }
        chanKhiDaTraNgay(phieu, "chungTuKho.phieuDaTraNgayKhongSuaLo");
        // Như huyPhieuNhap: phiếu chuyển kho mang lô THẬT của kho gửi (đang có tồn, lịch sử), không phải lô kiểm đếm tạo
        if (phieu.getDonMuaHang() == null) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.phieuNhapLoTuDongKhongXoa", phieu.getSoPhieuNhap()));
        }
        ChiTietPhieuNhapKho ct = chiTietPhieuNhapKhoRepository.findByIdAndPhieuNhapKho_Id(chiTietId, phieuNhapKhoId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.loKhongTimThay")));
        // Dòng dự kiến (chưa có lô) không xóa được qua đây: xóa nó làm mất số cần nhập, phiếu thiếu hàng vẫn nhập kho được
        if (ct.getLoHang() == null) {
            throw new CommonException(HttpStatus.BAD_REQUEST, ThongDiep.of("chungTuKho.loKhongTimThay"));
        }
        Integer bienTheId = ct.getBienTheSanPham().getId();
        LoHang lo = ct.getLoHang();
        // Lô kiểm đếm của phiếu đơn mua luôn ở Tạm khóa. Lô đã Hoạt động (dữ liệu cũ) có thể đã có tồn, lịch sử, phiếu xuất
        // trỏ tới: xóa ở đây vướng ràng buộc hoặc mất dấu vết, nên chỉ cho hủy cả phiếu (hủy phiếu bỏ qua lô Hoạt động).
        if (lo != null && !"TAM_KHOA".equals(lo.getTrangThai())) {
            throw new CommonException(HttpStatus.CONFLICT,
                    ThongDiep.of("chungTuKho.loKhongXoaDuocOPhieuNhap", lo.getMaLo(), tenTrangThaiLo(lo.getTrangThai())));
        }
        if (lo != null) {
            // Chi tiết lỗi đi theo lô; dòng biên bản trả hàng (nếu đã lập) chỉ còn giữ mã lô và biên bản bị đánh dấu lệch
            chiTietLoiLoHangRepository.deleteByLoHangId(lo.getId());
            if (loHangKeNhapRepository != null) loHangKeNhapRepository.xoaCuaLo(lo.getId());
            chiTietTraHangNccRepository.boLienKetLo(lo.getId());
        }
        chiTietPhieuNhapKhoRepository.delete(ct);
        if (lo != null) {
            loHangRepository.delete(lo);
        }

        // Cập nhật lại dòng draft
        Optional<ChiTietPhieuNhapKho> dongDraftOpt = chiTietPhieuNhapKhoRepository
                .findFirstByPhieuNhapKho_IdAndBienTheSanPham_IdAndLoHangIsNull(phieuNhapKhoId, bienTheId);
        if (dongDraftOpt.isPresent()) {
            ChiTietPhieuNhapKho dongDraft = dongDraftOpt.get();
            List<ChiTietPhieuNhapKho> dsConLai = chiTietPhieuNhapKhoRepository.findDeclaredLots(phieuNhapKhoId, bienTheId);
            int dat = dsConLai.stream().mapToInt(c -> c.getLoHang().getSoLuongNhap() != null ? c.getLoHang().getSoLuongNhap() : c.getSoLuongNhap().intValue()).sum();
            int loi = dsConLai.stream().mapToInt(c -> c.getLoHang().getSoLuongLoi() != null ? c.getLoHang().getSoLuongLoi() : 0).sum();
            dongDraft.setSoLuongDatQc(dat);
            dongDraft.setSoLuongLoiQc(loi);
            int canNhap = dongDraft.getSoLuongNhap() != null ? dongDraft.getSoLuongNhap().intValue() : 0;
            if (dat + loi >= canNhap && canNhap > 0) {
                dongDraft.setTrangThaiKiemDem("DA_HOAN_TAT");
            } else if (dat + loi > 0) {
                dongDraft.setTrangThaiKiemDem("DANG_KIEM_DEM");
            } else {
                dongDraft.setTrangThaiKiemDem("CHO_KIEM_DEM");
            }
            chiTietPhieuNhapKhoRepository.save(dongDraft);
        }
    }

    @Transactional(readOnly = true)
    public ChiTietPhieuNhapKhoDto getDetail(Integer id) {
        PhieuNhapKho phieu = repository.findById(id)
                .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.phieuNhapIdKhongTimThay", id)));
        KhoDangChon.kiemTraXem(phieu.getKho(), "Phiếu nhập " + phieu.getSoPhieuNhap());

        Integer phieuXuatGocId = null;
        if (phieu.getPhieuChuyenKho() != null) {
            phieuXuatGocId = phieu.getPhieuChuyenKho().getId();
        }

        Map<Integer, PhieuNhapKhoItemDto> itemsMap = new LinkedHashMap<>();
        List<ChiTietPhieuNhapKho> danhSachNhapTheoLo = chiTietPhieuNhapKhoRepository.findAllByPhieuNhapKhoIdAndCoLo(id);

        for (ChiTietPhieuNhapKho ct : phieu.getChiTietPhieuNhapKhos()) {
            Integer btId = ct.getBienTheSanPham().getId();
            BienTheSanPham bt = ct.getBienTheSanPham();
            PhieuNhapKhoItemDto dto = itemsMap.computeIfAbsent(btId, k -> PhieuNhapKhoItemDto.builder()
                    .bienTheSanPhamId(btId)
                    .sku(bt.getMaSku())
                    .tenBienThe(bt.getSanPham().getTenSanPham())
                    .mauSac(bt.getMauSac() != null ? bt.getMauSac().getTenMau() : null)
                    .kichCo(bt.getSize() != null ? bt.getSize().getTenSize() : null)
                    .maMauHex(bt.getMauSac() != null ? bt.getMauSac().getMaMauHex() : null)
                    .anh(com.dev.backend.utils.HienThiBienThe.anh(bt))
                    .sanPhamId(bt.getSanPham().getId())
                    .maVachSku(bt.getMaVachSku())
                    .maVachNcc(new ArrayList<>())
                    .soLuongCanNhap(BigDecimal.ZERO)
                    .soLuongDaKhaiBao(BigDecimal.ZERO)
                    .soLuongDatQc(0)
                    .soLuongLoiQc(0)
                    .soLoDaKhoa(0)
                    .trangThaiKiemDem("CHO_KIEM_DEM")
                    .build());

            if (ct.getLoHang() == null) {
                // Cộng dồn như máy chủ tính phần giữ (sumDuKienPhieuNhapCungDon): phiếu cũ có thể có hai dòng dự kiến
                // cùng biến thể (trước khi chặn mỗi biến thể một dòng)
                dto.setSoLuongCanNhap(dto.getSoLuongCanNhap().add(ct.getSoLuongNhap() != null ? ct.getSoLuongNhap() : BigDecimal.ZERO));
                if (ct.getTrangThaiKiemDem() != null) {
                    dto.setTrangThaiKiemDem(ct.getTrangThaiKiemDem());
                }
            } else {
                BigDecimal slMoi = ct.getSoLuongNhap() != null ? ct.getSoLuongNhap() : BigDecimal.ZERO;
                dto.setSoLuongDaKhaiBao(dto.getSoLuongDaKhaiBao().add(slMoi));
                if (phieu.getDonMuaHang() == null) {
                    dto.setSoLuongCanNhap(dto.getSoLuongDaKhaiBao());
                }
            }
        }

        // Tính toán các chỉ số QC chi tiết theo từng biến thể từ các lô đã khai báo.
        // Như completePhieuNhap: số trên lô chỉ là số kiểm đếm của phiếu từ đơn mua. Phiếu khách trả, chuyển kho dùng lô thật
        // đã xuất (số trên lô là số nhập ban đầu từ nhà cung cấp): số nhận lấy trên dòng phiếu, không có hàng không đạt.
        boolean tuDonMua = phieu.getDonMuaHang() != null;
        for (PhieuNhapKhoItemDto dto : itemsMap.values()) {
            Integer btId = dto.getBienTheSanPhamId();
            List<ChiTietPhieuNhapKho> lotsForBt = danhSachNhapTheoLo.stream()
                    .filter(ct -> ct.getBienTheSanPham().getId().equals(btId))
                    .toList();

            int dat = lotsForBt.stream()
                    .mapToInt(ct -> tuDonMua && ct.getLoHang().getSoLuongNhap() != null ? ct.getLoHang().getSoLuongNhap()
                            : ct.getSoLuongNhap() != null ? ct.getSoLuongNhap().intValue() : 0)
                    .sum();
            int loi = !tuDonMua ? 0 : lotsForBt.stream()
                    .mapToInt(ct -> ct.getLoHang().getSoLuongLoi() != null ? ct.getLoHang().getSoLuongLoi() : 0)
                    .sum();

            dto.setSoLuongDatQc(dat);
            dto.setSoLuongLoiQc(loi);
            dto.setSoLoDaKhoa(lotsForBt.size());

            int canNhap = dto.getSoLuongCanNhap() != null ? dto.getSoLuongCanNhap().intValue() : 0;
            boolean daDu = (dat + loi >= canNhap) && canNhap > 0;
            dto.setDaDuLo(daDu);

            if (!"DA_HOAN_TAT".equals(dto.getTrangThaiKiemDem())) {
                if (daDu) {
                    dto.setTrangThaiKiemDem("DA_HOAN_TAT");
                } else if (dat + loi > 0) {
                    dto.setTrangThaiKiemDem("DANG_KIEM_DEM");
                } else {
                    dto.setTrangThaiKiemDem("CHO_KIEM_DEM");
                }
            }
        }

        List<PhieuNhapKhoItemDto> items = new ArrayList<>(itemsMap.values());

        // Mã vạch NCC đã liên kết của các biến thể trong phiếu (theo NCC của phiếu): màn kiểm đếm nhận mã không cần gọi máy chủ
        if (phieu.getNhaCungCap() != null && !itemsMap.isEmpty()) {
            for (Object[] dong : maVachNhaCungCapRepository.findBarcodeTheoBienThe(phieu.getNhaCungCap().getId(), itemsMap.keySet())) {
                PhieuNhapKhoItemDto item = itemsMap.get(((Number) dong[0]).intValue());
                if (item != null) item.getMaVachNcc().add((String) dong[1]);
            }
        }

        // Tổng số lượng Đạt, Lỗi và Tiến độ toàn phiếu
        int tongDat = items.stream().mapToInt(i -> i.getSoLuongDatQc() != null ? i.getSoLuongDatQc() : 0).sum();
        int tongLoi = items.stream().mapToInt(i -> i.getSoLuongLoiQc() != null ? i.getSoLuongLoiQc() : 0).sum();
        int tongCanNhap = items.stream().mapToInt(i -> i.getSoLuongCanNhap() != null ? i.getSoLuongCanNhap().intValue() : 0).sum();
        double tienDo = tongCanNhap > 0
                ? Math.min(100.0, Math.round(((double) (tongDat + tongLoi) / tongCanNhap) * 1000.0) / 10.0)
                : 100.0;

        // Chốt chặn Safety Lock (Hàng lỗi và Biên bản RTV)
        Optional<BienBanTraHangNcc> rtvOpt = bienBanTraHangNccRepository.findByPhieuNhapKho_Id(phieu.getId())
                .filter(BienBanTraHangNcc::dangHieuLuc);
        boolean coBienBanRtv = rtvOpt.isPresent();
        String maBienBanRtv = rtvOpt.map(BienBanTraHangNcc::getMaBienBan).orElse(null);
        Integer tongLoiBienBan = rtvOpt.map(b -> b.getTongSoLuongLoi() != null ? b.getTongSoLuongLoi() : 0).orElse(null);
        // Lập biên bản xong rồi xóa / khóa lại lô lỗi: biên bản không còn khớp, phải lập lại (chỉ xét khi phiếu còn Nháp)
        boolean bienBanLech = coBienBanRtv && phieu.getTrangThai() == TrangThaiPhieuNhap.DRAFT.getValue()
                && !bienBanTraHangService.khopHangLoiHienTai(rtvOpt.get());
        // Biên bản chưa ghi người giao hàng đã ký: chưa gửi nhà cung cấp nên chưa nhập kho được
        boolean bienBanChoKy = coBienBanRtv && !bienBanLech && phieu.getTrangThai() == TrangThaiPhieuNhap.DRAFT.getValue()
                && bienBanTraHangService.choNguoiGiaoKy(rtvOpt.get());
        boolean safetyLock = (tongLoi > 0 && !coBienBanRtv) || bienBanLech || bienBanChoKy;

        boolean allItemsDone = !items.isEmpty() && items.stream().allMatch(i -> Boolean.TRUE.equals(i.getDaDuLo()) || "DA_HOAN_TAT".equals(i.getTrangThaiKiemDem()));
        boolean coTheNhapKho = (phieu.getTrangThai() == TrangThaiPhieuNhap.DRAFT.getValue()) && allItemsDone && !safetyLock;

        ChiTietPhieuNhapKhoDto.ChiTietPhieuNhapKhoDtoBuilder builder = ChiTietPhieuNhapKhoDto.builder()
                .id(phieu.getId())
                .phieuXuatGocId(phieuXuatGocId)
                .soPhieuNhap(phieu.getSoPhieuNhap())
                .trangThai(phieu.getTrangThai())
                .ngayNhap(phieu.getNgayNhap())
                .khoId(phieu.getKho().getId())
                .tenKho(phieu.getKho().getTenKho())
                .items(items)
                .tienDoKiemDem(tienDo)
                .tongSoLuongDat(tongDat)
                .tongSoLuongLoi(tongLoi)
                .coBienBanRtv(coBienBanRtv)
                .maBienBanRtv(maBienBanRtv)
                .safetyLock(safetyLock)
                .coTheNhapKho(coTheNhapKho)
                .tongLoiBienBan(tongLoiBienBan)
                .bienBanLech(bienBanLech)
                .tongTien(phieu.getTongTien())
                .cheDoXacNhanChatLuong(cheDoXacNhanChatLuong())
                .tienToMaLo(tienToMaLo())
                .khoCoKe(phieu.getKho() != null && viTriKhoRepository.existsByKho_Id(phieu.getKho().getId()))
                .tenNguoiNhap(phieu.getNguoiNhap() != null ? phieu.getNguoiNhap().getHoTen() : null)
                .tenNguoiDuyet(phieu.getNguoiDuyet() != null ? phieu.getNguoiDuyet().getHoTen() : null);

        if (phieu.getDonMuaHang() == null) {
            boolean isReturn = phieu.getPhieuChuyenKho() != null && phieu.getKho().getId().equals(phieu.getPhieuChuyenKho().getKhoXuat().getId());
            builder.loaiNhap(isReturn ? "Nhập hoàn trả (Hủy chuyển kho)" : "Chuyển kho nội bộ");

            // Phiếu nhập chuyển kho: kho hàng đi ra lấy từ phiếu chuyển gốc nên có ngay cả khi chưa nhận hàng (sổ kho chỉ có
            // sau khi nhập). Phiếu hoàn trả (hủy chuyển): hàng quay về từ hàng đi đường, chưa từng tới kho đích → giữ cách
            // cũ (sổ kho), không ghi tên kho đích để khỏi hiểu nhầm kho đích gửi trả.
            PhieuChuyenKho goc = phieu.getPhieuChuyenKho();
            if (goc != null) builder.soPhieuChuyenKhoGoc(goc.getSoPhieuChuyen());
            if (goc != null && !isReturn && goc.getKhoXuat() != null) {
                builder.tenKhoChuyenTu(goc.getKhoXuat().getTenKho());
            } else {
                List<String> tenKhoNguonList = lichSuGiaoDichKhoRepository.findTenKhoNguonByPhieuNhap(id);
                if (!tenKhoNguonList.isEmpty()) builder.tenKhoChuyenTu(tenKhoNguonList.get(0));
            }
        } else {
            builder.loaiNhap("Nhập từ đơn mua hàng");
            builder.donMuaHangId(phieu.getDonMuaHang().getId()).soDonMua(phieu.getDonMuaHang().getSoDonMua());
            if (phieu.getNhaCungCap() != null) {
                builder.nhaCungCapId(phieu.getNhaCungCap().getId()).tenNhaCungCap(phieu.getNhaCungCap().getTenNhaCungCap());
            }
        }
        return builder.build();
    }

    /** Cấu hình KIEM_DEM_XAC_NHAN; thiếu hoặc sai giá trị thì dùng mặc định "Quét tiếp là Đạt". */
    private String cheDoXacNhanChatLuong() {
        String giaTri = cauHinhHeThongRepository.findById(DieuHanhHeThongServiceImpl.CAU_HINH_KIEM_DEM_XAC_NHAN)
                .map(CauHinhHeThong::getGiaTri)
                .orElse(null);
        return DieuHanhHeThongServiceImpl.KIEM_DEM_QUET_THE_TUNG_CAI.equals(giaTri)
                ? DieuHanhHeThongServiceImpl.KIEM_DEM_QUET_THE_TUNG_CAI
                : DieuHanhHeThongServiceImpl.KIEM_DEM_QUET_TIEP_LA_DAT;
    }

    /** Cấu hình MA_LO_TIEN_TO; thiếu hoặc sai dạng thì dùng mặc định "LO". */
    private String tienToMaLo() {
        String giaTri = cauHinhHeThongRepository.findById(DieuHanhHeThongServiceImpl.CAU_HINH_MA_LO_TIEN_TO)
                .map(CauHinhHeThong::getGiaTri)
                .orElse(null);
        return giaTri != null && DieuHanhHeThongServiceImpl.TIEN_TO_MA_PATTERN.matcher(giaTri).matches()
                && !DieuHanhHeThongServiceImpl.laTienToMaLoTrungTheLenh(giaTri)
                ? giaTri
                : DieuHanhHeThongServiceImpl.MA_LO_TIEN_TO_MAC_DINH;
    }

    private String generateSoPhieu() {
        // Ngày trong số phiếu theo lịch Việt Nam, không theo múi giờ của máy chủ
        String dateStr = java.time.LocalDate.now(MUI_GIO_VN).format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        String prefix = "PN" + dateStr;
        long countToday = ((PhieuNhapKhoRepository) repository).countBySoPhieuPrefix(prefix);
        return prefix + (countToday + 1);
    }

    private boolean isDuplicateSoPhieu(Exception ex) {
        Throwable cause = ex;
        while (cause != null) {
            if (cause.getMessage() != null && cause.getMessage().contains("uk_phieu_nhap_kho_so_phieu")) return true;
            cause = cause.getCause();
        }
        return false;
    }

    /** Trùng khóa duy nhất của lô (biến thể, mã lô, ngày sản xuất). */
    private boolean isDuplicateLoHang(Exception ex) {
        Throwable cause = ex;
        while (cause != null) {
            if (cause.getMessage() != null && cause.getMessage().contains("unique_bien_the_lo")) return true;
            cause = cause.getCause();
        }
        return false;
    }
    @Transactional
    public PhieuNhapKho createReturnImportDraft(Integer phieuXuatKhoId, String ghiChu) {
        PhieuXuatKho px = phieuXuatKhoRepository.findById(phieuXuatKhoId)
                .orElseThrow(() -> new LoiChungException(ThongDiep.of("chungTuKho.phieuXuatKhoKhongTimThay")));

        DonBanHang donBanHang = px.getDonBanHang();
        if (donBanHang == null || donBanHang.getTrangThai() != 6) {
            throw new LoiChungException(ThongDiep.of("chungTuKho.phieuXuatKhongThuocDonHoanTra"));
        }

        Kho khoNhan = px.getKho() != null ? px.getKho() : donBanHang.getKhoXuat();
        if (khoNhan == null) {
            throw new LoiChungException(ThongDiep.of("chungTuKho.khongXacDinhKhoNhanTra"));
        }

        // Tạo số phiếu
        String dateStr = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        String prefix = "PN-RET-" + dateStr;
        long countToday = ((PhieuNhapKhoRepository) repository).countBySoPhieuPrefix(prefix);
        String soPhieuNhap = prefix + (countToday + 1);

        // Tạo phiếu nhập Nháp
        PhieuNhapKho pn = PhieuNhapKho.builder()
                .soPhieuNhap(soPhieuNhap)
                .kho(khoNhan)
                .ngayNhap(null)
                .trangThai(TrangThaiPhieuNhap.DRAFT.getValue())
                .ghiChu(ghiChu != null ? ghiChu : "Nhập hoàn trả từ phiếu xuất: " + px.getSoPhieuXuat())
                .tongTien(BigDecimal.ZERO)
                .build();
        pn = repository.save(pn);

        BigDecimal tongTienNhap = BigDecimal.ZERO;

        // Lấy chi tiết xuất kho có gắn Lô Hàng
        List<ChiTietPhieuXuatKho> dsChiTietXuat = entityManager.createQuery(
                        "SELECT ct FROM ChiTietPhieuXuatKho ct WHERE ct.phieuXuatKho.id = :pxId AND ct.loHang IS NOT NULL", ChiTietPhieuXuatKho.class)
                .setParameter("pxId", px.getId())
                .getResultList();

        for (ChiTietPhieuXuatKho ctXuat : dsChiTietXuat) {
            BigDecimal slHoanTra = ctXuat.getSoLuongXuat();
            BigDecimal donGia = ctXuat.getGiaVon() != null ? ctXuat.getGiaVon() : BigDecimal.ZERO;

            ChiTietPhieuNhapKho ctNhap = ChiTietPhieuNhapKho.builder()
                    .phieuNhapKho(pn)
                    .bienTheSanPham(ctXuat.getBienTheSanPham())
                    .loHang(ctXuat.getLoHang())
                    .soLuongNhap(slHoanTra)
                    .donGia(donGia)
                    .ghiChu("Hoàn trả từ lô: " + ctXuat.getLoHang().getMaLo())
                    .build();
            chiTietPhieuNhapKhoRepository.save(ctNhap);

            tongTienNhap = tongTienNhap.add(donGia.multiply(slHoanTra));
        }

        pn.setTongTien(tongTienNhap);
        PhieuNhapKho daLuuPn = repository.save(pn);
        // Kho đã lập phiếu nhập hoàn trả: thông báo "lập phiếu nhập hoàn trả" của đơn coi như xong
        if (thongBaoXuatKhoService != null) thongBaoXuatKhoService.daLapPhieuNhapHoanTra(donBanHang.getId());
        return daLuuPn;
    }

    // ==================== In tem theo phiếu nhập ====================

    /**
     * Danh sách phiếu nhập (màn Phiếu nhập kho, ô tìm kiếm toàn hệ thống): người không phải quản trị viên chỉ thấy phiếu
     * của kho mình được phân (SRS 4.4 "Goods Receipt" Restricted), cùng quy tắc {@link KhoDangChon#duocXem} của trang
     * chi tiết. Trước đây bộ lọc chung không lọc kho nên danh sách hiện cả phiếu kho khác, bấm vào thì bị chặn.
     * Gọi nội bộ (không qua HTTP) hoặc quản trị viên: không giới hạn.
     */
    @Override
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<PhieuNhapKho> filter(com.dev.backend.dto.request.BaseFilterRequest request) {
        com.dev.backend.dto.response.entities.NguoiDungAuthInfo nguoiDung = SecurityContextHolder.getUser();
        if (nguoiDung == null || request == null
                || (nguoiDung.getVaiTro() != null && nguoiDung.getVaiTro().contains(IRoleType.quan_tri_vien))) {
            return super.filter(request);
        }
        List<Integer> khoIds = new ArrayList<>();
        if (nguoiDung.getPhanQuyenNguoiDungKhos() != null) {
            nguoiDung.getPhanQuyenNguoiDungKhos().forEach(pq -> {
                if (pq != null && pq.getKho() != null && pq.getKho().getId() != null) khoIds.add(pq.getKho().getId());
            });
        }
        if (khoIds.isEmpty()) khoIds.add(-1);
        List<com.dev.backend.dto.request.FilterCriteria> dieuKien = new ArrayList<>(
                request.getFilters() == null ? List.of() : request.getFilters());
        dieuKien.add(com.dev.backend.dto.request.FilterCriteria.builder()
                .fieldName("kho.id")
                .operation(com.dev.backend.constant.enums.FilterOperation.IN)
                .value(khoIds)
                .logicType(com.dev.backend.constant.enums.FilterLogicType.AND)
                .build());
        request.setFilters(dieuKien);
        return super.filter(request);
    }

    /** Số phiếu tối đa trong hộp "In tem theo phiếu nhập". */
    private static final int SO_PHIEU_IN_TEM_TOI_DA = 50;

    /**
     * Phiếu nhập đã hoàn tất mới nhất (hộp "In tem theo phiếu nhập" ở màn Giá bán & tem mã vạch), chỉ của các kho người
     * dùng xem được (quản trị viên: mọi kho), cùng quy tắc {@link KhoDangChon#duocXem}.
     */
    @Transactional(readOnly = true)
    public List<com.dev.backend.dto.response.customize.PhieuNhapInTemDto> phieuDaHoanTatInTem(Integer soPhieu) {
        int soDong = soPhieu == null ? 20 : Math.max(1, Math.min(soPhieu, SO_PHIEU_IN_TEM_TOI_DA));
        com.dev.backend.dto.response.entities.NguoiDungAuthInfo nguoiDung = SecurityContextHolder.getUser();
        boolean tatCaKho = nguoiDung == null
                || (nguoiDung.getVaiTro() != null && nguoiDung.getVaiTro().contains(IRoleType.quan_tri_vien));
        List<Integer> khoIds = new ArrayList<>();
        if (!tatCaKho && nguoiDung.getPhanQuyenNguoiDungKhos() != null) {
            nguoiDung.getPhanQuyenNguoiDungKhos().forEach(pq -> {
                if (pq != null && pq.getKho() != null && pq.getKho().getId() != null) khoIds.add(pq.getKho().getId());
            });
        }
        if (khoIds.isEmpty()) khoIds.add(-1);
        return ((PhieuNhapKhoRepository) repository).phieuDaHoanTatInTem(TrangThaiPhieuNhap.COMPLETED.getValue(), tatCaKho, khoIds,
                        org.springframework.data.domain.PageRequest.of(0, soDong))
                .stream()
                .map(dong -> {
                    Integer phieuId = ((Number) dong[0]).intValue();
                    long soSku = dong[5] instanceof Number n ? n.longValue() : 0L;
                    BigDecimal tong = dong[6] instanceof BigDecimal bd ? bd : new BigDecimal(String.valueOf(dong[6]));
                    if (soSku == 0) {
                        // Phiếu không có dòng lô nào (dữ liệu cũ): đếm như soLuongInTem (dòng dự kiến), hiếm nên đọc riêng
                        Map<Integer, Integer> soLuong = repository.findById(phieuId)
                                .map(p -> soLuongThucNhan(p.getChiTietPhieuNhapKhos())).orElse(Map.of());
                        soSku = soLuong.size();
                        tong = BigDecimal.valueOf(soLuong.values().stream().mapToLong(Integer::longValue).sum());
                    }
                    return com.dev.backend.dto.response.customize.PhieuNhapInTemDto.builder()
                            .id(phieuId)
                            .soPhieuNhap((String) dong[1])
                            .ngayNhap((Instant) dong[2])
                            .tenKho((String) dong[3])
                            .tenNhaCungCap((String) dong[4])
                            .soSku(soSku)
                            .tongSoLuong(tong)
                            .build();
                })
                .toList();
    }

    /**
     * Số tem theo phiếu nhập đã hoàn tất: số lượng THỰC NHẬN của từng biến thể (soLuongThucNhan), kèm thông tin để in tem.
     */
    @Transactional(readOnly = true)
    public List<com.dev.backend.dto.response.customize.DongInTemDto> soLuongInTem(Integer id) {
        PhieuNhapKho phieu = repository.findById(id)
                .orElseThrow(() -> new CommonException(ThongDiep.of("chungTuKho.phieuNhapIdKhongTimThay", id)));
        KhoDangChon.kiemTraXem(phieu.getKho(), "Phiếu nhập " + phieu.getSoPhieuNhap());
        if (!Objects.equals(phieu.getTrangThai(), TrangThaiPhieuNhap.COMPLETED.getValue())) {
            throw new CommonException(ThongDiep.of("chungTuKho.phieuNhapChuaHoanTatInTem", phieu.getSoPhieuNhap()));
        }
        Map<Integer, Integer> soLuong = soLuongThucNhan(phieu.getChiTietPhieuNhapKhos());
        return temSanPhamService.dongTheoIds(new ArrayList<>(soLuong.keySet()), soLuong);
    }

    /**
     * Số lượng thực nhận theo biến thể, giữ thứ tự dòng. Phiếu có dòng lô: chỉ cộng các dòng lô — số đạt kiểm đếm đã vào
     * tồn (phiếu từ đơn mua: số đạt; chuyển kho, hoàn trả: số nhập); biến thể chỉ có dòng dự kiến là không nhận được gì
     * nên không có mặt. Phiếu không có dòng lô nào (dữ liệu cũ): lấy dòng dự kiến — số đạt kiểm đếm nếu có, chưa có thì
     * số nhập. Biến thể cộng lại ra 0 (vd. lô chỉ có hàng lỗi) cũng không có mặt: không có hàng để dán tem.
     */
    static Map<Integer, Integer> soLuongThucNhan(List<ChiTietPhieuNhapKho> dsDong) {
        List<ChiTietPhieuNhapKho> ds = dsDong == null ? List.of()
                : dsDong.stream().filter(ct -> ct.getBienTheSanPham() != null).toList();
        boolean coLo = ds.stream().anyMatch(ct -> ct.getLoHang() != null);
        Map<Integer, BigDecimal> tong = new LinkedHashMap<>();
        for (ChiTietPhieuNhapKho ct : ds) {
            if (coLo != (ct.getLoHang() != null)) continue;
            BigDecimal soNhap = ct.getSoLuongNhap() != null ? ct.getSoLuongNhap() : BigDecimal.ZERO;
            BigDecimal so = !coLo && ct.getSoLuongDatQc() != null && ct.getSoLuongDatQc() > 0
                    ? BigDecimal.valueOf(ct.getSoLuongDatQc())
                    : soNhap;
            tong.merge(ct.getBienTheSanPham().getId(), so, BigDecimal::add);
        }
        Map<Integer, Integer> kq = new LinkedHashMap<>();
        tong.forEach((btId, so) -> {
            int soNguyen = so.setScale(0, java.math.RoundingMode.FLOOR).intValue();
            if (soNguyen > 0) kq.put(btId, soNguyen);
        });
        return kq;
    }
}