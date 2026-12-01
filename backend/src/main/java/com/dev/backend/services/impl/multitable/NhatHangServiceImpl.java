package com.dev.backend.services.impl.multitable;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.variables.IChuyenKho;
import com.dev.backend.constant.variables.IHanhDong;
import com.dev.backend.constant.variables.IRoleType;
import com.dev.backend.constant.variables.ITable;
import com.dev.backend.constant.variables.ITrangThaiDonBanHang;
import com.dev.backend.constant.variables.ITrangThaiPhieuXuat;
import com.dev.backend.dto.request.DonChoXuatFilterRequest;
import com.dev.backend.dto.request.PhanBoLoNhatHangRequest;
import com.dev.backend.dto.request.PhanCongNguoiNhatRequest;
import com.dev.backend.dto.request.PickLoHangRequest;
import com.dev.backend.dto.request.TaoPickListRequest;
import com.dev.backend.dto.request.QuetBarcodeRequest;
import com.dev.backend.dto.response.customize.DonChoXuatDto;
import com.dev.backend.dto.response.customize.HangCanHoanKeDto;
import com.dev.backend.dto.response.customize.KeNhatDto;
import com.dev.backend.dto.response.customize.KetQuaQuetBarcodeDto;
import com.dev.backend.dto.response.customize.LoKhaDungNhatHangDto;
import com.dev.backend.dto.response.customize.NguoiNhatHopLeDto;
import com.dev.backend.dto.response.customize.PhanBoLoDto;
import com.dev.backend.dto.response.entities.ChiTietNhatHangDto;
import com.dev.backend.dto.response.entities.DanhSachNhatHangDto;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.entities.*;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.mapper.ChiTietNhatHangMapper;
import com.dev.backend.mapper.DanhSachNhatHangMapper;
import com.dev.backend.repository.*;
import com.dev.backend.services.impl.entities.LichSuThayDoiService;
import com.dev.backend.services.impl.entities.PhieuXuatKhoService;
import com.dev.backend.services.impl.entities.ThongBaoXuatKhoService;
import com.dev.backend.services.impl.entities.ThongBaoXuatKhoService.GiaiDoanHuy;
import com.dev.backend.services.impl.kiemke.HoanKeService;
import com.dev.backend.services.impl.kiemke.KhoaKiemKeGuard;
import com.dev.backend.services.impl.kiemke.PhanBoKeService;
import com.dev.backend.utils.PhanBoLoFifo;
import com.dev.backend.utils.SauCommit;
import com.dev.backend.utils.KhoDangChon;
import com.dev.backend.utils.SoChungTu;
import com.dev.backend.services.multitable.NhatHangService;
import com.dev.backend.services.KenhBanHangDongBoService;
import com.dev.backend.workers.OmnichannelOrderSyncJob;
import com.dev.backend.event.InventoryRestockedEvent;
import org.springframework.context.ApplicationEventPublisher;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import com.dev.backend.i18n.ThongDiep;

@Service
@Slf4j
public class NhatHangServiceImpl implements NhatHangService {

    static final String LOI_NGUOI_NHAT_NGUNG_HOAT_DONG = ThongDiep.vi("khoVanHanh.nguoiNhatNgungHoatDong");
    static final String LOI_GIAO_QUAN_TRI_VIEN = ThongDiep.vi("khoVanHanh.khongGiaoChoQuanTriVien");

    /** Vai trò giao nhặt được (cùng kho với phiếu). Quản trị viên không thuộc kho nào: chỉ tự nhận việc cho mình. */
    static final Set<String> VAI_TRO_NHAT_HANG = Set.of(IRoleType.nhan_vien_kho, IRoleType.quan_ly_kho);

    /** Loại phiếu nhặt (DTO, bộ lọc danh sách), suy ra từ danh_sach_nhat_hang.phieu_xuat_kho_id. */
    public static final String LOAI_BAN_HANG = "BAN_HANG";
    public static final String LOAI_CHUYEN_KHO = "CHUYEN_KHO";

    /** Lý do ở màn Hàng cần hoàn kệ, theo loại phiếu nhặt của lệnh trả kệ. */
    static final String LY_DO_HOAN_KE_DON_HUY = ThongDiep.vi("khoVanHanh.lyDoHoanKeDonHuy");
    static final String LY_DO_HOAN_KE_CHUYEN_KHO_HUY = ThongDiep.vi("khoVanHanh.lyDoHoanKeChuyenKhoHuy");

    /** Số lần thử số kế tiếp khi mã phiếu nhặt vừa sinh đã có. */
    private static final int SO_LAN_THU_MA = 5;

    /** Hai giao dịch cùng lấy một mã phiếu nhặt: khóa duy nhất uk_ma_pick_list chặn giao dịch sau. */
    public static final String LOI_TRUNG_MA_PHIEU_NHAT = ThongDiep.vi("khoVanHanh.trungMaPhieuNhat");

    @Autowired
    private DonBanHangRepository donBanHangRepository;

    @Autowired
    private ThongBaoXuatKhoService thongBaoXuatKhoService;

    @Autowired
    private DanhSachNhatHangRepository danhSachNhatHangRepository;

    @Autowired
    private ChiTietNhatHangRepository chiTietNhatHangRepository;

    @Autowired
    private TonKhoTheoLoRepository tonKhoTheoLoRepository;

    @Autowired
    private KhoRepository khoRepository;

    @Autowired
    private NguoiDungRepository nguoiDungRepository;

    @Autowired
    private PhanQuyenNguoiDungKhoRepository phanQuyenNguoiDungKhoRepository;

    @Autowired
    private ChiTietNhatHangMapper chiTietNhatHangMapper;

    @Autowired
    private DanhSachNhatHangMapper danhSachNhatHangMapper;

    @Autowired
    private LichSuThayDoiService lichSuThayDoiService;

    @Autowired
    private PhieuXuatKhoRepository phieuXuatKhoRepository;

    @Autowired
    private PhieuXuatKhoService phieuXuatKhoService;

    @Autowired
    private ChiTietPhieuXuatKhoRepository chiTietPhieuXuatKhoRepository;

    @Autowired
    private CanhBaoRepository canhBaoRepository;

    @Autowired
    private ChiTietDonBanHangRepository chiTietDonBanHangRepository;

    @Autowired
    private com.dev.backend.websocket.OutboundWebSocketHandler outboundWebSocketHandler;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private com.dev.backend.services.multitable.BangChungDongGoiService bangChungDongGoiService;

    // @Lazy: KenhBanHangDongBoService -> OmnichannelOrderSyncJob -> NhatHangService là vòng phụ thuộc, tiêm thẳng thì Spring không khởi động
    @Autowired(required = false)
    @Lazy
    private KenhBanHangDongBoService kenhBanHangDongBoService;

    @Autowired
    private PhanBoLoNhatHangRepository phanBoLoNhatHangRepository;

    @Autowired
    private LoHangRepository loHangRepository;

    @Autowired
    private LoDangGiuService loDangGiuService;

    /** Chốt chặn kiểm kê khoanh vùng; null khi unit test dựng tay. */
    @Autowired(required = false)
    private KhoaKiemKeGuard khoaKiemKeGuard;

    /** Chia phân bổ lô ra kệ (kiểm kê khoanh vùng 8.2); null khi unit test dựng tay. */
    @Autowired(required = false)
    private PhanBoKeService phanBoKeService;

    /**
     * Lệnh hoàn kệ theo lô (bớt sổ kệ nơi đã nhặt, giữ hàng tới khi cất lại); null khi unit test dựng tay — khi đó lệnh
     * ghi kiểu cũ, chỉ theo mã hàng.
     */
    @Autowired(required = false)
    private HoanKeService hoanKeService;

    /** Kệ đang chứa hàng của lệnh hoàn kệ (chỗ cất về); null khi unit test dựng tay — khi đó không kèm kệ. */
    @Autowired(required = false)
    private TonKhoViTriRepository tonKhoViTriRepository;

    /** Số phiếu nhập khách trả của lệnh giữ hàng khách trả (khối nhắc lệnh cũ); null khi unit test dựng tay. */
    @Autowired(required = false)
    private PhieuNhapKhoRepository phieuNhapKhoRepository;

    @Autowired
    private GiuChoChuyenKhoService giuChoChuyenKhoService;

    @Autowired
    private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public Page<DonChoXuatDto> getDonChoXuat(DonChoXuatFilterRequest filterRequest) {
        Integer khoId = SecurityContextHolder.getKhoId();
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();

        if (authUser == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nguoiDungChuaXacThucHeThong"));
        }

        boolean isAdmin = authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_tri_vien);
        if (isAdmin && filterRequest.getKhoId() != null) {
            khoId = filterRequest.getKhoId();
        }

        if (khoId == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.chonNguCanhKho"));
        }

        final Integer finalKhoId = khoId;

        // Xây dựng Specification lọc đơn hàng chờ xuất
        Specification<DonBanHang> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Chỉ lấy đơn bán hàng
            predicates.add(cb.equal(root.get("loaiChungTu"), "don_ban_hang"));

            // 1 Chờ nhặt hàng; 2 Đã xuất một phần (dữ liệu cũ) nhặt tiếp phần còn lại — phiếu xuất bán hàng chỉ sinh
            // từ phiếu nhặt nên đơn 2 không còn đường nào khác để xuất nốt
            predicates.add(root.get("trangThai").in(ITrangThaiDonBanHang.CHO_NHAT_HANG, ITrangThaiDonBanHang.DANG_XUAT_KHO));

            // Đơn chưa được gom vào Pick List nào
            predicates.add(cb.isNull(root.get("danhSachNhatHang")));

            // Phải thuộc đúng kho xuất
            predicates.add(cb.equal(root.get("khoXuat").get("id"), finalKhoId));

            // Tìm kiếm theo mã đơn hoặc tên khách hàng
            if (StringUtils.hasText(filterRequest.getSearchText())) {
                String pattern = "%" + filterRequest.getSearchText().trim().toLowerCase() + "%";
                Predicate pSoDon = cb.like(cb.lower(root.get("soDonHang")), pattern);
                Predicate pKhach = cb.like(cb.lower(root.get("khachHang").get("tenKhachHang")), pattern);
                predicates.add(cb.or(pSoDon, pKhach));
            }

            // Lọc theo kênh bán hàng
            if (filterRequest.getKenhBanId() != null) {
                predicates.add(cb.equal(root.get("kenhBanHang").get("id"), filterRequest.getKenhBanId()));
            }

            // Lọc theo khoảng ngày tạo / đặt hàng
            if (filterRequest.getTuNgay() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("ngayDatHang"), filterRequest.getTuNgay()));
            }
            if (filterRequest.getDenNgay() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("ngayDatHang"), filterRequest.getDenNgay()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        // Phân trang và sắp xếp
        String sortDir = filterRequest.getSortDir() != null ? filterRequest.getSortDir() : "desc";
        String sortBy = filterRequest.getSortBy() != null ? filterRequest.getSortBy() : "ngayDatHang";
        Sort sort = Sort.by("asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC, sortBy);

        int pageNum = filterRequest.getPage() != null && filterRequest.getPage() >= 0 ? filterRequest.getPage() : 0;
        int pageSize = filterRequest.getSize() != null && filterRequest.getSize() > 0 ? filterRequest.getSize() : 20;
        Pageable pageable = PageRequest.of(pageNum, pageSize, sort);

        Page<DonBanHang> donPage = donBanHangRepository.findAll(spec, pageable);

        // Trang rỗng (kể cả xin trang vượt số trang) vẫn giữ tổng thật để giao diện lùi về trang cuối còn dữ liệu
        if (donPage.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, donPage.getTotalElements());
        }

        // Tối ưu hóa: Thu thập toàn bộ ID biến thể xuất hiện trong trang để truy vấn tồn khả dụng 1 lần duy nhất
        Set<Integer> allVariantIds = new HashSet<>();
        for (DonBanHang dbh : donPage.getContent()) {
            if (dbh.getChiTietDonBanHangs() != null) {
                for (ChiTietDonBanHang ctd : dbh.getChiTietDonBanHangs()) {
                    if (ctd.getBienTheSanPham() != null && ctd.getBienTheSanPham().getId() != null) {
                        allVariantIds.add(ctd.getBienTheSanPham().getId());
                    }
                }
            }
        }

        // Khả dụng cho đơn chờ = phần còn lại của các lô (trừ đang giữ, phân bổ phiếu nhặt đang mở, dòng lô phiếu xuất
        // bán chưa xuất) − giữ chỗ phiếu chuyển chưa chọn lô — đúng phép phân bổ lô khi tạo phiếu nhặt, nên "Đủ hàng" là
        // tạo phiếu nhặt sẽ phân bổ đủ
        Map<Integer, BigDecimal> availableStockMap = new HashMap<>(loDangGiuService.conLaiTheoBienThe(finalKhoId, allVariantIds));
        giuChoChuyenKhoService.taiKhoNgoaiPhieuNhat(finalKhoId, allVariantIds).forEach((id, giu) ->
                availableStockMap.computeIfPresent(id, (k, con) -> con.subtract(giu).max(BigDecimal.ZERO)));

        // Ánh xạ sang DonChoXuatDto kèm kiểm tra khả dụng tồn kho
        List<DonChoXuatDto> dtoList = donPage.getContent().stream().map(dbh -> {
            int uniqueSkuCount = 0;
            BigDecimal totalQty = BigDecimal.ZERO;
            boolean isDuHang = true;

            if (dbh.getChiTietDonBanHangs() != null && !dbh.getChiTietDonBanHangs().isEmpty()) {
                Set<Integer> skuSet = new HashSet<>();
                for (ChiTietDonBanHang ctd : dbh.getChiTietDonBanHangs()) {
                    if (ctd.getBienTheSanPham() != null) {
                        skuSet.add(ctd.getBienTheSanPham().getId());
                        BigDecimal orderQty = soLuongConPhaiXuat(dbh, ctd);
                        totalQty = totalQty.add(orderQty);

                        BigDecimal availableQty = availableStockMap.getOrDefault(ctd.getBienTheSanPham().getId(), BigDecimal.ZERO);
                        if (orderQty.compareTo(availableQty) > 0) {
                            isDuHang = false;
                        }
                    }
                }
                uniqueSkuCount = skuSet.size();
            } else {
                isDuHang = false;
            }

            String tenKenh = "Trực tiếp";
            String maKenh = "DIRECT";
            if (dbh.getKenhBanHang() != null) {
                tenKenh = dbh.getKenhBanHang().getTenKenh();
                maKenh = dbh.getKenhBanHang().getMaKenh();
            }

            return DonChoXuatDto.builder()
                    .id(dbh.getId())
                    .soDonHang(dbh.getSoDonHang())
                    .kenhBanId(dbh.getKenhBanHang() != null ? dbh.getKenhBanHang().getId() : null)
                    .tenKenhBan(tenKenh)
                    .maKenhBan(maKenh)
                    .khachHangId(dbh.getKhachHang() != null ? dbh.getKhachHang().getId() : null)
                    .tenKhachHang(dbh.getKhachHang() != null ? dbh.getKhachHang().getTenKhachHang() : "Khách lẻ")
                    .khoXuatId(dbh.getKhoXuat() != null ? dbh.getKhoXuat().getId() : null)
                    .tenKhoXuat(dbh.getKhoXuat() != null ? dbh.getKhoXuat().getTenKho() : "")
                    .ngayTao(dbh.getNgayDatHang() != null ? dbh.getNgayDatHang() : dbh.getNgayTao())
                    .soLuongSku(uniqueSkuCount)
                    .tongSoLuong(totalQty)
                    .khaDung(isDuHang ? "Đủ hàng" : "Thiếu hàng")
                    .duHang(isDuHang)
                    .trangThai("Chờ nhặt")
                    .tongCong(dbh.getTongCong() != null ? dbh.getTongCong() : BigDecimal.ZERO)
                    .build();
        }).collect(Collectors.toList());

        return new PageImpl<>(dtoList, pageable, donPage.getTotalElements());
    }

    /**
     * READ_COMMITTED: sau khi chờ khóa dòng tồn (phân bổ FIFO), lần đọc phần đang giữ thấy phiếu nhặt / phiếu xuất vừa
     * ghi xong (như PhieuChuyenKhoService.tao); REPEATABLE READ đọc ảnh chụp cũ nên phân bổ chồng lên lô vừa bị giữ.
     */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public DanhSachNhatHangDto taoPickList(TaoPickListRequest request) {
        if (request.getDonBanHangIds() == null || request.getDonBanHangIds().isEmpty()) {
            throw new CommonException(ThongDiep.of("khoVanHanh.chonItNhatMotDonTaoPickList"));
        }

        Integer khoId = SecurityContextHolder.getKhoId();
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();

        if (authUser == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nguoiDungChuaXacThucHeThong"));
        }

        if (khoId == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.chonNguCanhKhoTaoPickList"));
        }

        Kho kho = khoRepository.findById(khoId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.khoLamViecKhongTimThayId", khoId)));

        NguoiDung currentUser = nguoiDungRepository.findById(authUser.getId())
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.thongTinNguoiDungKhongTimThay", authUser.getId())));

        // Tải danh sách đơn hàng đã chọn
        List<DonBanHang> donList = donBanHangRepository.findAllById(request.getDonBanHangIds());
        if (donList.size() != request.getDonBanHangIds().size()) {
            throw new CommonException(ThongDiep.of("khoVanHanh.motSoDonKhongTonTai"));
        }

        // Kiểm tra hợp lệ nghiệp vụ trên từng đơn hàng
        for (DonBanHang don : donList) {
            if (don.getKhoXuat() == null || !khoId.equals(don.getKhoXuat().getId())) {
                throw new CommonException(ThongDiep.of("khoVanHanh.donKhongThuocKho", don.getSoDonHang(), kho.getTenKho()));
            }
            Integer tt = don.getTrangThai();
            if (tt == null || (tt != ITrangThaiDonBanHang.CHO_NHAT_HANG && tt != ITrangThaiDonBanHang.DANG_XUAT_KHO)) {
                throw new CommonException(ThongDiep.of("khoVanHanh.donKhongChoNhat", don.getSoDonHang(), don.getTrangThai()));
            }
            if (don.getGhiChu() != null && don.getGhiChu().contains("[KHÁCH YÊU CẦU HỦY]")) {
                throw new CommonException(ThongDiep.of("khoVanHanh.donCoYeuCauHuyTuSan", don.getSoDonHang()), org.springframework.http.HttpStatus.BAD_REQUEST, null);
            }
            if (don.getDanhSachNhatHang() != null) {
                throw new CommonException(ThongDiep.of("khoVanHanh.donDaGomVaoPickList", don.getSoDonHang(), don.getDanhSachNhatHang().getMaPickList()));
            }
            if (don.getChiTietDonBanHangs() == null || don.getChiTietDonBanHangs().isEmpty()) {
                throw new CommonException(ThongDiep.of("khoVanHanh.donKhongCoChiTiet", don.getSoDonHang()));
            }
            if (don.getChiTietDonBanHangs().stream().noneMatch(ctd -> soLuongConPhaiXuat(don, ctd).signum() > 0)) {
                throw new CommonException(ThongDiep.of("khoVanHanh.donDaXuatDu", don.getSoDonHang()));
            }
        }

        // Sinh mã Pick List theo quy chuẩn: PL-YYYYMMDD-XXX
        String maPickList = maPickListMoi();

        // Gán nhân viên nhặt hàng nếu có chỉ định
        NguoiDung nguoiNhat = null;
        if (request.getNguoiNhatId() != null) {
            nguoiNhat = nguoiDungRepository.findById(request.getNguoiNhatId())
                    .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.nhanVienNhatKhongTimThayId", request.getNguoiNhatId())));
            // Cùng quy tắc với phanCongNguoiNhat: tài khoản còn hoạt động; nhân viên kho chỉ giao cho chính mình
            if (nguoiNhat.getTrangThai() == null || nguoiNhat.getTrangThai() != 1) {
                // Không viết "bị khóa": giao diện coi câu có cụm đó là chính người đang thao tác bị khóa và đăng xuất
                throw new CommonException(ThongDiep.of("khoVanHanh.nguoiNhatNgungHoatDong"));
            }
            boolean laQuanLy = authUser.getVaiTro() != null && (authUser.getVaiTro().contains(IRoleType.quan_tri_vien)
                    || authUser.getVaiTro().contains(IRoleType.quan_ly_kho));
            if (!laQuanLy && !authUser.getId().equals(nguoiNhat.getId())) {
                throw new CommonException(ThongDiep.of("khoVanHanh.nhanVienChiTuNhanViec"));
            }
            kiemTraNguoiDuocGiao(nguoiNhat, kho, authUser);
        }

        // Khởi tạo và lưu DanhSachNhatHang
        DanhSachNhatHang pickList = DanhSachNhatHang.builder()
                .maPickList(maPickList)
                .khoXuat(kho)
                .nguoiNhat(nguoiNhat)
                .trangThai("cho_nhat")
                .ghiChu(request.getGhiChu())
                .ngayTao(Instant.now())
                .build();
        pickList = luuPhieuNhatMoi(pickList);

        // Gom nhóm SKU và tính tổng số lượng cần nhặt (Wave Picking consolidation)
        Map<Integer, BigDecimal> skuQuantityMap = new LinkedHashMap<>();
        Map<Integer, BienTheSanPham> variantMap = new HashMap<>();

        for (DonBanHang don : donList) {
            for (ChiTietDonBanHang ctd : don.getChiTietDonBanHangs()) {
                BienTheSanPham bt = ctd.getBienTheSanPham();
                BigDecimal addQty = soLuongConPhaiXuat(don, ctd);
                if (bt != null && bt.getId() != null && addQty.signum() > 0) {
                    variantMap.put(bt.getId(), bt);
                    BigDecimal curr = skuQuantityMap.getOrDefault(bt.getId(), BigDecimal.ZERO);
                    skuQuantityMap.put(bt.getId(), curr.add(addQty));
                }
            }
        }

        List<ChiTietNhatHang> chiTietList = new ArrayList<>();
        BigDecimal tongSoLuongCanNhat = BigDecimal.ZERO;

        for (Map.Entry<Integer, BigDecimal> entry : skuQuantityMap.entrySet()) {
            ChiTietNhatHang ctn = ChiTietNhatHang.builder()
                    .danhSachNhatHang(pickList)
                    .bienTheSanPham(variantMap.get(entry.getKey()))
                    .soLuongCanNhat(entry.getValue())
                    .soLuongDaQuet(BigDecimal.ZERO)
                    .build();
            chiTietList.add(ctn);
            tongSoLuongCanNhat = tongSoLuongCanNhat.add(entry.getValue());
        }

        chiTietNhatHangRepository.saveAll(chiTietList);
        pickList.setChiTietNhatHangs(chiTietList);

        // Phân bổ lô FIFO ngay khi tạo để giữ lô (phiếu nhặt khác, chuyển kho, POS chỉ thấy phần còn lại);
        // người nhặt sửa tay được trước khi hoàn tất. Lô không đủ thì phân bổ phần có, Hoàn tất nhặt sẽ chặn.
        // Không lấy phần phiếu chuyển đang giữ chỗ (ma trận 3.2: phiếu chuyển giữ chỗ từ lúc tạo).
        phanBoFifoBanDau(khoId, chiTietList, true);

        // Liên kết đơn với Pick List. Đơn GIỮ trạng thái 1 (Chờ nhặt hàng) tới khi hoàn tất nhặt
        // (lúc đó chuyển 7 - Chờ đóng gói); trạng thái 2 chỉ còn nghĩa "đã xuất một phần".
        List<String> maDonList = new ArrayList<>();
        for (DonBanHang don : donList) {
            don.setDanhSachNhatHang(pickList);
            don.setNgayCapNhat(Instant.now());
            maDonList.add(don.getSoDonHang());
            if (don.getKenhBanHang() != null && OmnichannelOrderSyncJob.isShopee(don.getKenhBanHang().getMaKenh())
                    && don.getMaDonHangKenh() != null && !don.getMaDonHangKenh().isBlank()
                    && kenhBanHangDongBoService != null) {
                String shopeeOrderId = don.getMaDonHangKenh();
                SauCommit.chay("Đồng bộ bắt đầu nhặt hàng sang Shopee",
                        () -> kenhBanHangDongBoService.dongBoTrangThaiChuanBiHangShopee(shopeeOrderId));
            }
        }
        donBanHangRepository.saveAll(donList);
        pickList.setDonBanHangs(donList);

        // Ghi nhận nhật ký kiểm toán (LichSuThayDoi)
        try {
            lichSuThayDoiService.create(
                    LichSuThayDoi.builder()
                            .loaiThamChieu(ITable.danh_sach_nhat_hang)
                            .idThamChieu(pickList.getId())
                            .kho(kho)
                            .hanhDong(IHanhDong.tao_pick_list)
                            .giaTriCu(null)
                            .giaTriMoi("Mã: " + maPickList + ", Gom " + donList.size() + " đơn, " + skuQuantityMap.size() + " SKU, Tổng SL: " + tongSoLuongCanNhat)
                            .nguoiThucHien(currentUser)
                            .ngayThucHien(Instant.now())
                            .ghiChu("Tạo Pick List gom đơn chờ xuất thành công")
                            .build()
            );
        } catch (Exception e) {
            log.warn("Không thể ghi log lịch sử thay đổi cho Pick List {}: {}", maPickList, e.getMessage());
        }
        // Tạo kèm người nhặt: báo người được giao (tự nhận thì không báo; gửi sau commit)
        if (nguoiNhat != null) {
            thongBaoXuatKhoService.daGiaoPhieuNhat(pickList, null, nguoiNhat.getId(), authUser.getId());
        }
        // Đơn đã vào phiếu nhặt: số "đơn chờ xuất" của kho giảm (hết thì thông báo tự đánh dấu đã đọc)
        thongBaoXuatKhoService.lamMoiDonChoXuat(khoId);

        // Chuyển đổi DTO phản hồi
        DanhSachNhatHangDto resDto = danhSachNhatHangMapper.toDto(pickList);
        dienLoaiPhieu(resDto, pickList);
        resDto.setTongDonHang(donList.size());
        resDto.setTongSku(skuQuantityMap.size());
        resDto.setTongSoLuongCanNhat(tongSoLuongCanNhat);
        resDto.setTongSoLuongDaQuet(BigDecimal.ZERO);
        resDto.setDanhSachMaDonHang(maDonList);

        List<ChiTietNhatHangDto> chiTietDtos = chiTietList.stream()
                .map(chiTietNhatHangMapper::toDto)
                .collect(Collectors.toList());
        resDto.setChiTietNhatHangs(chiTietDtos);

        return resDto;
    }

    /**
     * Mã phiếu nhặt mới PL-yyyyMMdd-XXX: số đuôi lớn nhất của ngày + 1, so theo SỐ (PL-…-1000 sau PL-…-999). Đọc KHÔNG
     * khóa (DanhSachNhatHangRepository.soDuoiLonNhat): khóa dãy mã của ngày giữ khóa dòng phiếu nhặt rồi mới khóa tồn,
     * ngược thứ tự với Hoàn tất nhặt (khóa tồn rồi ghi phiếu nhặt) nên kẹt chéo. Mã vừa sinh đã có thì thử số kế tiếp
     * (câu kiểm cũng không khóa, tối đa SO_LAN_THU_MA lần); hai giao dịch cùng lấy một số thì giao dịch sau bị khóa duy
     * nhất chặn khi lưu (luuPhieuNhatMoi báo 409 "thử lại").
     */
    String maPickListMoi() {
        String tienTo = "PL-" + LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).format(DateTimeFormatter.ofPattern("yyyyMMdd")) + "-";
        Number lonNhat = danhSachNhatHangRepository.soDuoiLonNhat(tienTo);
        long so = lonNhat == null ? 0 : lonNhat.longValue();
        for (int lan = 0; lan < SO_LAN_THU_MA; lan++) {
            String ma = SoChungTu.tiepTheoBaChuSo(tienTo, so + lan);
            if (!danhSachNhatHangRepository.existsByMaPickList(ma)) {
                return ma;
            }
            log.warn("Mã phiếu nhặt {} đã có, thử số kế tiếp", ma);
        }
        throw new CommonException(ThongDiep.of("khoVanHanh.khongCapDuocMaPhieuNhat"), HttpStatus.CONFLICT, null);
    }

    /**
     * Lưu phiếu nhặt mới và đẩy câu INSERT ngay: mã vừa cấp bị giao dịch khác chạy cùng lúc dùng trước thì khóa duy nhất
     * uk_ma_pick_list chặn — báo 409 câu rõ để người dùng bấm lại (lỗi ràng buộc làm hỏng giao dịch, không thử số khác
     * trong cùng giao dịch). Lỗi ràng buộc khác giữ nguyên (RestControllerGlobalExceptionHandler trả 409 câu chung).
     */
    private DanhSachNhatHang luuPhieuNhatMoi(DanhSachNhatHang pickList) {
        try {
            DanhSachNhatHang daLuu = danhSachNhatHangRepository.save(pickList);
            danhSachNhatHangRepository.flush();
            return daLuu;
        } catch (DataIntegrityViolationException ex) {
            if (!trungMaPickList(ex, pickList.getMaPickList())) {
                throw ex;
            }
            log.warn("Mã phiếu nhặt {} vừa bị giao dịch khác dùng: {}", pickList.getMaPickList(),
                    ex.getMostSpecificCause().getMessage());
            throw new CommonException(ThongDiep.of("khoVanHanh.trungMaPhieuNhat"), HttpStatus.CONFLICT, null);
        }
    }

    private static boolean trungMaPickList(DataIntegrityViolationException ex, String maPickList) {
        String loi = ex.getMessage() + " " + ex.getMostSpecificCause().getMessage();
        return loi.contains("uk_ma_pick_list") || (maPickList != null && loi.contains("'" + maPickList + "'"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DanhSachNhatHang taoPhieuNhatChuyenKho(PhieuChuyenKho phieuChuyen, PhieuXuatKho phieuXuat,
                                                   List<ChiTietPhieuChuyenKho> dong) {
        Kho kho = phieuChuyen.getKhoXuat();
        // Chưa phân công (N5): quản lý kho xuất giao, hoặc nhân viên kho tự nhận phiếu chưa có người như phiếu nhặt đơn bán
        DanhSachNhatHang pickList = luuPhieuNhatMoi(DanhSachNhatHang.builder()
                .maPickList(maPickListMoi())
                .khoXuat(kho)
                .phieuXuatKho(phieuXuat)
                .trangThai("cho_nhat")
                .ghiChu("Nhặt hàng cho phiếu chuyển " + phieuChuyen.getSoPhieuChuyen()
                        + (phieuChuyen.getKhoNhap() != null ? " → " + phieuChuyen.getKhoNhap().getTenKho() : ""))
                .ngayTao(Instant.now())
                .build());

        // Một dòng nhặt mỗi biến thể (phiếu chuyển đã gộp theo biến thể, khóa duy nhất phiếu + biến thể)
        List<ChiTietNhatHang> chiTietList = new ArrayList<>();
        BigDecimal tong = BigDecimal.ZERO;
        for (ChiTietPhieuChuyenKho ct : dong) {
            BigDecimal soLuong = BigDecimal.valueOf(ct.getSoLuongChuyen() == null ? 0 : ct.getSoLuongChuyen());
            if (ct.getBienTheSanPham() == null || soLuong.signum() <= 0) continue;
            chiTietList.add(ChiTietNhatHang.builder()
                    .danhSachNhatHang(pickList)
                    .bienTheSanPham(ct.getBienTheSanPham())
                    .soLuongCanNhat(soLuong)
                    .soLuongDaQuet(BigDecimal.ZERO)
                    .build());
            tong = tong.add(soLuong);
        }
        chiTietNhatHangRepository.saveAll(chiTietList);
        pickList.setChiTietNhatHangs(chiTietList);

        // Giữ lô ngay như phiếu nhặt đơn bán: phân bổ FIFO, phần lô không đủ thì Hoàn tất nhặt chặn. Không trừ giữ chỗ
        // phiếu chuyển: phần giữ chỗ đó gồm chính phiếu này, phiếu khác đã được trừ khi duyệt (kiemTraKhaDung)
        phanBoFifoBanDau(kho.getId(), chiTietList, false);

        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();
        if (authUser != null) {
            ghiNhatKySauCommit(pickList, IHanhDong.tao_pick_list, null,
                    "Mã: " + pickList.getMaPickList() + ", phiếu chuyển " + phieuChuyen.getSoPhieuChuyen() + ", "
                            + chiTietList.size() + " SKU, Tổng SL: " + hienThi(tong),
                    "Tạo phiếu nhặt khi duyệt phiếu chuyển " + phieuChuyen.getSoPhieuChuyen()
                            + " (phiếu xuất " + phieuXuat.getSoPhieuXuat() + ")", authUser.getId());
        }
        return pickList;
    }

    /** Loại phiếu nhặt và phiếu chuyển kho của nó (loại CHUYEN_KHO) cho DTO danh sách / chi tiết. */
    private static void dienLoaiPhieu(DanhSachNhatHangDto dto, DanhSachNhatHang pickList) {
        PhieuXuatKho px = pickList.getPhieuXuatKho();
        dto.setLoaiPhieu(px != null ? LOAI_CHUYEN_KHO : LOAI_BAN_HANG);
        if (px == null) return;
        dto.setPhieuXuatKhoId(px.getId());
        dto.setSoPhieuXuat(px.getSoPhieuXuat());
        PhieuChuyenKho pck = px.getPhieuChuyenKho();
        if (pck != null) {
            dto.setPhieuChuyenKhoId(pck.getId());
            dto.setSoPhieuChuyen(pck.getSoPhieuChuyen());
            dto.setTrangThaiPhieuChuyen(pck.getTrangThai());
            dto.setTenKhoNhan(pck.getKhoNhap() != null ? pck.getKhoNhap().getTenKho() : null);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<DanhSachNhatHangDto> getDanhSachPickList(Integer khoId, String trangThai, String loai, String searchText,
                                                         Pageable pageable) {
        Integer contextKhoId = SecurityContextHolder.getKhoId();
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();

        if (authUser == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nguoiDungChuaXacThuc"));
        }

        boolean isAdmin = authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_tri_vien);
        if (isAdmin && khoId != null) {
            contextKhoId = khoId;
        }

        if (contextKhoId == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.chonNguCanhKho"));
        }

        final Integer finalKhoId = contextKhoId;

        Specification<DanhSachNhatHang> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("khoXuat").get("id"), finalKhoId));

            if (StringUtils.hasText(trangThai)) {
                predicates.add(cb.equal(root.get("trangThai"), trangThai));
            }

            // Loại phiếu: phiếu chuyển kho có phiếu xuất PX-CK, phiếu gom đơn bán thì không
            if (LOAI_CHUYEN_KHO.equalsIgnoreCase(loai)) {
                predicates.add(cb.isNotNull(root.get("phieuXuatKho")));
            } else if (LOAI_BAN_HANG.equalsIgnoreCase(loai)) {
                predicates.add(cb.isNull(root.get("phieuXuatKho")));
            }

            if (StringUtils.hasText(searchText)) {
                String pattern = "%" + searchText.trim().toLowerCase() + "%";
                // Nối ngoài: phiếu chưa phân công / không phải chuyển kho vẫn tìm được theo mã
                Join<DanhSachNhatHang, NguoiDung> nguoiNhat = root.join("nguoiNhat", JoinType.LEFT);
                Join<DanhSachNhatHang, PhieuXuatKho> phieuXuat = root.join("phieuXuatKho", JoinType.LEFT);
                Join<PhieuXuatKho, PhieuChuyenKho> phieuChuyen = phieuXuat.join("phieuChuyenKho", JoinType.LEFT);
                Predicate pMa = cb.like(cb.lower(root.get("maPickList")), pattern);
                Predicate pNguoiNhat = cb.like(cb.lower(nguoiNhat.get("hoTen")), pattern);
                Predicate pPhieuChuyen = cb.like(cb.lower(phieuChuyen.get("soPhieuChuyen")), pattern);
                predicates.add(cb.or(pMa, pNguoiNhat, pPhieuChuyen));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        // Chuẩn hóa và làm sạch Pageable sort, loại bỏ triệt để các ký tự [, ], ", ' do Swagger UI gây ra
        Pageable safePageable = pageable;
        if (pageable != null && pageable.getSort().isSorted()) {
            List<Sort.Order> safeOrders = new ArrayList<>();
            List<String> validFields = List.of("id", "maPickList", "ngayTao", "ngayHoanTat", "trangThai");
            for (Sort.Order order : pageable.getSort()) {
                String prop = order.getProperty();
                if (prop != null) {
                    prop = prop.replaceAll("[\\[\\]\"']", "").trim();
                }
                if (validFields.contains(prop)) {
                    safeOrders.add(new Sort.Order(order.getDirection(), prop));
                }
            }
            if (!safeOrders.isEmpty()) {
                safePageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(safeOrders));
            } else {
                safePageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "ngayTao"));
            }
        } else if (pageable == null) {
            safePageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "ngayTao"));
        }

        Page<DanhSachNhatHang> pickListPage = danhSachNhatHangRepository.findAll(spec, safePageable);

        List<DanhSachNhatHangDto> dtoList = pickListPage.getContent().stream().map(pl -> {
            DanhSachNhatHangDto dto = danhSachNhatHangMapper.toDto(pl);
            dienLoaiPhieu(dto, pl);

            int orderCount = pl.getDonBanHangs() != null ? pl.getDonBanHangs().size() : 0;
            List<String> orderCodes = pl.getDonBanHangs() != null
                    ? pl.getDonBanHangs().stream().map(DonBanHang::getSoDonHang).collect(Collectors.toList())
                    : Collections.emptyList();

            int skuCount = pl.getChiTietNhatHangs() != null ? pl.getChiTietNhatHangs().size() : 0;
            BigDecimal totalCanNhat = BigDecimal.ZERO;
            BigDecimal totalDaQuet = BigDecimal.ZERO;

            if (pl.getChiTietNhatHangs() != null) {
                for (ChiTietNhatHang ctn : pl.getChiTietNhatHangs()) {
                    if (ctn.getSoLuongCanNhat() != null) totalCanNhat = totalCanNhat.add(ctn.getSoLuongCanNhat());
                    if (ctn.getSoLuongDaQuet() != null) totalDaQuet = totalDaQuet.add(ctn.getSoLuongDaQuet());
                }
            }

            dto.setTongDonHang(orderCount);
            dto.setTongSku(skuCount);
            dto.setTongSoLuongCanNhat(totalCanNhat);
            dto.setTongSoLuongDaQuet(totalDaQuet);
            dto.setDanhSachMaDonHang(orderCodes);

            return dto;
        }).collect(Collectors.toList());

        return new PageImpl<>(dtoList, pageable, pickListPage.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public void kiemTraXemPhieuNhat(Integer pickListId) {
        DanhSachNhatHang pickList = danhSachNhatHangRepository.findById(pickListId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.pickListKhongTimThayId", pickListId)));
        kiemTraKhoPhieuNhat(pickList);
    }

    @Override
    @Transactional(readOnly = true)
    public DanhSachNhatHangDto getChiTietPickList(Integer id) {
        DanhSachNhatHang pickList = danhSachNhatHangRepository.findById(id)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.pickListKhongTimThayId", id)));

        Integer contextKhoId = SecurityContextHolder.getKhoId();
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();
        boolean isAdmin = authUser != null && authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_tri_vien);

        if (!isAdmin && contextKhoId != null && !contextKhoId.equals(pickList.getKhoXuat().getId())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.khongCoQuyenPickListKhoKhac"));
        }

        DanhSachNhatHangDto dto = danhSachNhatHangMapper.toDto(pickList);
        dienLoaiPhieu(dto, pickList);

        int orderCount = pickList.getDonBanHangs() != null ? pickList.getDonBanHangs().size() : 0;
        List<String> orderCodes = pickList.getDonBanHangs() != null
                ? pickList.getDonBanHangs().stream().map(DonBanHang::getSoDonHang).collect(Collectors.toList())
                : Collections.emptyList();

        int skuCount = pickList.getChiTietNhatHangs() != null ? pickList.getChiTietNhatHangs().size() : 0;
        BigDecimal totalCanNhat = BigDecimal.ZERO;
        BigDecimal totalDaQuet = BigDecimal.ZERO;

        if (pickList.getChiTietNhatHangs() != null) {
            for (ChiTietNhatHang ctn : pickList.getChiTietNhatHangs()) {
                if (ctn.getSoLuongCanNhat() != null) totalCanNhat = totalCanNhat.add(ctn.getSoLuongCanNhat());
                if (ctn.getSoLuongDaQuet() != null) totalDaQuet = totalDaQuet.add(ctn.getSoLuongDaQuet());
            }
        }

        double percent = 0.0;
        if (totalCanNhat.compareTo(BigDecimal.ZERO) > 0) {
            percent = totalDaQuet.multiply(BigDecimal.valueOf(100))
                    .divide(totalCanNhat, 2, java.math.RoundingMode.HALF_UP).doubleValue();
            if (percent > 100.0) percent = 100.0;
        }

        boolean allDone = totalCanNhat.compareTo(BigDecimal.ZERO) > 0;
        if (pickList.getChiTietNhatHangs() != null) {
            for (ChiTietNhatHang ctn : pickList.getChiTietNhatHangs()) {
                BigDecimal can = ctn.getSoLuongCanNhat() != null ? ctn.getSoLuongCanNhat() : BigDecimal.ZERO;
                BigDecimal da = ctn.getSoLuongDaQuet() != null ? ctn.getSoLuongDaQuet() : BigDecimal.ZERO;
                if (da.compareTo(can) < 0) {
                    allDone = false;
                    break;
                }
            }
        }

        dto.setTongDonHang(orderCount);
        dto.setTongSku(skuCount);
        dto.setTongSoLuongCanNhat(totalCanNhat);
        dto.setTongSoLuongDaQuet(totalDaQuet);
        dto.setPhanTramHoanThanh(percent);
        // Chỉ phiếu đang mở (chờ nhặt / đang nhặt) mới hoàn tất được
        dto.setCoTheHoanTat(allDone && ("cho_nhat".equals(pickList.getTrangThai()) || "dang_nhat".equals(pickList.getTrangThai())));
        dto.setDanhSachMaDonHang(orderCodes);
        // Người được giao đã đổi kho / bị thu hồi / ngưng tài khoản: báo để quản lý phân công lại (không tự gỡ người nhặt)
        if (pickList.getNguoiNhat() != null
                && ("cho_nhat".equals(pickList.getTrangThai()) || "dang_nhat".equals(pickList.getTrangThai()))) {
            ThongDiep lyDo = lyDoKhongNhatDuoc(pickList.getNguoiNhat(), pickList.getKhoXuat());
            dto.setCanhBaoNguoiNhat(lyDo == null ? null : ThongDiep.dich("khoVanHanh.khongNhatDuocPhieuNay", lyDo));
        }

        if (pickList.getDonBanHangs() != null) {
            List<Integer> donIds = pickList.getDonBanHangs().stream().map(DonBanHang::getId).collect(Collectors.toList());
            Map<Integer, Boolean> daDuMap = bangChungDongGoiService.kiemTraDaDuBangChungTheoDanhSachDon(donIds);
            Map<Integer, Integer> demMap = bangChungDongGoiService.demSoLuongBangChungTheoDanhSachDon(donIds);

            List<DanhSachNhatHangDto.DonThamChieuDto> donDtos = pickList.getDonBanHangs().stream().map(d -> {
                boolean biHuy = d.getTrangThai() != null && d.getTrangThai() == ITrangThaiDonBanHang.DA_HUY;
                String tenTrangThai = tenTrangThaiDon(d.getTrangThai());
                BigDecimal tongCong = d.getTongCong() != null ? d.getTongCong() : BigDecimal.ZERO;
                boolean yeuCauVideo = tongCong.compareTo(com.dev.backend.services.impl.multitable.BangChungDongGoiServiceImpl.NGUONG_TIEN_VIDEO) >= 0;

                return DanhSachNhatHangDto.DonThamChieuDto.builder()
                        .id(d.getId())
                        .soDonHang(d.getSoDonHang())
                        .trangThai(d.getTrangThai())
                        .tenTrangThai(tenTrangThai)
                        .biHuy(biHuy)
                        .tenKenh(d.getKenhBanHang() != null ? d.getKenhBanHang().getTenKenh() : "Trực tiếp")
                        .tenKhachHang(d.getKhachHang() != null ? d.getKhachHang().getTenKhachHang() : "Khách lẻ")
                        .tomTatHang(tomTatHang(d))
                        .tongCong(tongCong)
                        .yeuCauVideo(yeuCauVideo)
                        .daDuBangChung(daDuMap.getOrDefault(d.getId(), false))
                        .soLuongBangChung(demMap.getOrDefault(d.getId(), 0))
                        .build();
            }).collect(Collectors.toList());
            dto.setDanhSachDonHang(donDtos);
        }

        if (pickList.getChiTietNhatHangs() != null) {
            // Phân bổ lô của từng dòng, sắp FIFO theo ngày lô nhập vào kho xuất, kèm kệ lấy hàng (phân bổ nhặt theo kệ).
            // Chỉ phiếu đang mở mới trả kệ (viTri / chuaCoKe): phiếu đã nhặt thì dòng kệ giảm dần khi xuất kho, hiện ra sẽ
            // sai. CSDL chưa nâng cấp cũng không trả (null: giao diện không hiện "Lấy ở").
            Map<Integer, List<PhanBoLoNhatHang>> phanBoTheoDong = phanBoLoNhatHangRepository.findByPhieuNhatId(pickList.getId())
                    .stream().collect(Collectors.groupingBy(pb -> pb.getChiTietNhatHang().getId()));
            Map<Integer, TonKhoTheoLo> tonTheoLo = tonTheoLo(pickList.getKhoXuat().getId(), phanBoTheoDong.values().stream()
                    .flatMap(List::stream).map(pb -> pb.getLoHang().getId()).collect(Collectors.toSet()));
            boolean hienKe = phanBoKeService != null && phanBoKeService.batDuoc()
                    && ("cho_nhat".equals(pickList.getTrangThai()) || "dang_nhat".equals(pickList.getTrangThai()));
            Map<Integer, List<PhanBoKeService.KeLay>> keTheoPhanBo = !hienKe ? Collections.emptyMap()
                    : phanBoKeService.docKe(phanBoTheoDong.values().stream().flatMap(List::stream).toList(),
                    pickList.getKhoXuat().getId());
            // Biết chắc phần chưa có kệ khi phân bổ đã chia kệ, hoặc lô không nằm trên kệ nào của kho (chỉ lấy được ở đó)
            Set<Integer> daChiaKe = !hienKe ? Collections.emptySet() : phanBoKeService.daChia(phanBoTheoDong.values()
                    .stream().flatMap(List::stream).map(PhanBoLoNhatHang::getId).toList());
            Set<Integer> loTrenKe = !hienKe ? Collections.<Integer>emptySet()
                    : phanBoKeService.loCoTrenKe(pickList.getKhoXuat().getId(), tonTheoLo.keySet());
            dto.setChiTietNhatHangs(pickList.getChiTietNhatHangs().stream()
                    .map(ctn -> {
                        ChiTietNhatHangDto itemDto = chiTietNhatHangMapper.toDto(ctn);
                        List<PhanBoLoNhatHang> phanBo = sapPhanBoFifo(phanBoTheoDong.getOrDefault(ctn.getId(), List.of()), tonTheoLo);
                        itemDto.setPhanBoLo(phanBo.stream().map(pb -> {
                            List<PhanBoKeService.KeLay> ke = keTheoPhanBo.getOrDefault(pb.getId(), List.of());
                            BigDecimal tren = ke.stream().map(PhanBoKeService.KeLay::soLuong).reduce(BigDecimal.ZERO, BigDecimal::add);
                            return PhanBoLoDto.builder()
                                    .loHangId(pb.getLoHang().getId())
                                    .maLo(pb.getLoHang().getMaLo())
                                    .soLuong(pb.getSoLuong())
                                    .ngayNhapGanNhat(tonTheoLo.containsKey(pb.getLoHang().getId())
                                            ? tonTheoLo.get(pb.getLoHang().getId()).getNgayNhapGanNhat() : null)
                                    .viTri(!hienKe ? null : ke.stream().map(NhatHangServiceImpl::keDto).toList())
                                    .chuaCoKe(hienKe && (daChiaKe.contains(pb.getId())
                                            || !loTrenKe.contains(pb.getLoHang().getId()))
                                            ? pb.getSoLuong().subtract(tren).max(BigDecimal.ZERO) : null)
                                    .build();
                        }).collect(Collectors.toList()));
                        itemDto.setSoLuongDaPhanBo(phanBo.stream().map(PhanBoLoNhatHang::getSoLuong)
                                .reduce(BigDecimal.ZERO, BigDecimal::add));
                        itemDto.setPhanBoThuCong(phanBo.stream().anyMatch(pb -> pb.getNguoiCapNhat() != null));
                        return itemDto;
                    })
                    .collect(Collectors.toList()));
        }

        return dto;
    }

    // ===================== phân bổ lô (Log 2) =====================

    @Override
    @Transactional(readOnly = true)
    public List<LoKhaDungNhatHangDto> getLoKhaDungChoDong(Integer pickListId, Integer chiTietId) {
        DanhSachNhatHang pickList = danhSachNhatHangRepository.findById(pickListId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.pickListKhongTimThayId", pickListId)));
        kiemTraKhoPhieuNhat(pickList);
        ChiTietNhatHang dong = layDongCuaPhieu(pickList, chiTietId);
        Integer khoId = pickList.getKhoXuat().getId();

        Map<Integer, BigDecimal> cuaDong = new HashMap<>();
        phanBoLoNhatHangRepository.findByChiTietId(dong.getId())
                .forEach(pb -> cuaDong.merge(pb.getLoHang().getId(), pb.getSoLuong(), BigDecimal::add));

        List<TonKhoTheoLo> tonList = tonKhoTheoLoRepository.findByKhoAndBienThe(khoId, dong.getBienTheSanPham().getId());
        Map<Integer, BigDecimal> dangGiu = loDangGiuService.dangGiuTheoLo(khoId,
                tonList.stream().map(t -> t.getLoHang().getId()).toList(), pickList.getId(), null);
        // Kệ đang chọn của dòng (theo lô) để hộp Chọn lô mở ra đúng cách chia hiện tại
        List<PhanBoLoNhatHang> phanBoCuaDong = phanBoLoNhatHangRepository.findByChiTietId(dong.getId());
        Map<Integer, List<PhanBoKeService.KeLay>> keCuaPhanBo = phanBoKeService == null ? Collections.emptyMap()
                : phanBoKeService.docKe(phanBoCuaDong, khoId);
        Map<Integer, List<KeNhatDto>> keDaChon = new HashMap<>();
        for (PhanBoLoNhatHang pb : phanBoCuaDong) {
            keCuaPhanBo.getOrDefault(pb.getId(), List.of()).forEach(k ->
                    keDaChon.computeIfAbsent(pb.getLoHang().getId(), x -> new ArrayList<>()).add(keDto(k)));
        }

        return tonList.stream()
                .filter(t -> cuaDong.containsKey(t.getLoHang().getId())
                        || (t.getSoLuongTon() != null && t.getSoLuongTon().signum() > 0))
                .sorted(LoDangGiuService.FIFO)
                .map(t -> LoKhaDungNhatHangDto.builder()
                        .loHangId(t.getLoHang().getId())
                        .maLo(t.getLoHang().getMaLo())
                        .ngayNhapGanNhat(t.getNgayNhapGanNhat())
                        .conLai(LoDangGiuService.conLai(t, dangGiu).max(BigDecimal.ZERO))
                        .daPhanBo(cuaDong.getOrDefault(t.getLoHang().getId(), BigDecimal.ZERO))
                        .ke(phanBoKeService == null ? List.of() : phanBoKeService.keConLay(khoId, t.getLoHang(), pickList.getId())
                                .stream().map(NhatHangServiceImpl::keDto).toList())
                        .keDaChon(keDaChon.getOrDefault(t.getLoHang().getId(), List.of()))
                        .chuaCoKe(phanBoKeService == null || !phanBoKeService.batDuoc() ? null
                                : phanBoKeService.soChuaCoKeTuDo(khoId, t.getLoHang().getId(), pickList.getId()))
                        .build())
                .collect(Collectors.toList());
    }

    private static KeNhatDto keDto(PhanBoKeService.KeLay k) {
        return KeNhatDto.builder().viTriKhoId(k.viTriId()).maViTri(k.maViTri()).soLuong(k.soLuong())
                .dangKiemKe(k.dangKiemKe()).build();
    }

    /** "LO-1 × 5 (A-01 × 3, chưa có kệ × 2)": phân bổ kèm kệ cho nhật ký sửa phân bổ (Đ5). */
    private String moTaPhanBoCoKe(List<PhanBoLoNhatHang> phanBo, Integer khoId) {
        if (phanBo.isEmpty() || phanBoKeService == null) return moTaPhanBo(phanBo);
        Map<Integer, List<PhanBoKeService.KeLay>> ke = phanBoKeService.docKe(phanBo, khoId);
        Set<Integer> daChia = phanBoKeService.daChia(phanBo.stream().map(PhanBoLoNhatHang::getId).toList());
        if (ke.isEmpty() && daChia.isEmpty()) return moTaPhanBo(phanBo);
        return phanBo.stream().map(pb -> {
            String s = pb.getLoHang().getMaLo() + " × " + hienThi(pb.getSoLuong());
            if (!daChia.contains(pb.getId())) return s;
            List<PhanBoKeService.KeLay> ds = ke.getOrDefault(pb.getId(), List.of());
            BigDecimal tren = ds.stream().map(PhanBoKeService.KeLay::soLuong).reduce(BigDecimal.ZERO, BigDecimal::add);
            List<String> phan = new ArrayList<>(ds.stream().map(k -> k.maViTri() + " × " + hienThi(k.soLuong())).toList());
            BigDecimal chua = pb.getSoLuong().subtract(tren);
            if (chua.signum() > 0) phan.add("chưa có kệ × " + hienThi(chua));
            return s + " (" + String.join(", ", phan) + ")";
        }).collect(Collectors.joining(", "));
    }

    /** READ_COMMITTED: sau khi chờ khóa dòng tồn, phần phiếu khác đang giữ đọc được bản vừa ghi xong (xem taoPickList). */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public DanhSachNhatHangDto luuPhanBoLo(Integer pickListId, Integer chiTietId, PhanBoLoNhatHangRequest request) {
        DanhSachNhatHang pickList = danhSachNhatHangRepository.findById(pickListId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.pickListKhongTimThayId", pickListId)));
        NguoiDungAuthInfo authUser = kiemTraKhoPhieuNhat(pickList);
        // Khóa dòng nhặt rồi phiếu nhặt và đọc lại bản mới nhất TRƯỚC khi kiểm trạng thái, người nhặt và số cần nhặt (như
        // quét mã): lưu chạy chồng với Hoàn tất / Hủy phiếu chuyển / phân công lại / đơn bị hủy thì chờ rồi bị chặn ở dưới
        List<ChiTietNhatHang> dongDaKhoa = khoaDongVaPhieuNhat(pickList);
        if (!"cho_nhat".equals(pickList.getTrangThai()) && !"dang_nhat".equals(pickList.getTrangThai())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.phieuNhatDaKetThucKhongSuaPhanBo", pickList.getMaPickList()),
                    HttpStatus.CONFLICT, null);
        }
        // Người được giao nhặt, hoặc quản lý kho / quản trị viên sửa thay
        boolean laQuanLy = authUser.getVaiTro() != null && (authUser.getVaiTro().contains(IRoleType.quan_tri_vien)
                || authUser.getVaiTro().contains(IRoleType.quan_ly_kho));
        boolean laNguoiNhat = pickList.getNguoiNhat() != null && authUser.getId().equals(pickList.getNguoiNhat().getId());
        if (!laQuanLy && !laNguoiNhat) {
            throw new CommonException(pickList.getNguoiNhat() == null
                    ? ThongDiep.of("khoVanHanh.phieuNhatChuaPhanCongPhanBo", pickList.getMaPickList())
                    : ThongDiep.of("khoVanHanh.chiNguoiDuocGiaoSuaPhanBo", pickList.getNguoiNhat().getHoTen()),
                    HttpStatus.CONFLICT, null);
        }

        ChiTietNhatHang dong = dongDaKhoa.stream().filter(ct -> ct.getId().equals(chiTietId)).findFirst()
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.dongKhongThuocPhieuNhat", pickList.getMaPickList()),
                        HttpStatus.NOT_FOUND, null));
        // Dòng có thể đã nạp trước đó trong request (open-in-view): đọc lại số cần nhặt mới nhất sau khi khóa
        entityManager.refresh(dong);
        Integer bienTheId = dong.getBienTheSanPham().getId();
        String sku = dong.getBienTheSanPham().getMaSku();

        if (request == null || request.getPhanBo() == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.thieuDanhSachPhanBoLo"));
        }
        Map<Integer, BigDecimal> yeuCau = new LinkedHashMap<>();
        // Kệ người nhặt chọn cho từng lô (Đ5); lô không gửi kệ thì tự chia theo thứ tự kệ
        Map<Integer, List<PhanBoKeService.KeChon>> keChon = new HashMap<>();
        for (PhanBoLoNhatHangRequest.Item item : request.getPhanBo()) {
            if (item == null || item.getLoHangId() == null || item.getSoLuong() == null) {
                throw new CommonException(ThongDiep.of("khoVanHanh.dongPhanBoThieuLoSoLuong"));
            }
            if (item.getSoLuong().signum() < 0) {
                throw new CommonException(ThongDiep.of("khoVanHanh.soLuongLayTuLoAm"));
            }
            if (yeuCau.containsKey(item.getLoHangId())) {
                throw new CommonException(ThongDiep.of("khoVanHanh.loKhaiMotLan"));
            }
            if (item.getSoLuong().signum() > 0) {
                yeuCau.put(item.getLoHangId(), item.getSoLuong());
                if (item.getViTri() != null && !item.getViTri().isEmpty()) {
                    keChon.put(item.getLoHangId(), item.getViTri().stream().filter(Objects::nonNull)
                            .map(v -> new PhanBoKeService.KeChon(v.getViTriKhoId(), v.getSoLuong())).toList());
                }
            }
        }
        BigDecimal tongYeuCau = yeuCau.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal canNhat = dong.getSoLuongCanNhat() != null ? dong.getSoLuongCanNhat() : BigDecimal.ZERO;
        if (tongYeuCau.compareTo(canNhat) != 0) {
            throw new CommonException(ThongDiep.of("khoVanHanh.tongPhanBoKhongBang", sku, hienThi(tongYeuCau), hienThi(canNhat)));
        }

        Integer khoId = pickList.getKhoXuat().getId();
        Map<Integer, TonKhoTheoLo> tonTheoLo = loDangGiuService.khoaTonTheoBienThe(khoId, List.of(bienTheId)).stream()
                .collect(Collectors.toMap(t -> t.getLoHang().getId(), t -> t, (a, b) -> a));
        Map<Integer, BigDecimal> dangGiu = loDangGiuService.dangGiuTheoLo(khoId, tonTheoLo.keySet(), pickList.getId(), null);
        List<PhanBoLoFifo.Lo> phanBoMoi = new ArrayList<>();
        for (Map.Entry<Integer, BigDecimal> e : yeuCau.entrySet()) {
            LoHang lo = loHangRepository.findById(e.getKey())
                    .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.loHangKhongTimThayId", e.getKey())));
            if (lo.getBienTheSanPham() == null || !bienTheId.equals(lo.getBienTheSanPham().getId())) {
                throw new CommonException(ThongDiep.of("khoVanHanh.loKhongCuaSanPham", lo.getMaLo(), sku));
            }
            TonKhoTheoLo ton = tonTheoLo.get(lo.getId());
            BigDecimal conLai = ton != null ? LoDangGiuService.conLai(ton, dangGiu) : BigDecimal.ZERO;
            if (e.getValue().compareTo(conLai) > 0) {
                // Phần còn lại đang được kiểm kê (không phải phiếu khác giữ): nói rõ đợt
                KhoaKiemKeGuard.ThieuDoKiemKe doKiemKe = khoaKiemKeGuard == null ? null
                        : khoaKiemKeGuard.thieuDoKiemKe(khoId, List.of(lo.getId()), conLai, e.getValue(), "xuất kho", null);
                if (doKiemKe != null) throw doKiemKe.loi();
                throw new CommonException(ThongDiep.of("khoVanHanh.loChiConCoTheLay", lo.getMaLo(), hienThi(conLai.max(BigDecimal.ZERO)), hienThi(e.getValue())),
                        HttpStatus.CONFLICT, null);
            }
            phanBoMoi.add(new PhanBoLoFifo.Lo(lo.getId(), e.getValue()));
        }
        // Phiếu nhặt đơn bán không lấy phần phiếu chuyển đang giữ chỗ mà chưa chọn lô (phiếu nhặt chuyển kho đã được
        // kiểm khi duyệt phiếu chuyển)
        if (!pickList.laChuyenKho()) {
            BigDecimal giuChoChuyen = giuChoChuyenKhoService.taiKhoNgoaiPhieuNhat(khoId, List.of(bienTheId))
                    .getOrDefault(bienTheId, BigDecimal.ZERO);
            BigDecimal conLaiCuaMa = tonTheoLo.values().stream()
                    .map(t -> LoDangGiuService.conLai(t, dangGiu).max(BigDecimal.ZERO))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (giuChoChuyen.signum() > 0 && tongYeuCau.compareTo(conLaiCuaMa.subtract(giuChoChuyen)) > 0) {
                throw new CommonException(ThongDiep.of("khoVanHanh.skuChiConGiuChoChuyen",
                        sku, hienThi(conLaiCuaMa.subtract(giuChoChuyen).max(BigDecimal.ZERO)), hienThi(giuChoChuyen), hienThi(tongYeuCau)), HttpStatus.CONFLICT, null);
            }
        }

        NguoiDung nguoiSua = nguoiDungRepository.findById(authUser.getId()).orElse(null);
        String cu = moTaPhanBoCoKe(phanBoLoNhatHangRepository.findByChiTietId(dong.getId()), khoId);
        phanBoLoNhatHangRepository.deleteByChiTietId(dong.getId());
        List<PhanBoLoNhatHang> daLuu = new ArrayList<>();
        for (PhanBoLoFifo.Lo lo : phanBoMoi) {
            PhanBoLoNhatHang pb = phanBoLoNhatHangRepository.save(PhanBoLoNhatHang.builder()
                    .chiTietNhatHang(dong)
                    .loHang(loHangRepository.getReferenceById(lo.loHangId()))
                    .soLuong(lo.soLuong())
                    .nguoiCapNhat(nguoiSua)
                    .ngayCapNhat(Instant.now())
                    .build());
            // Chia ra kệ (kệ chọn tay hoặc tự chia), bỏ kệ đang kiểm kê và phần phiếu nhặt khác đã giữ trên kệ
            if (phanBoKeService != null) {
                phanBoKeService.ghiTheoChon(pb, khoId, pickList.getId(), keChon.get(lo.loHangId()));
            }
            daLuu.add(pb);
        }

        String moi = daLuu.isEmpty() ? moTaPhanBo(daLuu) : moTaPhanBoCoKe(daLuu, khoId);
        ghiNhatKySauCommit(pickList, IHanhDong.phan_bo_lo_nhat_hang, cu, moi,
                "Phân bổ lô cho [" + sku + "] ở phiếu nhặt " + pickList.getMaPickList(), authUser.getId());
        return getChiTietPickList(pickList.getId());
    }

    /** Kiểm tra quyền truy cập kho của phiếu nhặt (quản trị viên xem mọi kho), trả người đang thao tác. */
    private NguoiDungAuthInfo kiemTraKhoPhieuNhat(DanhSachNhatHang pickList) {
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();
        if (authUser == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nguoiDungChuaXacThucHeThong"));
        }
        boolean isAdmin = authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_tri_vien);
        Integer contextKhoId = SecurityContextHolder.getKhoId();
        if (!isAdmin && contextKhoId != null && !contextKhoId.equals(pickList.getKhoXuat().getId())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.khongCoQuyenThaoTacPickListKhoKhac"));
        }
        return authUser;
    }

    private static ChiTietNhatHang layDongCuaPhieu(DanhSachNhatHang pickList, Integer chiTietId) {
        return (pickList.getChiTietNhatHangs() == null ? List.<ChiTietNhatHang>of() : pickList.getChiTietNhatHangs())
                .stream().filter(ct -> ct.getId().equals(chiTietId)).findFirst()
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.dongKhongThuocPhieuNhat", pickList.getMaPickList()),
                        HttpStatus.NOT_FOUND, null));
    }

    /**
     * Phân bổ FIFO cho các dòng vừa tạo của phiếu nhặt (giữ lô ngay khi tạo). Mỗi dòng một biến thể khác nhau nên
     * lô không chồng nhau giữa các dòng. Lô không đủ thì phân bổ phần có.
     * {@code truGiuChoChuyen}: phiếu nhặt đơn bán không lấy phần phiếu chuyển đang giữ chỗ mà chưa chọn lô (đọc sau khi khóa
     * dòng tồn, như lúc tạo phiếu chuyển).
     */
    private void phanBoFifoBanDau(Integer khoId, List<ChiTietNhatHang> dongs, boolean truGiuChoChuyen) {
        List<Integer> bienTheIds = dongs.stream().map(d -> d.getBienTheSanPham().getId()).distinct().toList();
        List<TonKhoTheoLo> tonList = loDangGiuService.khoaTonTheoBienThe(khoId, bienTheIds);
        Map<Integer, BigDecimal> dangGiu = loDangGiuService.dangGiuTheoLo(khoId,
                tonList.stream().map(t -> t.getLoHang().getId()).toList(), null, null);
        Map<Integer, BigDecimal> giuChoChuyen = truGiuChoChuyen
                ? giuChoChuyenKhoService.taiKhoNgoaiPhieuNhat(khoId, bienTheIds) : Map.of();
        for (ChiTietNhatHang dong : dongs) {
            List<PhanBoLoFifo.Lo> conLai = conLaiTheoFifo(tonList, dong.getBienTheSanPham().getId(), dangGiu, Map.of());
            BigDecimal giuChoMa = giuChoChuyen.getOrDefault(dong.getBienTheSanPham().getId(), BigDecimal.ZERO);
            BigDecimal duocLay = PhanBoLoFifo.tong(conLai).subtract(giuChoMa).max(BigDecimal.ZERO);
            // Phiếu nhặt đơn bán thiếu vì hàng đang kiểm kê (kiểm toàn kho, danh mục, kệ đang khóa): chặn tạo phiếu, nêu đợt —
            // không tạo phiếu phân bổ thiếu rồi để người nhặt quét lấy hàng ở kệ đang đếm (đặc tả kiểm kê 8.2). Phiếu nhặt
            // chuyển kho tạo bên trong Duyệt / Giao bù phiếu chuyển: giữ phân bổ phần có (chặn ở đây hủy cả lần duyệt);
            // quét và Hoàn tất nhặt vẫn chặn phần đang kiểm
            if (truGiuChoChuyen && khoaKiemKeGuard != null && dong.getSoLuongCanNhat().compareTo(duocLay) > 0) {
                Integer bienTheId = dong.getBienTheSanPham().getId();
                KhoaKiemKeGuard.ThieuDoKiemKe doKiemKe = khoaKiemKeGuard.thieuDoKiemKe(khoId, tonList.stream()
                                .filter(t -> bienTheId.equals(t.getLoHang().getBienTheSanPham().getId()))
                                .map(t -> t.getLoHang().getId()).toList(),
                        duocLay, kk -> {
                            Map<Integer, BigDecimal> boKiemKe = new HashMap<>(dangGiu);
                            kk.forEach((lo, sl) -> boKiemKe.computeIfPresent(lo, (k, v) -> v.subtract(sl).max(BigDecimal.ZERO)));
                            return PhanBoLoFifo.tong(conLaiTheoFifo(tonList, bienTheId, boKiemKe, Map.of()))
                                    .subtract(giuChoMa).max(BigDecimal.ZERO);
                        }, dong.getSoLuongCanNhat(), "tạo phiếu nhặt", dong.getBienTheSanPham().getMaSku());
                if (doKiemKe != null) throw doKiemKe.loi();
            }
            for (PhanBoLoFifo.Lo lo : PhanBoLoFifo.layFifo(conLai, dong.getSoLuongCanNhat().min(duocLay))) {
                PhanBoLoNhatHang pb = phanBoLoNhatHangRepository.save(PhanBoLoNhatHang.builder()
                        .chiTietNhatHang(dong)
                        .loHang(loHangRepository.getReferenceById(lo.loHangId()))
                        .soLuong(lo.soLuong())
                        .ngayCapNhat(Instant.now())
                        .build());
                if (phanBoKeService != null) {
                    phanBoKeService.ghi(pb, khoId, dong.getDanhSachNhatHang().getId());
                }
            }
        }
    }

    /**
     * Còn lại của các lô một biến thể theo thứ tự FIFO, cộng lại phần {@code daCo} (phân bổ hiện có của chính
     * dòng, không tính là "đang giữ" với chính nó). Lô còn lại ≤ 0 bị bỏ.
     */
    private static List<PhanBoLoFifo.Lo> conLaiTheoFifo(List<TonKhoTheoLo> tonList, Integer bienTheId,
                                                        Map<Integer, BigDecimal> dangGiu, Map<Integer, BigDecimal> daCo) {
        return tonList.stream()
                .filter(t -> bienTheId.equals(t.getLoHang().getBienTheSanPham().getId()))
                .sorted(LoDangGiuService.FIFO)
                .map(t -> new PhanBoLoFifo.Lo(t.getLoHang().getId(),
                        LoDangGiuService.conLai(t, dangGiu).subtract(daCo.getOrDefault(t.getLoHang().getId(), BigDecimal.ZERO))))
                .filter(lo -> lo.soLuong().signum() > 0)
                .collect(Collectors.toList());
    }

    private Map<Integer, TonKhoTheoLo> tonTheoLo(Integer khoId, Collection<Integer> loHangIds) {
        if (loHangIds.isEmpty()) return Map.of();
        return tonKhoTheoLoRepository.findByKho_IdAndLoHang_IdIn(khoId, loHangIds).stream()
                .collect(Collectors.toMap(t -> t.getLoHang().getId(), t -> t, (a, b) -> a));
    }

    /** Sắp phân bổ theo FIFO của lô tại kho (lô không còn dòng tồn xếp cuối). */
    private static List<PhanBoLoNhatHang> sapPhanBoFifo(List<PhanBoLoNhatHang> phanBo, Map<Integer, TonKhoTheoLo> tonTheoLo) {
        return phanBo.stream().sorted(Comparator
                .comparing((PhanBoLoNhatHang pb) -> {
                    TonKhoTheoLo t = tonTheoLo.get(pb.getLoHang().getId());
                    return t != null && t.getNgayNhapGanNhat() != null ? t.getNgayNhapGanNhat() : Instant.MAX;
                })
                .thenComparing(pb -> pb.getLoHang().getId()))
                .collect(Collectors.toList());
    }

    private static String moTaPhanBo(List<PhanBoLoNhatHang> phanBo) {
        if (phanBo.isEmpty()) return "Chưa phân bổ";
        return phanBo.stream().map(pb -> pb.getLoHang().getMaLo() + " × " + hienThi(pb.getSoLuong()))
                .collect(Collectors.joining(", "));
    }

    private static String maLo(Map<Integer, TonKhoTheoLo> tonTheoLo, Integer loHangId) {
        TonKhoTheoLo t = tonTheoLo.get(loHangId);
        return t != null ? t.getLoHang().getMaLo() : "#" + loHangId;
    }

    private static String hienThi(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    /** Số lượng của dòng đơn còn phải xuất: đặt − đã xuất thật (đơn 2 - đã xuất một phần chỉ nhặt phần còn lại). */
    private BigDecimal soLuongConPhaiXuat(DonBanHang don, ChiTietDonBanHang ctd) {
        BigDecimal dat = ctd.getSoLuongDat() != null ? ctd.getSoLuongDat() : BigDecimal.ZERO;
        if (ctd.getBienTheSanPham() == null || don.getTrangThai() == null
                || don.getTrangThai() != ITrangThaiDonBanHang.DANG_XUAT_KHO) {
            return dat;
        }
        BigDecimal daXuat = chiTietPhieuXuatKhoRepository.sumSoLuongDaXuatThucTe(don.getId(), ctd.getBienTheSanPham().getId());
        return daXuat != null ? dat.subtract(daXuat).max(BigDecimal.ZERO) : dat;
    }

    /**
     * Tóm tắt hàng của đơn cho thẻ đơn ở màn nhặt: "3 × Áo khoác A, 2 × Quần B +1 sản phẩm".
     * Chỉ để hiện (không lưu, không in) nên chữ cố định theo ngôn ngữ của request.
     */
    private static String tomTatHang(DonBanHang don) {
        List<ChiTietDonBanHang> dongs = don.getChiTietDonBanHangs() != null ? don.getChiTietDonBanHangs() : List.of();
        String dau = dongs.stream().limit(2).map(ct -> {
            BienTheSanPham bt = ct.getBienTheSanPham();
            String ten = bt != null && bt.getSanPham() != null ? bt.getSanPham().getTenSanPham()
                    : (bt != null ? bt.getMaSku() : ThongDiep.dich("hienThiXuatKho.sanPham"));
            return hienThi(ct.getSoLuongDat()) + " × " + ten;
        }).collect(Collectors.joining(", "));
        return dongs.size() > 2 ? ThongDiep.dich("hienThiXuatKho.tomTatHangThem", dau, dongs.size() - 2) : dau;
    }

    /** Nhật ký ghi SAU commit bằng giao dịch riêng: lỗi ghi nhật ký không làm hỏng thao tác chính. */
    private void ghiNhatKySauCommit(DanhSachNhatHang pickList, String hanhDong, String giaTriCu, String giaTriMoi,
                                    String ghiChu, Integer nguoiId) {
        Integer phieuId = pickList.getId();
        Kho kho = pickList.getKhoXuat();
        SauCommit.chay("Ghi nhật ký phiếu nhặt " + pickList.getMaPickList(), () -> lichSuThayDoiService.createGiaoDichRieng(
                LichSuThayDoi.builder()
                        .loaiThamChieu(ITable.danh_sach_nhat_hang)
                        .idThamChieu(phieuId)
                        .kho(kho)
                        .hanhDong(hanhDong)
                        .giaTriCu(giaTriCu)
                        .giaTriMoi(giaTriMoi)
                        .nguoiThucHien(nguoiDungRepository.findById(nguoiId).orElse(null))
                        .ngayThucHien(Instant.now())
                        .ghiChu(ghiChu)
                        .build()));
    }

    /**
     * Chốt lô lúc Hoàn tất nhặt rồi chia cho từng đơn hợp lệ. Trả về [đơn → [biến thể → lô]].
     * <ul>
     *   <li>Phân bổ đã lưu phải còn đủ lô (tồn có thể đã đổi do kiểm kê / điều chỉnh) — không thì bắt phân bổ lại.</li>
     *   <li>Thiếu so với số các đơn cần thì bù theo FIFO; vẫn thiếu thì chặn, báo quản lý kiểm kê.</li>
     *   <li>Phần phân bổ thừa (đơn hủy ngoài luồng phiếu nhặt) bỏ qua: hàng đó phải trả về kệ.</li>
     * </ul>
     */
    private Map<Integer, Map<Integer, List<PhanBoLoFifo.Lo>>> chotVaChiaLo(DanhSachNhatHang pickList,
                                                                           List<ChiTietNhatHang> chiTiets,
                                                                           List<DonBanHang> donHopLe) {
        Integer khoId = pickList.getKhoXuat().getId();
        List<Integer> bienTheIds = chiTiets.stream().map(ct -> ct.getBienTheSanPham().getId()).distinct().toList();
        List<TonKhoTheoLo> tonList = loDangGiuService.khoaTonTheoBienThe(khoId, bienTheIds);
        Map<Integer, TonKhoTheoLo> tonTheoLo = tonList.stream()
                .collect(Collectors.toMap(t -> t.getLoHang().getId(), t -> t, (a, b) -> a));
        Map<Integer, BigDecimal> dangGiu = loDangGiuService.dangGiuTheoLo(khoId, tonTheoLo.keySet(), pickList.getId(), null);
        Map<Integer, BigDecimal> giuChoChuyen = giuChoChuyenKhoService.taiKhoNgoaiPhieuNhat(khoId, bienTheIds);
        Map<Integer, List<PhanBoLoNhatHang>> phanBoTheoDong = phanBoLoNhatHangRepository.findByPhieuNhatId(pickList.getId())
                .stream().collect(Collectors.groupingBy(pb -> pb.getChiTietNhatHang().getId()));

        // Đơn đặt sớm nhận lô cũ trước
        List<DonBanHang> donTheoThuTu = donHopLe.stream().sorted(Comparator
                .comparing((DonBanHang d) -> d.getNgayDatHang() != null ? d.getNgayDatHang()
                        : (d.getNgayTao() != null ? d.getNgayTao() : Instant.MAX))
                .thenComparing(DonBanHang::getId)).toList();

        Map<Integer, Map<Integer, List<PhanBoLoFifo.Lo>>> ketQua = new HashMap<>();
        for (ChiTietNhatHang dong : chiTiets) {
            Integer bienTheId = dong.getBienTheSanPham().getId();

            Map<Integer, BigDecimal> canTheoDon = new LinkedHashMap<>();
            for (DonBanHang d : donTheoThuTu) {
                BigDecimal can = (d.getChiTietDonBanHangs() == null ? List.<ChiTietDonBanHang>of() : d.getChiTietDonBanHangs())
                        .stream()
                        .filter(ct -> ct.getBienTheSanPham() != null && bienTheId.equals(ct.getBienTheSanPham().getId()))
                        .map(ct -> soLuongConPhaiXuat(d, ct))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                if (can.signum() > 0) canTheoDon.put(d.getId(), can);
            }
            BigDecimal tongCanDon = canTheoDon.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            if (tongCanDon.signum() == 0) continue;

            List<PhanBoLoFifo.Lo> phanBoFifo = chotLoCuaDong(dong, tongCanDon, tonList, tonTheoLo, dangGiu,
                    phanBoTheoDong.getOrDefault(dong.getId(), List.of()), giuChoChuyen.get(bienTheId));
            Map<Integer, BigDecimal> dungTheoLo = new HashMap<>();
            PhanBoLoFifo.chiaChoDon(phanBoFifo, canTheoDon).forEach((donId, los) -> {
                ketQua.computeIfAbsent(donId, k -> new HashMap<>()).put(bienTheId, los);
                los.forEach(lo -> dungTheoLo.merge(lo.loHangId(), lo.soLuong(), BigDecimal::add));
            });
            catKeTheoPhanDung(dong, dungTheoLo);
        }
        return ketQua;
    }

    /**
     * Chốt lô của một dòng nhặt lúc Hoàn tất (dùng chung cho phiếu bán và phiếu chuyển kho): phân bổ đã lưu phải còn đủ
     * lô (tồn có thể đã đổi do kiểm kê / điều chỉnh) — không thì bắt phân bổ lại; thiếu so với {@code can} thì bù theo
     * FIFO và lưu phần bù; vẫn thiếu thì chặn, báo quản lý kiểm kê. Trả phân bổ (đã gồm phần bù) sắp FIFO, có thể THỪA
     * so với {@code can} (đơn hủy ngoài luồng phiếu nhặt): bên gọi chỉ lấy đủ phần cần.
     * {@code dangGiu}: phần nơi khác giữ theo lô, KHÔNG tính chính phiếu nhặt này.
     */
    private List<PhanBoLoFifo.Lo> chotLoCuaDong(ChiTietNhatHang dong, BigDecimal can, List<TonKhoTheoLo> tonList,
                                                Map<Integer, TonKhoTheoLo> tonTheoLo, Map<Integer, BigDecimal> dangGiu,
                                                List<PhanBoLoNhatHang> daLuu, BigDecimal giuChoChuyen) {
        Integer bienTheId = dong.getBienTheSanPham().getId();
        String sku = dong.getBienTheSanPham().getMaSku();
        Map<Integer, BigDecimal> daCo = new HashMap<>();
        daLuu.forEach(pb -> daCo.merge(pb.getLoHang().getId(), pb.getSoLuong(), BigDecimal::add));
        for (Map.Entry<Integer, BigDecimal> e : daCo.entrySet()) {
            TonKhoTheoLo t = tonTheoLo.get(e.getKey());
            BigDecimal conLai = t != null ? LoDangGiuService.conLai(t, dangGiu) : BigDecimal.ZERO;
            if (e.getValue().compareTo(conLai) > 0) {
                // Lô đã phân bổ nay nằm ở kệ / phạm vi đang kiểm kê: nói rõ đợt thay cho "đang phân bổ"
                DanhSachNhatHang phieuCuaDong = dong.getDanhSachNhatHang();
                KhoaKiemKeGuard.ThieuDoKiemKe doKiemKe = khoaKiemKeGuard == null || phieuCuaDong == null
                        || phieuCuaDong.getKhoXuat() == null ? null
                        : khoaKiemKeGuard.thieuDoKiemKe(phieuCuaDong.getKhoXuat().getId(), List.of(e.getKey()), conLai,
                        e.getValue(), "xuất kho", null);
                if (doKiemKe != null) throw doKiemKe.loi();
                String maLo = t != null ? t.getLoHang().getMaLo() : daLuu.stream()
                        .filter(pb -> pb.getLoHang().getId().equals(e.getKey()))
                        .map(pb -> pb.getLoHang().getMaLo()).findFirst().orElse("#" + e.getKey());
                throw new CommonException(ThongDiep.of("khoVanHanh.loChiConNhungDangPhanBo", maLo, sku, hienThi(conLai.max(BigDecimal.ZERO)), hienThi(e.getValue())),
                        HttpStatus.CONFLICT, null);
            }
        }

        BigDecimal tongDaCo = daCo.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (tongDaCo.compareTo(can) < 0) {
            List<PhanBoLoFifo.Lo> conLaiFifo = conLaiTheoFifo(tonList, bienTheId, dangGiu, daCo);
            // Phần bù không lấy vào phần phiếu chuyển đang giữ chỗ mà chưa chọn lô (chỉ phiếu nhặt đơn bán truyền > 0)
            BigDecimal giuCho = giuChoChuyen == null ? BigDecimal.ZERO : giuChoChuyen;
            BigDecimal canBu = can.subtract(tongDaCo)
                    .min(PhanBoLoFifo.tong(conLaiFifo).subtract(giuCho).max(BigDecimal.ZERO));
            List<PhanBoLoFifo.Lo> bu = PhanBoLoFifo.layFifo(conLaiFifo, canBu);
            BigDecimal tongSauBu = tongDaCo.add(PhanBoLoFifo.tong(bu));
            if (tongSauBu.compareTo(can) < 0) {
                DanhSachNhatHang phieu = dong.getDanhSachNhatHang();
                // Thiếu chỉ vì phần đang kiểm kê: nói rõ đợt, không báo quản lý "thiếu tồn theo lô" (không phải lệch sổ)
                Integer khoXuatId = phieu == null || phieu.getKhoXuat() == null ? null : phieu.getKhoXuat().getId();
                KhoaKiemKeGuard.ThieuDoKiemKe doKiemKe = khoaKiemKeGuard == null ? null
                        : khoaKiemKeGuard.thieuDoKiemKe(khoXuatId, tonList.stream()
                                .filter(t -> bienTheId.equals(t.getLoHang().getBienTheSanPham().getId()))
                                .map(t -> t.getLoHang().getId()).toList(),
                        tongSauBu, kk -> {
                            // Bù lại theo FIFO như trên nhưng bỏ phần đang kiểm kê ra: vẫn thiếu thì không phải do kiểm kê
                            Map<Integer, BigDecimal> boKiemKe = new HashMap<>(dangGiu);
                            kk.forEach((lo, sl) -> boKiemKe.computeIfPresent(lo, (k, v) -> v.subtract(sl).max(BigDecimal.ZERO)));
                            BigDecimal conBu = PhanBoLoFifo.tong(conLaiTheoFifo(tonList, bienTheId, boKiemKe, daCo))
                                    .subtract(giuCho).max(BigDecimal.ZERO);
                            return tongDaCo.add(conBu);
                        }, can, "xuất kho", null);
                if (doKiemKe != null) throw doKiemKe.loi();
                // Báo quản lý kho sau khi giao dịch hoàn tác (lúc này còn giữ khóa tồn / phiếu nhặt)
                NguoiDungAuthInfo nguoi = SecurityContextHolder.getUser();
                thongBaoXuatKhoService.thieuTonTheoLo(phieu == null ? null : phieu.getId(),
                        phieu == null ? null : phieu.getMaPickList(),
                        phieu == null || phieu.getKhoXuat() == null ? null : phieu.getKhoXuat().getId(),
                        bienTheId, sku, can, tongSauBu, nguoi == null ? null : nguoi.getId());
                throw new CommonException(giuCho.signum() > 0
                        ? ThongDiep.of("khoVanHanh.khongDuTonTheoLoCoGiuCho", sku, hienThi(can), hienThi(tongSauBu), hienThi(giuCho))
                        : ThongDiep.of("khoVanHanh.khongDuTonTheoLo", sku, hienThi(can), hienThi(tongSauBu)),
                        HttpStatus.CONFLICT, null);
            }
            for (PhanBoLoFifo.Lo lo : bu) {
                PhanBoLoNhatHang cu = daLuu.stream().filter(pb -> pb.getLoHang().getId().equals(lo.loHangId()))
                        .findFirst().orElse(null);
                Integer khoId = dong.getDanhSachNhatHang().getKhoXuat().getId();
                Integer phieuNhatId = dong.getDanhSachNhatHang().getId();
                if (cu != null) {
                    cu.setSoLuong(cu.getSoLuong().add(lo.soLuong()));
                    phanBoLoNhatHangRepository.save(cu);
                    // Giữ kệ đã chia, chia thêm phần bù
                    if (phanBoKeService != null) phanBoKeService.ghiThem(cu, khoId, phieuNhatId, lo.soLuong());
                } else {
                    PhanBoLoNhatHang pb = phanBoLoNhatHangRepository.save(PhanBoLoNhatHang.builder()
                            .chiTietNhatHang(dong)
                            .loHang(loHangRepository.getReferenceById(lo.loHangId()))
                            .soLuong(lo.soLuong())
                            .ngayCapNhat(Instant.now())
                            .build());
                    if (phanBoKeService != null) phanBoKeService.ghi(pb, khoId, phieuNhatId);
                }
                daCo.merge(lo.loHangId(), lo.soLuong(), BigDecimal::add);
            }
        }

        return daCo.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<Integer, BigDecimal> e) -> {
                    TonKhoTheoLo t = tonTheoLo.get(e.getKey());
                    return t != null && t.getNgayNhapGanNhat() != null ? t.getNgayNhapGanNhat() : Instant.MAX;
                }).thenComparing(Map.Entry::getKey))
                .map(e -> new PhanBoLoFifo.Lo(e.getKey(), e.getValue()))
                .toList();
    }

    /**
     * Hoàn tất nhặt: phân bổ thừa so với phần thật sự lên phiếu xuất (đơn hủy ngoài luồng phiếu nhặt) thì bớt dòng kệ cho
     * bằng phần dùng — phần thừa coi là hàng phải trả về, không giữ kệ tới lúc xuất. Bớt phần chưa có kệ trước.
     */
    private void catKeTheoPhanDung(ChiTietNhatHang dong, Map<Integer, BigDecimal> dungTheoLo) {
        if (phanBoKeService == null || !phanBoKeService.batDuoc()) return;
        for (PhanBoLoNhatHang pb : phanBoLoNhatHangRepository.findByChiTietId(dong.getId())) {
            BigDecimal dung = dungTheoLo.getOrDefault(pb.getLoHang().getId(), BigDecimal.ZERO);
            if (dung.compareTo(pb.getSoLuong()) < 0) phanBoKeService.catBot(pb, dung);
        }
    }

    /**
     * Đơn bị hủy khi phiếu nhặt còn mở làm giảm số cần nhặt của dòng: cắt phân bổ từ lô mới nhất cho bằng số mới
     * (phần cắt trả lại cho nơi khác dùng).
     */
    private void catPhanBoTheoSoCanNhat(DanhSachNhatHang pickList, ChiTietNhatHang dong) {
        List<PhanBoLoNhatHang> daLuu = phanBoLoNhatHangRepository.findByChiTietId(dong.getId());
        if (daLuu.isEmpty()) return;
        Map<Integer, TonKhoTheoLo> tonTheoLo = tonTheoLo(pickList.getKhoXuat().getId(),
                daLuu.stream().map(pb -> pb.getLoHang().getId()).collect(Collectors.toSet()));
        List<PhanBoLoNhatHang> theoFifo = sapPhanBoFifo(daLuu, tonTheoLo);
        BigDecimal canMoi = dong.getSoLuongCanNhat() != null ? dong.getSoLuongCanNhat() : BigDecimal.ZERO;
        List<PhanBoLoFifo.Lo> sauCat = PhanBoLoFifo.catTuLoMoiNhat(theoFifo.stream()
                .map(pb -> new PhanBoLoFifo.Lo(pb.getLoHang().getId(), pb.getSoLuong())).toList(), canMoi);
        Map<Integer, BigDecimal> conGiu = sauCat.stream()
                .collect(Collectors.toMap(PhanBoLoFifo.Lo::loHangId, PhanBoLoFifo.Lo::soLuong));
        for (PhanBoLoNhatHang pb : theoFifo) {
            BigDecimal moi = conGiu.get(pb.getLoHang().getId());
            if (moi == null) {
                phanBoLoNhatHangRepository.delete(pb);
            } else if (moi.compareTo(pb.getSoLuong()) != 0) {
                pb.setSoLuong(moi);
                phanBoLoNhatHangRepository.save(pb);
                // Bớt phần chưa có kệ trước, rồi từ kệ xếp cuối
                if (phanBoKeService != null) phanBoKeService.catBot(pb, moi);
            }
        }
    }

    /** READ_COMMITTED: sau khi chờ khóa phiếu nhặt, các lần đọc tiếp thấy bản vừa ghi xong (xem khoaDongVaPhieuNhat). */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public DanhSachNhatHangDto phanCongNguoiNhat(Integer id, PhanCongNguoiNhatRequest request) {
        if (id == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.idDotNhatTrong"));
        }
        if (request == null || request.getNguoiNhatId() == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.idNhanVienNhatTrong"));
        }

        Integer contextKhoId = SecurityContextHolder.getKhoId();
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();
        if (authUser == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nguoiDungChuaXacThucHeThong"));
        }
        if (contextKhoId == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.chonNguCanhKho"));
        }

        DanhSachNhatHang pickList = danhSachNhatHangRepository.findById(id)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.pickListKhongTimThayId", id)));

        boolean isAdmin = authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_tri_vien);
        if (!isAdmin && (pickList.getKhoXuat() == null || !contextKhoId.equals(pickList.getKhoXuat().getId()))) {
            throw new CommonException(ThongDiep.of("khoVanHanh.khongCoQuyenDotNhatKhoKhac"));
        }

        // Khóa dòng nhặt rồi phiếu nhặt và đọc lại bản mới nhất trước khi kiểm: phân công chạy chồng với Hủy phiếu chuyển /
        // Hoàn tất nhặt thì chờ, rồi bị chặn ở kiểm tra dưới thay vì ghi đè phiếu đã kết thúc (lưu ghi lại mọi cột)
        khoaDongVaPhieuNhat(pickList);

        // Kiểm tra trạng thái hợp lệ của Pick List
        String trangThaiHienTai = pickList.getTrangThai();
        if ("da_nhat".equalsIgnoreCase(trangThaiHienTai) || "da_xuat".equalsIgnoreCase(trangThaiHienTai) || "da_huy".equalsIgnoreCase(trangThaiHienTai)) {
            throw new CommonException(ThongDiep.of("khoVanHanh.khongPhanCongLaiTrangThai", trangThaiHienTai),
                    HttpStatus.CONFLICT, null);
        }

        // Kiểm tra nhân viên được gán
        NguoiDung assignee = nguoiDungRepository.findById(request.getNguoiNhatId())
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.nhanVienNhatKhongTimThayId", request.getNguoiNhatId())));

        if (assignee.getTrangThai() == null || assignee.getTrangThai() != 1) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nguoiNhatNgungHoatDong"));
        }

        // Kiểm tra quyền: nếu là nhân viên kho thì chỉ được tự nhận việc (self-assign)
        boolean isQuanLy = isAdmin || (authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_ly_kho));
        if (!isQuanLy && !authUser.getId().equals(request.getNguoiNhatId())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nhanVienChiTuNhanViec"));
        }
        // Nhân viên kho chỉ tự nhận phiếu CHƯA có người nhặt — không nhận lại phiếu đã giao cho người khác
        if (!isQuanLy && pickList.getNguoiNhat() != null && !authUser.getId().equals(pickList.getNguoiNhat().getId())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.phieuNhatDaGiaoCho", pickList.getMaPickList(), pickList.getNguoiNhat().getHoTen()),
                    HttpStatus.CONFLICT, null);
        }
        kiemTraNguoiDuocGiao(assignee, pickList.getKhoXuat(), authUser);

        String oldPickerName = pickList.getNguoiNhat() != null ? pickList.getNguoiNhat().getHoTen() : "Chưa phân công";
        Integer oldPickerId = pickList.getNguoiNhat() != null ? pickList.getNguoiNhat().getId() : null;
        pickList.setNguoiNhat(assignee);
        if (StringUtils.hasText(request.getGhiChu())) {
            pickList.setGhiChu(request.getGhiChu().trim());
        }
        pickList = danhSachNhatHangRepository.save(pickList);

        // Ghi nhận nhật ký kiểm toán
        NguoiDung currentUser = nguoiDungRepository.findById(authUser.getId()).orElse(assignee);
        try {
            lichSuThayDoiService.create(
                    LichSuThayDoi.builder()
                            .loaiThamChieu(ITable.danh_sach_nhat_hang)
                            .idThamChieu(pickList.getId())
                            .kho(pickList.getKhoXuat())
                            .hanhDong(IHanhDong.phan_cong_nhat_hang)
                            .giaTriCu(oldPickerName)
                            .giaTriMoi(assignee.getHoTen() + " (ID: " + assignee.getId() + ")")
                            .nguoiThucHien(currentUser)
                            .ngayThucHien(Instant.now())
                            .ghiChu(StringUtils.hasText(request.getGhiChu()) ? request.getGhiChu() : "Phân công nhân viên nhặt hàng")
                            .build()
            );
        } catch (Exception e) {
            log.warn("Không thể ghi log lịch sử phân công cho Pick List {}: {}", pickList.getMaPickList(), e.getMessage());
        }
        // Báo người được giao và người bị đổi ra (tự nhận phiếu thì không báo; gửi sau commit)
        thongBaoXuatKhoService.daGiaoPhieuNhat(pickList, oldPickerId, assignee.getId(), authUser.getId());

        return getChiTietPickList(pickList.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<NguoiNhatHopLeDto> getNguoiNhatHopLe(Integer pickListId) {
        DanhSachNhatHang pickList = danhSachNhatHangRepository.findById(pickListId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.pickListKhongTimThayId", pickListId)));
        kiemTraKhoPhieuNhat(pickList);
        return phanQuyenNguoiDungKhoRepository
                .nguoiDungTheoKhoVaVaiTroTai(pickList.getKhoXuat().getId(), VAI_TRO_NHAT_HANG, Instant.now()).stream()
                .map(nd -> NguoiNhatHopLeDto.builder()
                        .id(nd.getId())
                        .hoTen(nd.getHoTen())
                        .tenDangNhap(nd.getTenDangNhap())
                        .vaiTro(nd.getVaiTro())
                        .build())
                .collect(Collectors.toList());
    }

    /** READ_COMMITTED: sau khi chờ khóa dòng nhặt / phiếu nhặt, các lần đọc tiếp thấy bản vừa ghi xong (xem khoaDongVaPhieuNhat). */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public KetQuaQuetBarcodeDto quetBarcode(Integer pickListId, QuetBarcodeRequest request) {
        if (pickListId == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.maPickListTrong"));
        }
        if (request == null || !StringUtils.hasText(request.getBarcode())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.maVachSkuTrong"));
        }

        DanhSachNhatHang pickList = danhSachNhatHangRepository.findById(pickListId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.pickListKhongTimThayId", pickListId)));

        Integer contextKhoId = SecurityContextHolder.getKhoId();
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();
        if (authUser == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nguoiDungChuaXacThucHeThong"));
        }

        boolean isAdmin = authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_tri_vien);
        if (!isAdmin && contextKhoId != null && !contextKhoId.equals(pickList.getKhoXuat().getId())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.khongCoQuyenQuetPickListKhoKhac"));
        }

        // Khóa dòng nhặt rồi phiếu nhặt và đọc lại bản mới nhất TRƯỚC khi kiểm trạng thái: quét chạy chồng với Hủy phiếu
        // chuyển / Hoàn tất nhặt thì chờ, rồi bị chặn ở kiểm tra dưới thay vì ghi đè phiếu đã Đã hủy / Đã nhặt thành Đang
        // nhặt (bảng không có cột phiên bản, lưu ghi lại mọi cột)
        List<ChiTietNhatHang> chiTiets = khoaDongVaPhieuNhat(pickList);

        // Kiểm tra State Machine
        String trangThai = pickList.getTrangThai();
        if ("da_nhat".equals(trangThai)) {
            throw new CommonException(ThongDiep.of("khoVanHanh.dotNhatDaHoanTatQuaTrinh"), HttpStatus.CONFLICT, null);
        }
        if ("da_xuat".equals(trangThai)) {
            throw new CommonException(ThongDiep.of("khoVanHanh.dotNhatDaXuatKho"), HttpStatus.CONFLICT, null);
        }
        if ("da_huy".equals(trangThai)) {
            throw new CommonException(ThongDiep.of("khoVanHanh.dotNhatDaHuy"), HttpStatus.CONFLICT, null);
        }

        // Bắt buộc phân công trước khi nhặt, với MỌI vai trò: chỉ người được giao mới quét nhặt được.
        // Quản lý kho / quản trị viên muốn tự nhặt thì phân công cho chính mình trước; nhân viên kho tự nhận việc.
        kiemTraNguoiNhat(pickList, authUser);

        // Nếu đang ở trạng thái cho_nhat, tự động chuyển sang dang_nhat
        if ("cho_nhat".equals(trangThai)) {
            pickList.setTrangThai("dang_nhat");
            danhSachNhatHangRepository.save(pickList);
        }

        String rawBarcode = request.getBarcode().trim();
        BigDecimal qtyToAdd = request.getSoLuong() != null && request.getSoLuong().compareTo(BigDecimal.ZERO) > 0
                ? request.getSoLuong().setScale(3, java.math.RoundingMode.HALF_UP)
                : BigDecimal.ONE.setScale(3, java.math.RoundingMode.HALF_UP);

        if (chiTiets == null || chiTiets.isEmpty()) {
            throw new CommonException(ThongDiep.of("khoVanHanh.dotNhatKhongCoMatHangCanNhat"));
        }

        // Tìm dòng chi tiết khớp với mã vạch hoặc SKU
        ChiTietNhatHang matchedItem = null;
        for (ChiTietNhatHang ctn : chiTiets) {
            BienTheSanPham bt = ctn.getBienTheSanPham();
            if (bt != null) {
                boolean matchSku = bt.getMaSku() != null && bt.getMaSku().equalsIgnoreCase(rawBarcode);
                boolean matchBarcode = bt.getMaVachSku() != null && bt.getMaVachSku().equalsIgnoreCase(rawBarcode);
                if (matchSku || matchBarcode) {
                    matchedItem = ctn;
                    break;
                }
            }
        }

        if (matchedItem == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.maKhongThuocDanhSachNhat", rawBarcode));
        }

        // Dòng đã khóa ở trên (chống mất cập nhật khi quét chồng hoặc webhook hủy đơn giảm số cần nhặt); nạp lại số của
        // dòng sẽ ghi: câu khóa không ghi đè thực thể đã nạp trước đó trong request
        ChiTietNhatHang lockedItem = matchedItem;
        entityManager.refresh(lockedItem);

        BigDecimal currentScanned = lockedItem.getSoLuongDaQuet() != null ? lockedItem.getSoLuongDaQuet() : BigDecimal.ZERO;
        BigDecimal required = lockedItem.getSoLuongCanNhat() != null ? lockedItem.getSoLuongCanNhat() : BigDecimal.ZERO;

        if (currentScanned.compareTo(required) >= 0) {
            throw new CommonException(ThongDiep.of("khoVanHanh.matHangDaNhatDu",
                    (lockedItem.getBienTheSanPham() != null ? lockedItem.getBienTheSanPham().getMaSku() : rawBarcode), currentScanned, required));
        }

        // Phần phân bổ của dòng nằm ở kệ vừa vào kiểm kê: dừng nhặt ở kệ đó (BA 8.2), quản lý đổi kệ trong Chọn lô
        if (phanBoKeService != null) {
            phanBoKeService.kiemTraQuet(pickList.getKhoXuat().getId(), lockedItem.getId());
        }

        BigDecimal newScanned = currentScanned.add(qtyToAdd);
        if (newScanned.compareTo(required) > 0) {
            throw new CommonException(ThongDiep.of("khoVanHanh.quetVuotYeuCauNhat", currentScanned, qtyToAdd, required));
        }
        // Quét vượt phần đã phân bổ lô: phần chưa phân bổ chỉ còn ở hàng đang kiểm kê thì dừng, không cho lấy hàng khỏi
        // kệ / phạm vi đang đếm (kiemTraQuet ở trên chỉ xét các dòng đã chia kệ)
        kiemTraQuetNgoaiPhanBo(pickList, lockedItem, newScanned);

        lockedItem.setSoLuongDaQuet(newScanned);
        lockedItem = chiTietNhatHangRepository.save(lockedItem);

        // Tính toán tổng tiến độ
        BigDecimal totalRequired = BigDecimal.ZERO;
        BigDecimal totalScanned = BigDecimal.ZERO;
        boolean allFinished = true;

        for (ChiTietNhatHang ctn : chiTiets) {
            BigDecimal can = ctn.getId().equals(lockedItem.getId()) ? lockedItem.getSoLuongCanNhat() : (ctn.getSoLuongCanNhat() != null ? ctn.getSoLuongCanNhat() : BigDecimal.ZERO);
            BigDecimal da = ctn.getId().equals(lockedItem.getId()) ? newScanned : (ctn.getSoLuongDaQuet() != null ? ctn.getSoLuongDaQuet() : BigDecimal.ZERO);
            totalRequired = totalRequired.add(can);
            totalScanned = totalScanned.add(da);
            if (da.compareTo(can) < 0) {
                allFinished = false;
            }
        }

        double percent = 0.0;
        if (totalRequired.compareTo(BigDecimal.ZERO) > 0) {
            percent = totalScanned.multiply(BigDecimal.valueOf(100))
                    .divide(totalRequired, 2, java.math.RoundingMode.HALF_UP).doubleValue();
            if (percent > 100.0) percent = 100.0;
        }

        BigDecimal remainingItem = required.subtract(newScanned);
        String itemStatus = remainingItem.compareTo(BigDecimal.ZERO) == 0 ? "da_xong" : "dang_nhat";

        // Ghi vết kiểm toán
        NguoiDung currentUser = nguoiDungRepository.findById(authUser.getId()).orElse(null);
        try {
            lichSuThayDoiService.create(
                    LichSuThayDoi.builder()
                            .loaiThamChieu(ITable.danh_sach_nhat_hang)
                            .idThamChieu(pickList.getId())
                            .kho(pickList.getKhoXuat())
                            .hanhDong(IHanhDong.quet_barcode)
                            .giaTriCu(currentScanned.toString())
                            .giaTriMoi(newScanned.toString())
                            .nguoiThucHien(currentUser)
                            .ngayThucHien(Instant.now())
                            .ghiChu("Quét mã " + rawBarcode + " (" + newScanned + "/" + required + ") cho đợt " + pickList.getMaPickList())
                            .build()
            );
        } catch (Exception e) {
            log.warn("Không thể ghi log quét barcode cho Pick List {}: {}", pickList.getMaPickList(), e.getMessage());
        }

        BienTheSanPham bt = lockedItem.getBienTheSanPham();
        String tenSp = bt != null && bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : (bt != null ? bt.getMaSku() : rawBarcode);
        String tenMau = bt != null && bt.getMauSac() != null ? bt.getMauSac().getTenMau() : "";
        String tenSize = bt != null && bt.getSize() != null ? bt.getSize().getTenSize() : "";

        return KetQuaQuetBarcodeDto.builder()
                .chiTietId(lockedItem.getId())
                .bienTheId(bt != null ? bt.getId() : null)
                .maSku(bt != null ? bt.getMaSku() : null)
                .maVachSku(bt != null ? bt.getMaVachSku() : null)
                .tenSanPham(tenSp)
                .tenMau(tenMau)
                .tenSize(tenSize)
                .viTriKho(null) // hệ thống chưa lưu vị trí kệ
                .soLuongCanNhat(required)
                .soLuongDaQuet(newScanned)
                .soLuongConLai(remainingItem)
                .trangThaiDong(itemStatus)
                .tongSoLuongCanNhat(totalRequired)
                .tongSoLuongDaQuet(totalScanned)
                .tongSoLuongConLai(totalRequired.subtract(totalScanned))
                .phanTramHoanThanh(percent)
                .coTheHoanTat(allFinished)
                .thongBao(ThongDiep.dich("khoVanHanh.daQuetSanPham", hienThi(qtyToAdd), tenSp, bt != null ? bt.getMaSku() : rawBarcode,
                        hienThi(newScanned), hienThi(required)))
                .build();
    }

    /**
     * Khóa các dòng nhặt (id tăng dần) rồi phiếu nhặt — cùng thứ tự với Hoàn tất nhặt, Hủy phiếu chuyển và đơn bị hủy trong
     * phiếu nhặt — rồi nạp lại phiếu nhặt từ CSDL (trạng thái, người nhặt mới nhất). Bảng không có cột phiên bản nên thao
     * tác ghi phiếu nhặt phải kiểm trạng thái SAU bước này. Trả các dòng nhặt đã khóa.
     */
    private List<ChiTietNhatHang> khoaDongVaPhieuNhat(DanhSachNhatHang pickList) {
        List<ChiTietNhatHang> chiTiets = chiTietNhatHangRepository.findByDanhSachNhatHangIdWithLockOrderByIdAsc(pickList.getId());
        entityManager.refresh(pickList, LockModeType.PESSIMISTIC_WRITE);
        return chiTiets;
    }

    /**
     * Bắt buộc phân công trước khi nhặt: phiếu chưa có người nhặt thì không ai quét được, và chỉ người được
     * giao mới quét được (kể cả quản lý kho / quản trị viên — muốn tự nhặt thì phân công cho chính mình).
     */
    private void kiemTraNguoiNhat(DanhSachNhatHang pickList, NguoiDungAuthInfo authUser) {
        NguoiDung nguoiNhat = pickList.getNguoiNhat();
        if (nguoiNhat == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.phieuNhatChuaPhanCongCanPhanCong", pickList.getMaPickList()), HttpStatus.CONFLICT, null);
        }
        if (!authUser.getId().equals(nguoiNhat.getId())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.phieuNhatDangGiaoChoNguoiKhac", pickList.getMaPickList(), nguoiNhat.getHoTen()),
                    HttpStatus.CONFLICT, null);
        }
    }

    /**
     * Người được giao phải nhặt được phiếu ở kho này ({@link #lyDoKhongNhatDuoc}). Quản trị viên không thuộc kho nào nên
     * chỉ tự nhận việc cho mình; người khác không giao phiếu cho quản trị viên được.
     */
    private void kiemTraNguoiDuocGiao(NguoiDung nguoiNhat, Kho kho, NguoiDungAuthInfo authUser) {
        if (IRoleType.quan_tri_vien.equals(nguoiNhat.getVaiTro()) && !nguoiNhat.getId().equals(authUser.getId())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.khongGiaoChoQuanTriVien"));
        }
        ThongDiep lyDo = lyDoKhongNhatDuoc(nguoiNhat, kho);
        if (lyDo != null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.khongGiaoDuocPhieuNhat", lyDo));
        }
    }

    /**
     * Lý do người nhặt không nhặt được phiếu của kho {@code kho} (null = nhặt được): tài khoản đang hoạt động, là nhân viên
     * kho / quản lý kho có phân quyền hiệu lực tại kho (cùng điều kiện với token đăng nhập). Quản trị viên nhặt được ở mọi kho.
     */
    private ThongDiep lyDoKhongNhatDuoc(NguoiDung nguoiNhat, Kho kho) {
        Object ten = StringUtils.hasText(nguoiNhat.getHoTen()) ? nguoiNhat.getHoTen().trim()
                : StringUtils.hasText(nguoiNhat.getTenDangNhap()) ? nguoiNhat.getTenDangNhap().trim()
                : ThongDiep.of("khoVanHanh.nguoiDungSo", nguoiNhat.getId());
        if (!Integer.valueOf(1).equals(nguoiNhat.getTrangThai())) {
            return ThongDiep.of("khoVanHanh.taiKhoanNguoiNhatTamKhoa", ten);
        }
        if (IRoleType.quan_tri_vien.equals(nguoiNhat.getVaiTro())) {
            return null;
        }
        if (nguoiNhat.getVaiTro() == null || !VAI_TRO_NHAT_HANG.contains(nguoiNhat.getVaiTro())) {
            return ThongDiep.of("khoVanHanh.khongPhaiNhanVienKho", ten);
        }
        if (kho == null || !phanQuyenNguoiDungKhoRepository.coHieuLucTaiKho(nguoiNhat.getId(), kho.getId(), Instant.now())) {
            return ThongDiep.of("khoVanHanh.khongLamViecOKho", ten, kho != null && StringUtils.hasText(kho.getTenKho())
                    ? kho.getTenKho().trim() : ThongDiep.of("khoVanHanh.khoCuaPhieu"));
        }
        return null;
    }

    /**
     * READ_COMMITTED: sau khi chờ khóa (phiếu chuyển, dòng nhặt, tồn), lần đọc phần đang giữ / phân bổ / dòng phiếu xuất
     * thấy bản vừa ghi xong (như PhieuChuyenKhoService.tao); REPEATABLE READ đọc ảnh chụp cũ từ lần đọc đầu giao dịch.
     */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public DanhSachNhatHangDto hoanTatNhatHang(Integer pickListId) {
        if (pickListId == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.maPickListTrong"));
        }

        DanhSachNhatHang pickList = danhSachNhatHangRepository.findById(pickListId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.pickListKhongTimThayId", pickListId)));

        Integer contextKhoId = SecurityContextHolder.getKhoId();
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();
        if (authUser == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nguoiDungChuaXacThucHeThong"));
        }

        boolean isAdmin = authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_tri_vien);
        if (!isAdmin && contextKhoId != null && !contextKhoId.equals(pickList.getKhoXuat().getId())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.khongCoQuyenThaoTacPickListKhoKhac"));
        }

        // Phiếu nhặt của phiếu chuyển kho: không có đơn, không tạo phiếu xuất bán, không qua đóng gói — chỉ chốt lô vào
        // PX-CK. Rẽ trước mọi bước dưới (dưới đây phiếu không có đơn hợp lệ sẽ bị đặt Đã hủy)
        if (pickList.laChuyenKho()) {
            return hoanTatPhieuNhatChuyenKho(pickList, authUser, isAdmin);
        }

        // Khóa dòng nhặt rồi phiếu nhặt và đọc lại TRƯỚC khi kiểm, rồi mới khóa tồn (chotVaChiaLo): cùng thứ tự với quét mã,
        // lưu phân bổ lô, đơn bị hủy (dòng nhặt → phiếu nhặt → tồn). Hoàn tất chạy chồng với lưu phân bổ / Hoàn tất lần hai
        // thì chờ rồi bị chặn ở kiểm tra dưới, không kẹt khóa chéo.
        List<ChiTietNhatHang> chiTiets = khoaDongVaPhieuNhat(pickList);
        kiemTraDuocHoanTat(pickList, authUser, isAdmin);

        if (chiTiets == null || chiTiets.isEmpty()) {
            throw new CommonException(ThongDiep.of("khoVanHanh.dotNhatKhongCoMatHangHoanTat"));
        }
        kiemTraNhatDu(chiTiets);

        String trangThaiCu = pickList.getTrangThai();
        List<DonBanHang> donHangs = pickList.getDonBanHangs() != null ? pickList.getDonBanHangs() : List.of();
        NguoiDung currentUser = nguoiDungRepository.findById(authUser.getId()).orElse(null);

        // 1. Chỉ đơn chưa xuất và chưa hủy (1 Chờ nhặt hàng; 2 là dữ liệu cũ trước bản đóng gói) mới được tạo phiếu xuất.
        //    Đơn bị hủy trong lúc nhặt (ví dụ sàn hủy qua đồng bộ đơn) hoặc đã xuất bằng phiếu khác thì bỏ qua,
        //    trả về danh sách để màn hình nhắc nhân viên trả hàng đã nhặt của các đơn này về kệ.
        List<DonBanHang> donHopLe = new ArrayList<>();
        List<String> donChuaTaoPhieuXuat = new ArrayList<>();   // mã đơn, trả về cho màn hình
        List<String> lyDoBoQua = new ArrayList<>();             // mã đơn kèm lý do, ghi nhật ký
        boolean conDonDaXuat = false;
        for (DonBanHang dbh : donHangs) {
            Integer tt = dbh.getTrangThai();
            if (tt != null && (tt == ITrangThaiDonBanHang.CHO_NHAT_HANG || tt == ITrangThaiDonBanHang.DANG_XUAT_KHO)) {
                donHopLe.add(dbh);
                continue;
            }
            String lyDo;
            if (tt != null && tt == ITrangThaiDonBanHang.DA_HUY) {
                lyDo = "đã hủy";
            } else if (tt != null && (tt == ITrangThaiDonBanHang.DA_XUAT_TOAN_BO
                    || tt == ITrangThaiDonBanHang.HOAN_THANH || tt == ITrangThaiDonBanHang.BI_HOAN_TRA)) {
                conDonDaXuat = true;
                lyDo = "đã xuất trước đó";
            } else {
                lyDo = "không ở trạng thái chờ xuất";
            }
            donChuaTaoPhieuXuat.add(dbh.getSoDonHang());
            lyDoBoQua.add(dbh.getSoDonHang() + " (" + lyDo + ")");
        }

        // 1b. Chốt lô: phân bổ đã lưu phải còn đủ lô; phần thiếu bù theo FIFO, thiếu tồn theo lô thì chặn để quản lý
        //     kiểm kê; rồi chia lô cho từng đơn (đơn đặt sớm nhận lô cũ trước, một đơn nhận được nhiều lô).
        Map<Integer, Map<Integer, List<PhanBoLoFifo.Lo>>> loTheoDon = donHopLe.isEmpty()
                ? Map.of() : chotVaChiaLo(pickList, chiTiets, donHopLe);

        // 2. Trạng thái phiếu nhặt: việc nhặt kết thúc ở 'da_nhat' (đóng gói / xuất kho theo dõi trên từng đơn
        //    và phiếu xuất); chỉ 'da_huy' khi mọi đơn đều đã hủy. Không còn 'da_xuat'.
        String trangThaiMoi = (!donHopLe.isEmpty() || conDonDaXuat) ? "da_nhat" : "da_huy";
        pickList.setTrangThai(trangThaiMoi);
        pickList.setNgayHoanTat(Instant.now());
        pickList = danhSachNhatHangRepository.save(pickList);

        // 3. Đơn chuyển 7 (Chờ đóng gói) kèm phiếu xuất nháp. Trạng thái 3 (Đã xuất toàn bộ) chỉ do
        //    PhieuXuatKhoService.updateTrangThaiDonBanHang đặt khi phiếu xuất đã hoàn thành,
        //    để đơn không hiện "đã xuất" và không "Giao thành công" được khi kho chưa trừ tồn.
        if (!donHopLe.isEmpty()) {
            for (DonBanHang dbh : donHopLe) {
                dbh.setTrangThai(ITrangThaiDonBanHang.CHO_DONG_GOI);
                dbh.setNgayCapNhat(Instant.now());
                // Tự động sinh Phiếu Xuất Kho nháp (chờ đóng gói) nếu đơn chưa có phiếu nháp / đã đóng gói
                boolean daCoPhieu = phieuXuatKhoRepository.existsByDonBanHangIdAndTrangThaiIn(dbh.getId(),
                        List.of(ITrangThaiPhieuXuat.NHAP, ITrangThaiPhieuXuat.CHO_XUAT));
                if (dbh.getKenhBanHang() != null && OmnichannelOrderSyncJob.isLazada(dbh.getKenhBanHang().getMaKenh())
                        && dbh.getMaDonHangKenh() != null && !dbh.getMaDonHangKenh().isBlank()
                        && kenhBanHangDongBoService != null) {
                    String lazOrderId = dbh.getMaDonHangKenh();
                    SauCommit.chay("Đồng bộ nhặt hàng xong sang Lazada (packed)",
                            () -> kenhBanHangDongBoService.dongBoTrangThaiPackedLazada(lazOrderId));
                }

                if (dbh.getKenhBanHang() != null && OmnichannelOrderSyncJob.isShopify(dbh.getKenhBanHang().getMaKenh())
                        && dbh.getMaDonHangKenh() != null && !dbh.getMaDonHangKenh().isBlank()
                        && kenhBanHangDongBoService != null) {
                    String shopifyOrderId = dbh.getMaDonHangKenh();
                    SauCommit.chay("Đồng bộ nhặt hàng xong sang Shopify (in_progress)",
                            () -> kenhBanHangDongBoService.dongBoTrangThaiDangThucHienShopify(shopifyOrderId));
                }

                if (dbh.getKenhBanHang() != null && OmnichannelOrderSyncJob.isTikTok(dbh.getKenhBanHang().getMaKenh())
                        && dbh.getMaDonHangKenh() != null && !dbh.getMaDonHangKenh().isBlank()
                        && kenhBanHangDongBoService != null) {
                    String ttOrderId = dbh.getMaDonHangKenh();
                    SauCommit.chay("Đồng bộ nhặt hàng xong sang TikTok Shop (tra cứu kiện và tracking)",
                            () -> kenhBanHangDongBoService.layShippingDocumentUrlTikTok(ttOrderId));
                }

                if (dbh.getKenhBanHang() != null && OmnichannelOrderSyncJob.isShopee(dbh.getKenhBanHang().getMaKenh())
                        && dbh.getMaDonHangKenh() != null && !dbh.getMaDonHangKenh().isBlank()
                        && kenhBanHangDongBoService != null) {
                    String shopeeOrderId = dbh.getMaDonHangKenh();
                    SauCommit.chay("Đồng bộ nhặt hàng xong sang Shopee (Người bán đang chuẩn bị hàng)",
                            () -> kenhBanHangDongBoService.dongBoTrangThaiChuanBiHangShopee(shopeeOrderId));
                }

                if (!daCoPhieu) {
                    long seq = phieuXuatKhoRepository.countBySoPhieuXuatStartingWith("PXK-") + 1;
                    String soPxk = String.format("PXK-%s-%03d",
                            LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd")), seq);

                    PhieuXuatKho pxk = PhieuXuatKho.builder()
                            .soPhieuXuat(soPxk)
                            .donBanHang(dbh)
                            .kho(pickList.getKhoXuat())
                            .loaiXuat("ban_hang")
                            .trangThai(ITrangThaiPhieuXuat.NHAP) // Nháp: chờ đóng gói (Scan-to-Pack)
                            .nguoiXuat(currentUser)
                            .ghiChu("Phiếu xuất tự động từ đợt nhặt hàng " + pickList.getMaPickList())
                            .build();
                    phieuXuatKhoRepository.save(pxk);

                    // Tạo chi tiết phiếu xuất kho cho từng sản phẩm trong đơn — chỉ phần CÒN LẠI chưa xuất
                    // (đơn 2 - dữ liệu cũ đã xuất một phần - không được xuất lại phần đã xuất)
                    if (dbh.getChiTietDonBanHangs() != null) {
                        for (ChiTietDonBanHang ctdb : dbh.getChiTietDonBanHangs()) {
                            BigDecimal soLuongDat = ctdb.getSoLuongDat() != null ? ctdb.getSoLuongDat() : BigDecimal.ONE;
                            BigDecimal daXuat = ctdb.getBienTheSanPham() != null
                                    ? chiTietPhieuXuatKhoRepository.sumSoLuongDaXuatThucTe(dbh.getId(), ctdb.getBienTheSanPham().getId())
                                    : null;
                            BigDecimal conLai = daXuat != null ? soLuongDat.subtract(daXuat) : soLuongDat;
                            if (conLai.compareTo(BigDecimal.ZERO) <= 0) {
                                continue;
                            }
                            BigDecimal giaVon = ctdb.getBienTheSanPham() != null && ctdb.getBienTheSanPham().getGiaVon() != null
                                    ? ctdb.getBienTheSanPham().getGiaVon()
                                    : (ctdb.getDonGia() != null ? ctdb.getDonGia() : BigDecimal.ZERO);

                            ChiTietPhieuXuatKho ctPxk = ChiTietPhieuXuatKho.builder()
                                    .phieuXuatKho(pxk)
                                    .bienTheSanPham(ctdb.getBienTheSanPham())
                                    .soLuongXuat(conLai)
                                    .giaVon(giaVon)
                                    .ghiChu("Xuất theo đơn " + dbh.getSoDonHang())
                                    .build();
                            chiTietPhieuXuatKhoRepository.save(ctPxk);
                        }
                    }

                    // Dòng lô lấy từ phân bổ của phiếu nhặt: phiếu xuất bán hàng không còn bước chọn lô
                    loTheoDon.getOrDefault(dbh.getId(), Map.of()).forEach((bienTheId, los) -> {
                        BienTheSanPham bt = dbh.getChiTietDonBanHangs().stream()
                                .map(ChiTietDonBanHang::getBienTheSanPham)
                                .filter(b -> b != null && bienTheId.equals(b.getId()))
                                .findFirst().orElseThrow();
                        for (PhanBoLoFifo.Lo lo : los) {
                            LoHang loHang = loHangRepository.getReferenceById(lo.loHangId());
                            chiTietPhieuXuatKhoRepository.save(ChiTietPhieuXuatKho.builder()
                                    .phieuXuatKho(pxk)
                                    .bienTheSanPham(bt)
                                    .loHang(loHang)
                                    .soLuongXuat(lo.soLuong())
                                    .giaVon(loHang.getGiaVon())
                                    .build());
                        }
                    });
                }
            }
        }

        // 4. Ghi vết kiểm toán
        String ghiChuNhatKy = "Hoàn tất đợt nhặt hàng " + pickList.getMaPickList()
                + (donHopLe.isEmpty()
                    ? ", không còn đơn nào cần xuất nên không tạo phiếu xuất"
                    : ", tự động sinh phiếu xuất kho nháp (chờ đóng gói) cho " + donHopLe.size() + " đơn")
                + (donChuaTaoPhieuXuat.isEmpty()
                    ? ""
                    : ". Không tạo phiếu xuất cho đơn: " + String.join(", ", lyDoBoQua)
                        + ". Hàng đã nhặt cho các đơn này cần trả về kệ");
        try {
            lichSuThayDoiService.create(
                    LichSuThayDoi.builder()
                            .loaiThamChieu(ITable.danh_sach_nhat_hang)
                            .idThamChieu(pickList.getId())
                            .kho(pickList.getKhoXuat())
                            .hanhDong(IHanhDong.hoan_tat_nhat_hang)
                            .giaTriCu(trangThaiCu)
                            .giaTriMoi(trangThaiMoi)
                            .nguoiThucHien(currentUser)
                            .ngayThucHien(Instant.now())
                            .ghiChu(ghiChuNhatKy)
                            .build()
            );
        } catch (Exception e) {
            log.warn("Không thể ghi log hoàn tất nhặt hàng cho Pick List {}: {}", pickList.getMaPickList(), e.getMessage());
        }

        // Thông báo "thiếu tồn theo lô" của phiếu (nếu có) coi như đã xử lý
        thongBaoXuatKhoService.phieuNhatDaHoanTat(pickList.getId());

        DanhSachNhatHangDto ketQua = getChiTietPickList(pickList.getId());
        ketQua.setDonChuaTaoPhieuXuat(donChuaTaoPhieuXuat);
        return ketQua;
    }

    /**
     * Phiếu còn mở và người đang thao tác được hoàn tất: phiếu chưa phân công thì chưa ai được nhặt nên không hoàn tất
     * được; nhân viên kho chỉ hoàn tất phiếu giao cho mình, quản lý kho / quản trị viên hoàn tất thay được (giám sát).
     */
    private static void kiemTraDuocHoanTat(DanhSachNhatHang pickList, NguoiDungAuthInfo authUser, boolean isAdmin) {
        if ("da_nhat".equals(pickList.getTrangThai())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.dotNhatDaHoanTatTruoc"));
        }
        if ("da_xuat".equals(pickList.getTrangThai())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.dotNhatDaXuatKho"));
        }
        if ("da_huy".equals(pickList.getTrangThai())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.dotNhatDaHuy"));
        }
        if (pickList.getNguoiNhat() == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.phieuNhatChuaPhanCongNguoiNhat", pickList.getMaPickList()),
                    HttpStatus.CONFLICT, null);
        }
        boolean isQuanLy = isAdmin || (authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_ly_kho));
        if (!isQuanLy && !authUser.getId().equals(pickList.getNguoiNhat().getId())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.phieuNhatDangGiaoKhongHoanTat",
                    pickList.getMaPickList(), pickList.getNguoiNhat().getHoTen()), HttpStatus.CONFLICT, null);
        }
    }

    /** Bắt buộc 100% dòng mặt hàng phải nhặt đủ số lượng yêu cầu. */
    private static void kiemTraNhatDu(List<ChiTietNhatHang> chiTiets) {
        for (ChiTietNhatHang ctn : chiTiets) {
            BigDecimal can = ctn.getSoLuongCanNhat() != null ? ctn.getSoLuongCanNhat() : BigDecimal.ZERO;
            BigDecimal da = ctn.getSoLuongDaQuet() != null ? ctn.getSoLuongDaQuet() : BigDecimal.ZERO;
            if (da.compareTo(can) < 0) {
                String sku = ctn.getBienTheSanPham() != null ? ctn.getBienTheSanPham().getMaSku() : "SKU";
                throw new CommonException(ThongDiep.of("khoVanHanh.chuaNhatDu", sku, hienThi(da), hienThi(can)));
            }
        }
    }

    /**
     * Hoàn tất nhặt của phiếu chuyển kho (đặc tả bước 9). Khóa theo thứ tự chung với Chọn lô / Hủy phiếu chuyển: phiếu
     * chuyển → dòng nhặt → phiếu nhặt → PX-CK → tồn, rồi đọc lại trạng thái mới nhất. Phiếu chuyển phải còn Đã duyệt,
     * PX-CK còn Nháp, nhặt đủ 100%; chốt lô như phiếu bán (chotLoCuaDong: phân bổ đã lưu phải còn đủ, thiếu bù FIFO,
     * thiếu tồn theo lô thì chặn) rồi ghi dòng lô vào PX-CK và cộng so_luong_da_dat (PhieuXuatKhoService.ghiLoChoBienThe)
     * — hàng chuyển kho giữ qua so_luong_da_dat tới khi xuất hoặc hủy. Không tạo phiếu xuất bán, không đổi đơn, không qua
     * đóng gói (đóng gói / niêm phong làm ngoài thực tế); kho xuất bấm Xác nhận xuất ở phiếu chuyển.
     */
    private DanhSachNhatHangDto hoanTatPhieuNhatChuyenKho(DanhSachNhatHang pickList, NguoiDungAuthInfo authUser, boolean isAdmin) {
        PhieuXuatKho px = pickList.getPhieuXuatKho();
        PhieuChuyenKho pck = px.getPhieuChuyenKho();
        entityManager.refresh(pck, LockModeType.PESSIMISTIC_WRITE);
        List<ChiTietNhatHang> chiTiets = chiTietNhatHangRepository.findByDanhSachNhatHangIdWithLockOrderByIdAsc(pickList.getId());
        entityManager.refresh(pickList, LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(px, LockModeType.PESSIMISTIC_WRITE);

        kiemTraDuocHoanTat(pickList, authUser, isAdmin);
        if (!IChuyenKho.DA_DUYET.equals(pck.getTrangThai())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.phieuChuyenKhongChoXuat", pck.getSoPhieuChuyen()), HttpStatus.CONFLICT, null);
        }
        if (!Integer.valueOf(ITrangThaiPhieuXuat.NHAP).equals(px.getTrangThai())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.phieuXuatKhongConNhap", px.getSoPhieuXuat()),
                    HttpStatus.CONFLICT, null);
        }
        if (chiTiets == null || chiTiets.isEmpty()) {
            throw new CommonException(ThongDiep.of("khoVanHanh.dotNhatKhongCoMatHangHoanTat"));
        }
        kiemTraNhatDu(chiTiets);

        // Số trên PX-CK theo biến thể = cộng các dòng gốc (chưa chọn lô): PX-CK cũ có thể tách một biến thể thành nhiều
        // dòng (3 + 2). Số cần nhặt phải đúng số đó
        Map<Integer, BigDecimal> soTrenPhieuXuat = new HashMap<>();
        for (ChiTietPhieuXuatKho ct : chiTietPhieuXuatKhoRepository.findByPhieuXuatKhoIdAndLoHangIsNull(px.getId())) {
            soTrenPhieuXuat.merge(ct.getBienTheSanPham().getId(),
                    ct.getSoLuongXuat() != null ? ct.getSoLuongXuat() : BigDecimal.ZERO, BigDecimal::add);
        }

        // Chốt lô: khóa tồn của mọi biến thể một lần (PK tăng dần), phần phiếu khác giữ không tính chính phiếu nhặt này
        Integer khoId = pickList.getKhoXuat().getId();
        List<Integer> bienTheIds = chiTiets.stream().map(ct -> ct.getBienTheSanPham().getId()).distinct().toList();
        List<TonKhoTheoLo> tonList = loDangGiuService.khoaTonTheoBienThe(khoId, bienTheIds);
        Map<Integer, TonKhoTheoLo> tonTheoLo = tonList.stream()
                .collect(Collectors.toMap(t -> t.getLoHang().getId(), t -> t, (a, b) -> a));
        Map<Integer, BigDecimal> dangGiu = loDangGiuService.dangGiuTheoLo(khoId, tonTheoLo.keySet(), pickList.getId(), null);
        Map<Integer, List<PhanBoLoNhatHang>> phanBoTheoDong = phanBoLoNhatHangRepository.findByPhieuNhatId(pickList.getId())
                .stream().collect(Collectors.groupingBy(pb -> pb.getChiTietNhatHang().getId()));

        BigDecimal tong = BigDecimal.ZERO;
        for (ChiTietNhatHang dong : chiTiets) {
            BigDecimal can = dong.getSoLuongCanNhat() != null ? dong.getSoLuongCanNhat() : BigDecimal.ZERO;
            if (can.signum() <= 0) continue;
            BienTheSanPham bt = dong.getBienTheSanPham();
            BigDecimal soPhieuXuat = soTrenPhieuXuat.get(bt.getId());
            if (soPhieuXuat == null) {
                throw new CommonException(ThongDiep.of("khoVanHanh.phieuXuatThieuDongSanPham",
                        px.getSoPhieuXuat(), bt.getMaSku(), hienThi(can), pck.getSoPhieuChuyen()), HttpStatus.CONFLICT, null);
            }
            if (soPhieuXuat.compareTo(can) != 0) {
                throw new CommonException(ThongDiep.of("khoVanHanh.soCanNhatLechPhieuXuat",
                        bt.getMaSku(), hienThi(can), px.getSoPhieuXuat(), hienThi(soPhieuXuat), pck.getSoPhieuChuyen()), HttpStatus.CONFLICT, null);
            }

            // Phân bổ có thể thừa (không xảy ra với phiếu chuyển, phòng dữ liệu lệch): chỉ lấy đủ phần cần theo FIFO
            List<PhanBoLoFifo.Lo> los = PhanBoLoFifo.layFifo(chotLoCuaDong(dong, can, tonList, tonTheoLo, dangGiu,
                    phanBoTheoDong.getOrDefault(dong.getId(), List.of()), BigDecimal.ZERO), can);
            Map<Integer, BigDecimal> dungTheoLo = new HashMap<>();
            los.forEach(lo -> dungTheoLo.merge(lo.loHangId(), lo.soLuong(), BigDecimal::add));
            catKeTheoPhanDung(dong, dungTheoLo);
            Map<Integer, TonKhoTheoLo> tonCuaMa = tonList.stream()
                    .filter(t -> bt.getId().equals(t.getLoHang().getBienTheSanPham().getId()))
                    .collect(Collectors.toMap(t -> t.getLoHang().getId(), t -> t, (a, b) -> a));
            List<PickLoHangRequest.Item> loLay = los.stream().map(lo -> {
                PickLoHangRequest.Item item = new PickLoHangRequest.Item();
                item.setLoHangId(lo.loHangId());
                item.setSoLuongXuat(lo.soLuong());
                return item;
            }).toList();
            phieuXuatKhoService.ghiLoChoBienThe(px, bt, tonCuaMa, loLay, pickList.getId());
            tong = tong.add(can);
        }

        String trangThaiCu = pickList.getTrangThai();
        pickList.setTrangThai("da_nhat");
        pickList.setNgayHoanTat(Instant.now());
        pickList = danhSachNhatHangRepository.save(pickList);

        NguoiDung currentUser = nguoiDungRepository.findById(authUser.getId()).orElse(null);
        String ghiChu = "Hoàn tất phiếu nhặt " + pickList.getMaPickList() + " của phiếu chuyển " + pck.getSoPhieuChuyen()
                + ": đã giữ lô " + hienThi(tong) + " sản phẩm cho phiếu xuất " + px.getSoPhieuXuat()
                + ". Chờ xác nhận xuất ở phiếu chuyển.";
        try {
            lichSuThayDoiService.create(LichSuThayDoi.builder()
                    .loaiThamChieu(ITable.danh_sach_nhat_hang)
                    .idThamChieu(pickList.getId())
                    .kho(pickList.getKhoXuat())
                    .hanhDong(IHanhDong.hoan_tat_nhat_hang)
                    .giaTriCu(trangThaiCu)
                    .giaTriMoi("da_nhat")
                    .nguoiThucHien(currentUser)
                    .ngayThucHien(Instant.now())
                    .ghiChu(ghiChu)
                    .build());
            // Nhật ký phiếu chuyển (cùng dạng PhieuChuyenKhoService.ghiNhatKy): trạng thái phiếu chuyển không đổi
            lichSuThayDoiService.create(LichSuThayDoi.builder()
                    .loaiThamChieu(ITable.phieu_chuyen_kho)
                    .idThamChieu(pck.getId())
                    .kho(pck.getKhoXuat())
                    .hanhDong(IHanhDong.nhat_xong_chuyen_kho)
                    .giaTriCu("trang_thai = " + pck.getTrangThai())
                    .giaTriMoi("trang_thai = " + pck.getTrangThai())
                    .nguoiThucHien(currentUser)
                    .ngayThucHien(Instant.now())
                    .ghiChu("Đã nhặt xong theo phiếu nhặt " + pickList.getMaPickList() + ", giữ lô cho phiếu xuất " + px.getSoPhieuXuat())
                    .build());
        } catch (Exception e) {
            log.warn("Không thể ghi log hoàn tất nhặt hàng cho Pick List {}: {}", pickList.getMaPickList(), e.getMessage());
        }
        thongBaoXuatKhoService.phieuNhatDaHoanTat(pickList.getId());

        return getChiTietPickList(pickList.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DanhSachNhatHang huyPhieuNhatChuyenKho(PhieuXuatKho phieuXuat, String soPhieuChuyen) {
        DanhSachNhatHang pickList = danhSachNhatHangRepository.findByPhieuXuatKho_Id(phieuXuat.getId()).orElse(null);
        if (pickList == null) {
            return null;
        }
        // Bên gọi đã khóa phiếu chuyển: khóa tiếp dòng nhặt (tuần tự với quét mã) rồi phiếu nhặt, đọc trạng thái mới nhất
        List<ChiTietNhatHang> chiTiets = chiTietNhatHangRepository.findByDanhSachNhatHangIdWithLockOrderByIdAsc(pickList.getId());
        entityManager.refresh(pickList, LockModeType.PESSIMISTIC_WRITE);
        String truoc = pickList.getTrangThai();
        if ("da_huy".equals(truoc)) {
            return pickList;
        }
        boolean dangMo = "cho_nhat".equals(truoc) || "dang_nhat".equals(truoc);

        // Đã nhặt xong: hàng cần trả về kệ = các dòng lô trên PX-CK (bên gọi nhả phần PX-CK đang giữ khi hủy PX-CK). Ghi
        // TRƯỚC khi phiếu nhặt sang Đã hủy: kệ đã nhặt đọc từ phân bổ của phiếu nhặt còn Đã nhặt (PhanBoKeService.layKeDaNhat)
        if (dangMo) khoaLoPhanBo(pickList, chiTiets);
        Map<Integer, Integer> daGhiTheoMa = dangMo ? new HashMap<>() : hoanKeTheoPhieuXuat(pickList, List.of(phieuXuat));
        // Đang nhặt: phiếu nhặt sang Đã hủy trước khi ghi lệnh — phân bổ của nó thôi giữ kệ, sổ kệ bớt đúng phần đã quét
        pickList.setTrangThai("da_huy");
        danhSachNhatHangRepository.save(pickList);
        BigDecimal tongTraKe = BigDecimal.ZERO;
        for (ChiTietNhatHang ctn : chiTiets) {
            BigDecimal daQuet = ctn.getSoLuongDaQuet() != null ? ctn.getSoLuongDaQuet() : BigDecimal.ZERO;
            if (daQuet.signum() <= 0) continue;
            tongTraKe = tongTraKe.add(daQuet);
            if (dangMo) {
                hoanKeTheoThuTu(pickList, ctn.getBienTheSanPham(), phanTheoThuTuLay(pickList, ctn), 0, soNguyen(daQuet));
                ctn.setSoLuongDaQuet(BigDecimal.ZERO);
                chiTietNhatHangRepository.save(ctn);
            } else {
                hoanKePhanConLai(pickList, ctn.getBienTheSanPham(), soNguyen(daQuet), daGhiTheoMa);
            }
        }
        // Phiếu nhặt chuyển kho đã hủy: thông báo "thiếu tồn theo lô" của phiếu không còn việc gì để làm
        thongBaoXuatKhoService.phieuNhatDaHoanTat(pickList.getId());

        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();
        try {
            lichSuThayDoiService.create(LichSuThayDoi.builder()
                    .loaiThamChieu(ITable.danh_sach_nhat_hang)
                    .idThamChieu(pickList.getId())
                    .kho(pickList.getKhoXuat())
                    .hanhDong(IHanhDong.huy_pick_list)
                    .giaTriCu(truoc)
                    .giaTriMoi("da_huy")
                    .nguoiThucHien(authUser != null ? nguoiDungRepository.findById(authUser.getId()).orElse(null) : null)
                    .ngayThucHien(Instant.now())
                    .ghiChu("Hủy theo phiếu chuyển " + soPhieuChuyen
                            + (tongTraKe.signum() > 0 ? ", " + hienThi(tongTraKe) + " sản phẩm đã nhặt cần trả về kệ" : ""))
                    .build());
        } catch (Exception e) {
            log.warn("Không thể ghi log hủy Pick List {}: {}", pickList.getMaPickList(), e.getMessage());
        }

        Integer pickListId = pickList.getId();
        String maPickList = pickList.getMaPickList();
        String thongBao = "Phiếu chuyển " + soPhieuChuyen + " đã bị hủy. "
                + (tongTraKe.signum() > 0 ? "Dừng nhặt và cất toàn bộ hàng đã lấy về kệ." : "Dừng nhặt phiếu này.");
        SauCommit.chay("Gửi WebSocket phiếu nhặt " + pickListId, () -> outboundWebSocketHandler.sendPickListEvent(pickListId,
                "PICK_LIST_CANCELLED", Map.of(
                        "pickListId", pickListId,
                        "maPickList", maPickList,
                        "lyDo", LY_DO_HOAN_KE_CHUYEN_KHO_HUY,
                        "message", thongBao)));
        return pickList;
    }

    /**
     * Quét tới {@code daQuet} sản phẩm của dòng mà phân bổ lô của dòng ít hơn: phần vượt phân bổ chỉ lấy được ở hàng đang
     * kiểm kê thì chặn, nêu đợt. Kho không có đợt / thiếu vì lý do khác thì để như cũ (Hoàn tất nhặt bù FIFO hoặc chặn).
     */
    private void kiemTraQuetNgoaiPhanBo(DanhSachNhatHang pickList, ChiTietNhatHang dong, BigDecimal daQuet) {
        if (khoaKiemKeGuard == null || pickList.getKhoXuat() == null || dong.getBienTheSanPham() == null) return;
        Map<Integer, BigDecimal> daCo = new HashMap<>();
        phanBoLoNhatHangRepository.findByChiTietId(dong.getId()).forEach(pb -> daCo.merge(pb.getLoHang().getId(),
                pb.getSoLuong() == null ? BigDecimal.ZERO : pb.getSoLuong(), BigDecimal::add));
        BigDecimal phanBo = daCo.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (daQuet.compareTo(phanBo) <= 0) return;
        Integer khoId = pickList.getKhoXuat().getId();
        Integer bienTheId = dong.getBienTheSanPham().getId();
        List<TonKhoTheoLo> tonList = tonKhoTheoLoRepository.findByKhoAndBienTheIds(khoId, List.of(bienTheId));
        List<Integer> loIds = tonList.stream().map(t -> t.getLoHang().getId()).toList();
        // Ngoài phân bổ = còn lại theo lô (đã trừ đang kiểm kê), trừ phân bổ của chính dòng: dangGiu bỏ qua phiếu này nên
        // phân bổ của dòng vẫn nằm trong "còn lại" — không trừ thì tính hai lần
        Map<Integer, BigDecimal> dangGiu = loDangGiuService.dangGiuTheoLo(khoId, loIds, pickList.getId(), null);
        BigDecimal layDuoc = phanBo.add(PhanBoLoFifo.tong(conLaiTheoFifo(tonList, bienTheId, dangGiu, daCo)));
        if (daQuet.compareTo(layDuoc) <= 0) return;
        KhoaKiemKeGuard.ThieuDoKiemKe doKiemKe = khoaKiemKeGuard.thieuDoKiemKe(khoId, loIds, layDuoc, kk -> {
            Map<Integer, BigDecimal> boKiemKe = new HashMap<>(dangGiu);
            kk.forEach((lo, sl) -> boKiemKe.computeIfPresent(lo, (k, v) -> v.subtract(sl).max(BigDecimal.ZERO)));
            return phanBo.add(PhanBoLoFifo.tong(conLaiTheoFifo(tonList, bienTheId, boKiemKe, daCo)));
        }, daQuet, "nhặt hàng", dong.getBienTheSanPham().getMaSku());
        if (doKiemKe != null) throw doKiemKe.loi();
    }

    /**
     * Lệnh trả hàng về kệ KHÔNG có lô (cảnh báo HOAN_KE_CHO_CAT, nguong_canh_bao = id phiếu nhặt, 0 = chờ cất kệ): phần
     * không biết lấy ở lô nào, hoặc chạy không có HoanKeService (unit test dựng tay). Sổ kệ không đổi, hàng không bị giữ,
     * cất xong bấm Đã cất để đóng lệnh. Lý do ở màn Hàng cần hoàn kệ đọc theo loại phiếu nhặt (lyDoHoanKe).
     */
    private void taoLenhHoanKe(DanhSachNhatHang pickList, BienTheSanPham bt, BigDecimal soLuong) {
        canhBaoRepository.save(CanhBao.builder()
                .loaiCanhBao("HOAN_KE_CHO_CAT")
                .bienTheSanPham(bt)
                .kho(pickList.getKhoXuat())
                .soLuongHienTai(soLuong)
                .nguongCanhBao(BigDecimal.valueOf(pickList.getId()))
                .trangThai(0) // 0: Chờ cất kệ
                .build());
    }

    private static int soNguyen(BigDecimal v) {
        return v == null ? 0 : v.setScale(0, java.math.RoundingMode.HALF_UP).intValue();
    }

    /** Một phần của dòng nhặt theo thứ tự lấy: lô, kệ (null = hàng chưa có kệ), số; {@code bietKe} false = phân bổ chưa chia kệ. */
    private record PhanTheoThuTu(LoHang lo, Integer viTriId, int soLuong, boolean bietKe) {
    }

    /**
     * Phân bổ hiện có của dòng nhặt theo thứ tự người nhặt lấy: lô theo FIFO, trong lô các kệ theo thứ tự chia rồi phần chưa
     * có kệ (PhanBoKeService.thuTuLay). catPhanBoTheoSoCanNhat cắt từ cuối thứ tự này (lô mới nhất; trong lô phần chưa có
     * kệ rồi kệ cuối), nên khi đơn bị hủy lúc đang nhặt, phần đã quét vượt số còn cần là phần nằm sau số còn cần.
     */
    private List<PhanTheoThuTu> phanTheoThuTuLay(DanhSachNhatHang pickList, ChiTietNhatHang dong) {
        if (pickList.getKhoXuat() == null || dong == null || dong.getId() == null) return List.of();
        List<PhanBoLoNhatHang> daLuu = phanBoLoNhatHangRepository.findByChiTietId(dong.getId());
        if (daLuu == null || daLuu.isEmpty()) return List.of();
        Map<Integer, TonKhoTheoLo> ton = tonTheoLo(pickList.getKhoXuat().getId(),
                daLuu.stream().map(pb -> pb.getLoHang().getId()).collect(Collectors.toSet()));
        List<PhanTheoThuTu> kq = new ArrayList<>();
        for (PhanBoLoNhatHang pb : sapPhanBoFifo(daLuu, ton)) {
            List<PhanBoKeService.PhanLay> theoKe = phanBoKeService != null ? phanBoKeService.thuTuLay(pb) : null;
            if (theoKe == null) {
                int sl = soNguyen(pb.getSoLuong());
                if (sl > 0) kq.add(new PhanTheoThuTu(pb.getLoHang(), null, sl, false));
            } else {
                for (PhanBoKeService.PhanLay p : theoKe) kq.add(new PhanTheoThuTu(pb.getLoHang(), p.viTriId(), p.soLuong(), true));
            }
        }
        return kq;
    }

    /**
     * Lệnh hoàn kệ cho phần [tu, den) của dòng nhặt theo thứ tự lấy ({@link #phanTheoThuTuLay}, đọc TRƯỚC khi cắt phân
     * bổ, ghi SAU khi cắt): phần nằm trong phân bổ đi qua HoanKeService (bớt sổ kệ nơi đã nhặt, giữ hàng, lệnh có lô);
     * phần vượt phân bổ (quét thêm ngoài phân bổ) không biết lô nên ghi lệnh không có lô. Giả định người nhặt lấy theo
     * đúng thứ tự lô, kệ màn nhặt đã chỉ: số đã quét chỉ lưu theo dòng, không theo lô, kệ.
     */
    private void hoanKeTheoThuTu(DanhSachNhatHang pickList, BienTheSanPham bt, List<PhanTheoThuTu> thuTu, int tu, int den) {
        if (bt == null || den <= tu) return;
        if (hoanKeService == null) {
            taoLenhHoanKe(pickList, bt, BigDecimal.valueOf(den - tu));
            return;
        }
        // [lô, biết kệ] → (số, [kệ → số])
        Map<List<Object>, Object[]> gom = new LinkedHashMap<>();
        int viTri = 0;
        int trongPhanBo = 0;
        for (PhanTheoThuTu p : thuTu == null ? List.<PhanTheoThuTu>of() : thuTu) {
            int dau = Math.max(viTri, tu);
            int cuoi = Math.min(viTri + p.soLuong(), den);
            viTri += p.soLuong();
            if (cuoi <= dau) continue;
            int sl = cuoi - dau;
            trongPhanBo += sl;
            Object[] g = gom.computeIfAbsent(List.of(p.lo().getId(), p.bietKe()),
                    k -> new Object[]{p.lo(), new int[]{0}, p.bietKe() ? new LinkedHashMap<Integer, Integer>() : null});
            ((int[]) g[1])[0] += sl;
            if (p.viTriId() != null && g[2] != null) {
                @SuppressWarnings("unchecked")
                Map<Integer, Integer> ke = (Map<Integer, Integer>) g[2];
                ke.merge(p.viTriId(), sl, Integer::sum);
            }
        }
        List<HoanKeService.PhanHoan> phan = new ArrayList<>();
        for (Object[] g : gom.values()) {
            @SuppressWarnings("unchecked")
            Map<Integer, Integer> ke = (Map<Integer, Integer>) g[2];
            phan.add(new HoanKeService.PhanHoan((LoHang) g[0], ke, ((int[]) g[1])[0]));
        }
        hoanKeService.taoLenh(pickList, bt, phan, (den - tu) - trongPhanBo);
    }

    /**
     * Lệnh hoàn kệ theo các dòng lô của phiếu xuất (đơn đã nhặt xong bị hủy; phiếu chuyển kho đã nhặt xong bị hủy): mỗi
     * dòng lấy ra phần đã nhặt ở từng kệ của phiếu nhặt như lúc xuất kho (PhanBoKeService.layKeDaNhat) rồi ghi qua
     * HoanKeService. Trả [biến thể → số đã ghi theo lô]; không có HoanKeService thì không làm gì (bên gọi ghi kiểu cũ).
     */
    private Map<Integer, Integer> hoanKeTheoPhieuXuat(DanhSachNhatHang pickList, List<PhieuXuatKho> phieu) {
        Map<Integer, Integer> kq = new HashMap<>();
        if (hoanKeService == null || phieu == null || phieu.isEmpty()) return kq;
        // Đọc hết dòng lô, khóa trước mutex + tồn mọi lô (PK tăng dần) rồi mới lấy dòng kệ phiếu nhặt: cùng thứ tự với xuất kho
        Map<PhieuXuatKho, List<ChiTietPhieuXuatKho>> dongTheoPhieu = new LinkedHashMap<>();
        Set<Integer> loIds = new TreeSet<>();
        for (PhieuXuatKho px : phieu) {
            List<ChiTietPhieuXuatKho> dong = chiTietPhieuXuatKhoRepository.findByPhieuXuatKhoIdAndLoHangIsNotNull(px.getId());
            dongTheoPhieu.put(px, dong);
            dong.forEach(ct -> {
                if (ct.getLoHang() != null && ct.getLoHang().getId() != null) loIds.add(ct.getLoHang().getId());
            });
        }
        if (pickList.getKhoXuat() != null) hoanKeService.khoaTruoc(pickList.getKhoXuat().getId(), loIds);
        Map<Integer, BienTheSanPham> bienThe = new LinkedHashMap<>();
        Map<Integer, List<HoanKeService.PhanHoan>> theoMa = new LinkedHashMap<>();
        for (Map.Entry<PhieuXuatKho, List<ChiTietPhieuXuatKho>> e : dongTheoPhieu.entrySet()) {
            PhieuXuatKho px = e.getKey();
            for (ChiTietPhieuXuatKho ct : e.getValue()) {
                int sl = soNguyen(ct.getSoLuongXuat());
                if (sl <= 0 || ct.getLoHang() == null) continue;
                BienTheSanPham bt = ct.getBienTheSanPham() != null ? ct.getBienTheSanPham() : ct.getLoHang().getBienTheSanPham();
                if (bt == null) continue;
                Map<Integer, Integer> ke = phanBoKeService != null
                        ? phanBoKeService.layKeDaNhat(px, ct.getLoHang(), ct.getSoLuongXuat()) : null;
                bienThe.putIfAbsent(bt.getId(), bt);
                theoMa.computeIfAbsent(bt.getId(), k -> new ArrayList<>()).add(new HoanKeService.PhanHoan(ct.getLoHang(), ke, sl));
            }
        }
        theoMa.forEach((btId, phan) -> kq.merge(btId, hoanKeService.taoLenh(pickList, bienThe.get(btId), phan, 0), Integer::sum));
        return kq;
    }

    /**
     * Khóa trước mutex kho + tồn các lô trong phân bổ của các dòng nhặt (HoanKeService.khoaTruoc) khi có dòng đã quét: lệnh
     * hoàn kệ của lần hủy sẽ ghi các lô này theo từng mã, khóa trước một lượt theo PK để không lệch thứ tự với quầy / xuất kho.
     */
    private void khoaLoPhanBo(DanhSachNhatHang pickList, List<ChiTietNhatHang> dong) {
        if (hoanKeService == null || pickList.getKhoXuat() == null || dong == null) return;
        boolean coQuet = dong.stream().anyMatch(ct -> ct.getSoLuongDaQuet() != null && ct.getSoLuongDaQuet().signum() > 0);
        if (!coQuet) return;
        Set<Integer> loIds = new TreeSet<>();
        for (ChiTietNhatHang ct : dong) {
            if (ct.getId() == null) continue;
            for (PhanBoLoNhatHang pb : phanBoLoNhatHangRepository.findByChiTietId(ct.getId())) {
                if (pb.getLoHang() != null && pb.getLoHang().getId() != null) loIds.add(pb.getLoHang().getId());
            }
        }
        hoanKeService.khoaTruoc(pickList.getKhoXuat().getId(), loIds);
    }

    /**
     * Phần {@code tong} của một mã phải cất lại mà {@code daGhiTheoMa} (số đã ghi theo lô từ phiếu xuất) chưa phủ: trừ dần
     * vào số đã ghi của mã (nhiều dòng cùng mã), phần còn lại ghi lệnh không có lô.
     */
    private void hoanKePhanConLai(DanhSachNhatHang pickList, BienTheSanPham bt, int tong, Map<Integer, Integer> daGhiTheoMa) {
        if (bt == null || tong <= 0) return;
        int daGhi = Math.min(tong, daGhiTheoMa.getOrDefault(bt.getId(), 0));
        if (daGhi > 0) daGhiTheoMa.merge(bt.getId(), -daGhi, Integer::sum);
        if (tong > daGhi) taoLenhHoanKe(pickList, bt, BigDecimal.valueOf(tong - daGhi));
    }

    /**
     * Phiếu xuất của đơn còn giữ hàng đã nhặt (Nháp / Chờ xuất), lấy TRƯỚC khi thu hồi. Không còn phiếu nào (phiếu đã bị hủy
     * tay, đơn quay về chờ xử lý, hàng nằm ở khu đóng gói) thì lấy phiếu bán hàng đã hủy gần nhất của đơn: các dòng lô của
     * nó là phần đã nhặt cho đơn.
     */
    private static List<PhieuXuatKho> phieuChoHoanKe(List<PhieuXuatKho> phieuCuaDon) {
        if (phieuCuaDon == null || phieuCuaDon.isEmpty()) return List.of();
        List<PhieuXuatKho> mo = phieuCuaDon.stream()
                .filter(p -> p.getTrangThai() != null && (p.getTrangThai() == ITrangThaiPhieuXuat.NHAP
                        || p.getTrangThai() == ITrangThaiPhieuXuat.CHO_XUAT))
                .toList();
        if (!mo.isEmpty()) return mo;
        return phieuCuaDon.stream()
                .filter(p -> Integer.valueOf(ITrangThaiPhieuXuat.DA_HUY).equals(p.getTrangThai())
                        && (p.getLoaiXuat() == null || "ban_hang".equals(p.getLoaiXuat())))
                .max(Comparator.comparing(PhieuXuatKho::getId))
                .map(List::of).orElse(List.of());
    }

    /** Cộng số phải cất về kệ theo mã SKU (không có mã thì ghi theo id biến thể) cho thông báo đơn bị hủy. */
    private static void congCatKe(Map<String, BigDecimal> catKeTheoMa, BienTheSanPham bt, BigDecimal soLuong) {
        if (bt == null || soLuong == null || soLuong.signum() <= 0) return;
        String ma = StringUtils.hasText(bt.getMaSku()) ? bt.getMaSku().trim() : "#" + bt.getId();
        catKeTheoMa.merge(ma, soLuong, BigDecimal::add);
    }

    /**
     * Lý do trả kệ theo loại phiếu nhặt của lệnh: phiếu chuyển kho bị hủy, hoặc đơn bán bị hủy. Hiện thẳng ở màn Hàng cần
     * hoàn kệ nên theo ngôn ngữ của request (tin WebSocket vẫn dùng hằng tiếng Việt).
     */
    static String lyDoHoanKe(DanhSachNhatHang pickList) {
        return ThongDiep.dich(pickList != null && pickList.laChuyenKho()
                ? "khoVanHanh.lyDoHoanKeChuyenKhoHuy" : "khoVanHanh.lyDoHoanKeDonHuy");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void xuLyDonBiHuyTrongPickList(DonBanHang don) {
        if (don == null || don.getId() == null) {
            return;
        }

        DanhSachNhatHang pickList = don.getDanhSachNhatHang();
        // Phiếu nhặt chuyển kho không có đơn (đơn không nối vào được); phòng dữ liệu lệch: không đụng phiếu đó
        if (pickList == null || pickList.laChuyenKho()) {
            return;
        }

        Integer pickListId = pickList.getId();
        List<ChiTietDonBanHang> chiTietDons = chiTietDonBanHangRepository.findByDonBanHangId(don.getId());
        // Áp dụng Ordered Pessimistic Locking (ORDER BY id ASC) theo Rule 8.1 chống Deadlock khi hủy đơn
        List<ChiTietNhatHang> chiTietNhats = chiTietNhatHangRepository.findByDanhSachNhatHangIdWithLockOrderByIdAsc(pickListId);
        // Rồi khóa và đọc lại phiếu nhặt (như khoaDongVaPhieuNhat): hoàn tất nhặt vừa ghi xong trong lúc chờ khóa dòng thì
        // phải đi nhánh "đã nhặt xong" (lệnh hoàn kệ theo dòng lô phiếu xuất), không theo trạng thái đọc lúc trước
        if (entityManager != null) entityManager.refresh(pickList, LockModeType.PESSIMISTIC_WRITE);
        String currentTrangThai = pickList.getTrangThai();
        log.info("[OUTBOUND-CANCEL] Xử lý đơn hàng {} bị hủy trong Pick List {} (Trạng thái: {})",
                don.getSoDonHang(), pickList.getMaPickList(), currentTrangThai);

        // Mã SKU → số sản phẩm phải cất lại kệ (đúng các lệnh hoàn kệ vừa tạo), để báo người nhặt / quản lý kho
        Map<String, BigDecimal> catKeTheoMa = new LinkedHashMap<>();

        // Trường hợp 1: Đang gom nhặt (cho_nhat hoặc dang_nhat)
        if ("cho_nhat".equals(currentTrangThai) || "dang_nhat".equals(currentTrangThai)) {
            List<Map<String, Object>> danhSachHangTraKe = new ArrayList<>();
            khoaLoPhanBo(pickList, chiTietNhats);

            for (ChiTietDonBanHang ctd : chiTietDons) {
                BienTheSanPham bt = ctd.getBienTheSanPham();
                if (bt == null) continue;

                BigDecimal slGiam = ctd.getSoLuongDat() != null ? ctd.getSoLuongDat() : BigDecimal.ZERO;
                if (slGiam.compareTo(BigDecimal.ZERO) <= 0) continue;

                for (ChiTietNhatHang ctn : chiTietNhats) {
                    if (ctn.getBienTheSanPham() != null && ctn.getBienTheSanPham().getId().equals(bt.getId())) {
                        BigDecimal canHienTai = ctn.getSoLuongCanNhat() != null ? ctn.getSoLuongCanNhat() : BigDecimal.ZERO;
                        BigDecimal canMoi = canHienTai.subtract(slGiam);
                        if (canMoi.compareTo(BigDecimal.ZERO) < 0) {
                            canMoi = BigDecimal.ZERO;
                        }
                        BigDecimal daQuet = ctn.getSoLuongDaQuet() != null ? ctn.getSoLuongDaQuet() : BigDecimal.ZERO;
                        // Phần quét thừa nằm ở đâu: đọc phân bổ theo thứ tự lấy TRƯỚC khi cắt
                        List<PhanTheoThuTu> thuTu = daQuet.compareTo(canMoi) > 0 ? phanTheoThuTuLay(pickList, ctn) : null;
                        ctn.setSoLuongCanNhat(canMoi);

                        if (daQuet.compareTo(canMoi) > 0) {
                            BigDecimal slThua = daQuet.subtract(canMoi);
                            ctn.setSoLuongDaQuet(canMoi);
                            congCatKe(catKeTheoMa, bt, slThua);

                            Map<String, Object> itemTraKe = new HashMap<>();
                            itemTraKe.put("sku", bt.getMaSku());
                            itemTraKe.put("tenSanPham", bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : bt.getMaSku());
                            itemTraKe.put("soLuong", slThua);
                            danhSachHangTraKe.add(itemTraKe);
                        }

                        chiTietNhatHangRepository.save(ctn);
                        // Số cần nhặt giảm → cắt phân bổ lô từ lô mới nhất, trả phần lô thừa cho nơi khác
                        catPhanBoTheoSoCanNhat(pickList, ctn);
                        // Lệnh hoàn kệ cho phần quét thừa (sau khi cắt: phân bổ còn lại không còn giữ phần này trên kệ)
                        if (thuTu != null) {
                            hoanKeTheoThuTu(pickList, bt, thuTu, soNguyen(canMoi), soNguyen(daQuet));
                        }

                        // Phát sự kiện giải phóng Outgoing, hoàn lại Free to Use để đẩy tồn tức thời lên kênh TMĐT (SRS 12.3 JOB-03)
                        try {
                            eventPublisher.publishEvent(new InventoryRestockedEvent(this, bt.getId(), slGiam, pickList.getKhoXuat() != null ? pickList.getKhoXuat().getId() : null));
                        } catch (Exception e) {
                            log.warn("Không thể phát sự kiện InventoryRestockedEvent cho SKU {}: {}", bt.getId(), e.getMessage());
                        }
                        break;
                    }
                }
            }

            // Kiểm tra các đơn còn lại trong Pick List
            List<DonBanHang> donCungDot = donBanHangRepository.findByDanhSachNhatHang_Id(pickListId);
            boolean conDonHoatDong = donCungDot.stream().anyMatch(d -> !d.getId().equals(don.getId()) && d.getTrangThai() != null && d.getTrangThai() != 4);

            if (!conDonHoatDong) {
                // Toàn bộ các đơn trong đợt đã bị hủy -> Hủy luôn đợt nhặt
                pickList.setTrangThai("da_huy");
                danhSachNhatHangRepository.save(pickList);

                // Tạo nhiệm vụ hoàn kệ cho toàn bộ hàng đã quét (nếu còn): phần đầu của phân bổ còn lại theo thứ tự lấy
                // (phiếu đã Đã hủy nên phân bổ thôi giữ kệ)
                for (ChiTietNhatHang ctn : chiTietNhats) {
                    BigDecimal daQuet = ctn.getSoLuongDaQuet() != null ? ctn.getSoLuongDaQuet() : BigDecimal.ZERO;
                    if (daQuet.compareTo(BigDecimal.ZERO) > 0) {
                        hoanKeTheoThuTu(pickList, ctn.getBienTheSanPham(), phanTheoThuTuLay(pickList, ctn), 0, soNguyen(daQuet));
                        congCatKe(catKeTheoMa, ctn.getBienTheSanPham(), daQuet);
                        ctn.setSoLuongDaQuet(BigDecimal.ZERO);
                        chiTietNhatHangRepository.save(ctn);
                    }
                }

                SauCommit.chay("Gửi WebSocket phiếu nhặt " + pickListId, () -> outboundWebSocketHandler.sendPickListEvent(pickListId, "PICK_LIST_CANCELLED", Map.of(
                            "pickListId", pickListId,
                            "maPickList", pickList.getMaPickList(),
                            "message", "Toàn bộ đơn hàng trong đợt nhặt " + pickList.getMaPickList() + " đã bị hủy! Vui lòng dừng nhặt và cất toàn bộ hàng đã lấy về kệ."
                    )));
            } else {
                // Vẫn còn đơn hợp lệ -> Gửi WebSocket báo Pick UI cập nhật
                SauCommit.chay("Gửi WebSocket phiếu nhặt " + pickListId, () -> outboundWebSocketHandler.sendPickListEvent(pickListId, "ORDER_CANCELLED_IN_PICK_LIST", Map.of(
                            "pickListId", pickListId,
                            "maPickList", pickList.getMaPickList(),
                            "soDonHangBiHuy", don.getSoDonHang(),
                            "hangCanTraKe", danhSachHangTraKe,
                            "message", "Đơn hàng " + don.getSoDonHang() + " đã bị hủy! Số lượng cần nhặt đã tự động giảm. Vui lòng chuyển hàng thừa (nếu có) vào khay Put-back trên xe đẩy."
                    )));
            }
            // WebSocket chỉ tới người đang mở đúng phiếu: báo thêm qua chuông (gửi sau commit)
            thongBaoXuatKhoService.donHuyTrongPhieuNhat(pickList, don, GiaiDoanHuy.DANG_NHAT, catKeTheoMa, !conDonHoatDong);
        }
        // Trường hợp 2: Đã hoàn tất nhặt (da_nhat), đã có PXK nháp tại bàn đóng gói
        else if ("da_nhat".equals(currentTrangThai)) {
            // Phiếu xuất còn giữ hàng đã nhặt của đơn (lô nào, từ phiếu nhặt nào): đọc trước khi thu hồi
            List<PhieuXuatKho> phieuCoHang = phieuChoHoanKe(phieuXuatKhoRepository.findByDonBanHangId(don.getId()));
            // Thu hồi phiếu xuất kho nháp của đơn hàng này → 4 (Đã hủy)
            phieuXuatKhoService.huyPhieuXuatNhapTheoDon(don.getId(), "Tự động hủy do đơn " + don.getSoDonHang() + " bị hủy");
            // Hàng đã nhặt về bàn đóng gói rời sổ kệ nơi đã nhặt, được giữ tới khi cất lại (lệnh có lô theo dòng lô của phiếu)
            Map<Integer, Integer> daGhiTheoMa = hoanKeTheoPhieuXuat(pickList, phieuCoHang);

            // Sinh lệnh cất hàng về kệ (Put-away Task) cho toàn bộ sản phẩm của đơn đã nhặt về bàn đóng gói
            for (ChiTietDonBanHang ctd : chiTietDons) {
                if (ctd.getBienTheSanPham() != null && ctd.getSoLuongDat() != null && ctd.getSoLuongDat().compareTo(BigDecimal.ZERO) > 0) {
                    // Phần phiếu xuất không có dòng lô: lệnh không có lô như cũ
                    hoanKePhanConLai(pickList, ctd.getBienTheSanPham(), soNguyen(ctd.getSoLuongDat()), daGhiTheoMa);
                    congCatKe(catKeTheoMa, ctd.getBienTheSanPham(), ctd.getSoLuongDat());

                    // Phát sự kiện giải phóng Outgoing, hoàn lại Free to Use để đẩy tồn tức thời lên kênh TMĐT (SRS 12.3 JOB-03)
                    try {
                        eventPublisher.publishEvent(new InventoryRestockedEvent(this, ctd.getBienTheSanPham().getId(), ctd.getSoLuongDat(), pickList.getKhoXuat() != null ? pickList.getKhoXuat().getId() : null));
                    } catch (Exception e) {
                        log.warn("Không thể phát sự kiện InventoryRestockedEvent cho SKU {}: {}", ctd.getBienTheSanPham().getId(), e.getMessage());
                    }
                }
            }

            // Kiểm tra các đơn còn lại trong Pick List
            List<DonBanHang> donCungDot = donBanHangRepository.findByDanhSachNhatHang_Id(pickListId);
            boolean conDonHoatDong = donCungDot.stream().anyMatch(d -> !d.getId().equals(don.getId()) && d.getTrangThai() != null && d.getTrangThai() != 4);

            if (!conDonHoatDong) {
                pickList.setTrangThai("da_huy");
                danhSachNhatHangRepository.save(pickList);
                SauCommit.chay("Gửi WebSocket phiếu nhặt " + pickListId, () -> outboundWebSocketHandler.sendPickListEvent(pickListId, "PICK_LIST_CANCELLED", Map.of(
                            "pickListId", pickListId,
                            "maPickList", pickList.getMaPickList(),
                            "message", "Toàn bộ đơn hàng trong đợt đã bị hủy! Toàn bộ phiếu xuất đã bị thu hồi. Đã sinh lệnh cất toàn bộ hàng về kệ."
                    )));
            } else {
                SauCommit.chay("Gửi WebSocket phiếu nhặt " + pickListId, () -> outboundWebSocketHandler.sendPickListEvent(pickListId, "ORDER_CANCELLED_IN_PACKING", Map.of(
                            "pickListId", pickListId,
                            "maPickList", pickList.getMaPickList(),
                            "soDonHangBiHuy", don.getSoDonHang(),
                            "message", "Đơn hàng " + don.getSoDonHang() + " đã bị hủy! Phiếu xuất nháp đã bị thu hồi. Vui lòng chuyển hàng của đơn vào Thùng gom hàng hoàn kệ (Return-to-stock)."
                    )));
            }
            thongBaoXuatKhoService.donHuyTrongPhieuNhat(pickList, don, GiaiDoanHuy.CHO_DONG_GOI, catKeTheoMa, !conDonHoatDong);
        }
    }

    /** Nhãn trạng thái đơn hiển thị trong phiếu nhặt (theo ITrangThaiDonBanHang). */
    private static String tenTrangThaiDon(Integer trangThai) {
        if (trangThai == null) return "Không xác định";
        return switch (trangThai) {
            case ITrangThaiDonBanHang.CHO_NHAT_HANG -> "Chờ nhặt hàng";
            case ITrangThaiDonBanHang.CHO_DONG_GOI -> "Chờ đóng gói";
            case ITrangThaiDonBanHang.DA_DONG_GOI -> "Chờ xuất kho";
            case ITrangThaiDonBanHang.DANG_XUAT_KHO -> "Đã xuất một phần";
            case ITrangThaiDonBanHang.DA_XUAT_TOAN_BO -> "Đã xuất kho";
            case ITrangThaiDonBanHang.HOAN_THANH -> "Hoàn thành";
            case ITrangThaiDonBanHang.BI_HOAN_TRA -> "Bị hoàn trả";
            case ITrangThaiDonBanHang.DA_HUY -> "Đã hủy";
            default -> "Đang xử lý";
        };
    }

    @Override
    @Transactional(readOnly = true)
    public List<HangCanHoanKeDto> getDanhSachHangCanHoanKe(Integer khoId) {
        Integer contextKhoId = SecurityContextHolder.getKhoId();
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();
        if (authUser == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nguoiDungChuaXacThuc"));
        }
        boolean isAdmin = authUser.getVaiTro() != null && authUser.getVaiTro().contains(IRoleType.quan_tri_vien);
        if (isAdmin && khoId != null) {
            contextKhoId = khoId;
        }
        if (contextKhoId == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.chonNguCanhKho"));
        }

        List<CanhBao> list = canhBaoRepository.findByKhoIdAndLoaiCanhBaoAndTrangThai(contextKhoId, "HOAN_KE_CHO_CAT", 0);
        Map<String, List<String>> keDangChua = keDangChuaCuaLenh(contextKhoId, list);
        // Lệnh có lô: phần lệch "Xác nhận đã cất" nhả được (cùng cách xacNhanHoanKe tính), để màn chỉ hiện lệnh có phần lệch
        // và ghi đúng số đó mà không phải ghép với bảng hàng chưa có kệ tải riêng
        Map<Integer, Integer> phanLech = hoanKeService == null ? Map.of() : hoanKeService.phanLech(contextKhoId,
                list.stream().filter(cb -> cb.getLoHang() != null).map(cb -> cb.getLoHang().getId()).collect(Collectors.toSet()));
        Map<Integer, String> soPhieuNhap = soPhieuNhapCuaLenh(list);
        return list.stream().map(cb -> {
            BienTheSanPham bt = cb.getBienTheSanPham();
            String tenSp = bt != null && bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : (bt != null ? bt.getMaSku() : "N/A");
            String tenMau = bt != null && bt.getMauSac() != null ? bt.getMauSac().getTenMau() : "";
            String tenSize = bt != null && bt.getSize() != null ? bt.getSize().getTenSize() : "";

            // nguong_canh_bao dương: id phiếu nhặt; âm: lệnh giữ hàng khách trả (−id phiếu nhập), không có phiếu nhặt
            Integer refPickListId = cb.getNguongCanhBao() != null ? cb.getNguongCanhBao().intValue() : null;
            boolean khachTra = refPickListId != null && refPickListId < 0;
            DanhSachNhatHang phieuNhat = refPickListId != null && refPickListId > 0
                    ? danhSachNhatHangRepository.findById(refPickListId).orElse(null) : null;
            String maPickList = phieuNhat != null ? phieuNhat.getMaPickList() : null;

            String phanLoai = (tenMau + " " + tenSize).trim();
            String maNhiemVu = "PA-" + cb.getId();
            // Kệ gợi ý cất về: kệ chính của lô khi kệ đó thuộc kho của lệnh (lệnh không có lô thì không biết)
            LoHang lo = cb.getLoHang();
            ViTriKho keCuaLo = lo != null ? lo.getViTriKho() : null;
            boolean keCungKho = keCuaLo != null && keCuaLo.getKho() != null && cb.getKho() != null
                    && cb.getKho().getId().equals(keCuaLo.getKho().getId());

            return HangCanHoanKeDto.builder()
                    .id(cb.getId())
                    .maNhiemVu(maNhiemVu)
                    .maPickList(maPickList)
                    .phieuNhatId(phieuNhat != null ? phieuNhat.getId() : null)
                    .bienTheSanPhamId(bt != null ? bt.getId() : null)
                    .maSku(bt != null ? bt.getMaSku() : null)
                    .tenSanPham(tenSp)
                    .phanLoai(phanLoai)
                    .viTriKe(keCungKho ? keCuaLo.getMaViTri() : null)
                    .loHangId(lo != null ? lo.getId() : null)
                    .maLo(lo != null ? lo.getMaLo() : null)
                    .keDangChua(keDangChua.getOrDefault(khoaKeDangChua(cb), List.of()))
                    .soLuong(cb.getSoLuongHienTai() != null ? cb.getSoLuongHienTai() : BigDecimal.ZERO)
                    .soLuongLech(lo != null ? phanLech.getOrDefault(cb.getId(), 0) : null)
                    .phieuNhapId(khachTra ? -refPickListId : null)
                    .soPhieuNhap(khachTra ? soPhieuNhap.get(-refPickListId) : null)
                    .loaiNguon("HOAN_KE_KHO")
                    .thoiGianHuy(cb.getNgayCanhBao())
                    .trangThai("CHO_CAT_KE")
                    .lyDo(khachTra ? ThongDiep.dich("khoVanHanh.lyDoHoanKeKhachTra") : lyDoHoanKe(phieuNhat))
                    .build();
        }).collect(Collectors.toList());
    }

    /** Số phiếu nhập khách trả của các lệnh giữ hàng khách trả (nguong_canh_bao = −id phiếu nhập), theo id phiếu nhập. */
    private Map<Integer, String> soPhieuNhapCuaLenh(List<CanhBao> lenh) {
        if (phieuNhapKhoRepository == null) return Map.of();
        List<Integer> ids = lenh.stream()
                .filter(cb -> cb.getNguongCanhBao() != null && cb.getNguongCanhBao().signum() < 0)
                .map(cb -> -cb.getNguongCanhBao().intValue()).distinct().toList();
        if (ids.isEmpty()) return Map.of();
        Map<Integer, String> kq = new HashMap<>();
        phieuNhapKhoRepository.findAllById(ids).forEach(pn -> kq.put(pn.getId(), pn.getSoPhieuNhap()));
        return kq;
    }

    /** Khóa tra kệ đang chứa của một lệnh hoàn kệ: lệnh có lô theo lô ("L"+id), lệnh cũ theo mã hàng ("B"+id). */
    private static String khoaKeDangChua(CanhBao cb) {
        if (cb.getLoHang() != null) return "L" + cb.getLoHang().getId();
        return cb.getBienTheSanPham() != null ? "B" + cb.getBienTheSanPham().getId() : "";
    }

    /**
     * Kệ ở kho đang chứa hàng của các lệnh hoàn kệ, kệ chứa nhiều trước (hai truy vấn cho cả danh sách): lệnh có lô theo
     * lô, lệnh cũ chỉ ghi mã hàng theo mã hàng — sổ kệ cũ chưa bớt hàng đã nhặt, nên hàng vẫn ghi ở các kệ này và người
     * kho cất về đó. Khóa như {@link #khoaKeDangChua}.
     */
    private Map<String, List<String>> keDangChuaCuaLenh(Integer khoId, List<CanhBao> lenh) {
        if (tonKhoViTriRepository == null || lenh.isEmpty()) return Map.of();
        Set<Integer> loIds = new HashSet<>();
        Set<Integer> bienTheIds = new HashSet<>();
        for (CanhBao cb : lenh) {
            if (cb.getLoHang() != null) loIds.add(cb.getLoHang().getId());
            else if (cb.getBienTheSanPham() != null) bienTheIds.add(cb.getBienTheSanPham().getId());
        }
        // Khóa lệnh → (mã kệ → số đang chứa), giữ thứ tự mã kệ của truy vấn để kệ bằng số đứng theo mã
        Map<String, Map<String, Integer>> gom = new HashMap<>();
        if (!loIds.isEmpty()) {
            for (Object[] r : tonKhoViTriRepository.keCuaLoTheoKho(khoId, loIds)) {
                gom.computeIfAbsent("L" + r[0], k -> new LinkedHashMap<>())
                        .merge((String) r[2], ((Number) r[3]).intValue(), Integer::sum);
            }
        }
        if (!bienTheIds.isEmpty()) {
            for (Object[] r : tonKhoViTriRepository.keCuaBienTheTheoKho(khoId, bienTheIds)) {
                gom.computeIfAbsent("B" + r[0], k -> new LinkedHashMap<>())
                        .merge((String) r[1], ((Number) r[2]).intValue(), Integer::sum);
            }
        }
        Map<String, List<String>> kq = new HashMap<>();
        gom.forEach((khoa, ke) -> kq.put(khoa, ke.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .toList()));
        return kq;
    }

    /**
     * READ COMMITTED như nhập kho, Xếp kệ: phần lệch tính trên sổ kệ mới nhất sau khi khóa dòng tồn lô (REPEATABLE READ
     * đọc ảnh chụp lúc mở giao dịch, lần hủy đơn cùng lô vừa ghi xong thì thành lệch giả, nhả nhầm hàng đang giữ), và khóa
     * dòng lệnh không kèm khóa khoảng chỉ mục.
     */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void xacNhanHoanKe(Integer canhBaoId) {
        if (canhBaoId == null) {
            throw new CommonException(ThongDiep.of("khoVanHanh.maNhiemVuHoanKeTrong"));
        }
        CanhBao cb = canhBaoRepository.findById(canhBaoId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("khoVanHanh.nhiemVuHoanKeKhongTimThayId", canhBaoId)));

        if (!"HOAN_KE_CHO_CAT".equals(cb.getLoaiCanhBao())) {
            throw new CommonException(ThongDiep.of("khoVanHanh.khongPhaiNhiemVuHoanKe"));
        }
        // Chỉ người đang làm việc ở kho của lệnh (quản trị viên mọi kho)
        KhoDangChon.kiemTra(cb.getKho(), "Nhiệm vụ hoàn kệ");
        // Lệnh có lô: hàng đã ra khỏi sổ kệ và đang được giữ, cất về kệ = Xếp kệ ở màn Hàng chưa có kệ (cộng đúng kệ chọn,
        // nhả phần giữ, đóng lệnh). Đóng tay ở đây chỉ được phần lệch — lô không còn đủ hàng chưa có kệ cho các lệnh chờ —
        // còn lại từ chối, không thì hàng mất khỏi sổ kệ
        if (cb.getLoHang() != null) {
            if (hoanKeService == null) {
                throw new CommonException(ThongDiep.of("khoVanHanh.lenhHoanKeCatBangXepKe",
                        cb.getLoHang().getMaLo()), HttpStatus.CONFLICT, null);
            }
            NguoiDungAuthInfo nguoi = SecurityContextHolder.getUser();
            int nha = hoanKeService.dongPhanLech(cb, nguoi != null ? nguoi.getId() : null);
            if (nha > 0 && cb.getBienTheSanPham() != null) {
                eventPublisher.publishEvent(new InventoryRestockedEvent(this, cb.getBienTheSanPham().getId(),
                        BigDecimal.valueOf(nha), cb.getKho().getId()));
            }
            return;
        }
        if (khoaKiemKeGuard != null && cb.getKho() != null && cb.getBienTheSanPham() != null) {
            // Lệnh chỉ ghi mã hàng (không biết lô / kệ sẽ cất): giữ ở Chờ cất kệ khi kiểm toàn kho, hoặc mã có phần đang kiểm
            // (lô ở kệ đang khóa / danh mục đang kiểm) — cùng cách xét với lúc Bắt đầu đợt, không cất nhầm vào kệ đang đếm
            khoaKiemKeGuard.giuKho(cb.getKho().getId());
            khoaKiemKeGuard.kiemTraNhapKho(cb.getKho().getId(), List.of(), "hoàn kệ");
            List<Integer> loCuaMa = tonKhoTheoLoRepository.findByKhoAndBienTheIds(cb.getKho().getId(),
                    List.of(cb.getBienTheSanPham().getId())).stream().map(t -> t.getLoHang().getId()).toList();
            KhoaKiemKeGuard.ThieuDoKiemKe dangKiem = khoaKiemKeGuard.maCoPhanDangKiemKe(cb.getKho().getId(), loCuaMa,
                    "hoàn kệ", cb.getBienTheSanPham().getMaSku());
            if (dangKiem != null) throw dangKiem.loi();
        }

        // Đóng lệnh bằng một câu UPDATE có điều kiện "còn chờ": hai lần bấm (hoặc hai người cùng lúc) chỉ một lần đổi được,
        // nên sự kiện cộng tồn của kho chỉ phát một lần (save() không ghi được trang_thai, xem CanhBaoRepository)
        NguoiDungAuthInfo authUser = SecurityContextHolder.getUser();
        if (canhBaoRepository.danhDauDaCatKe(cb.getId(), Instant.now(), authUser != null ? authUser.getId() : null) == 0) {
            throw new CommonException(ThongDiep.of("khoVanHanh.nhiemVuHoanKeDaXacNhan"), HttpStatus.CONFLICT, null);
        }

        if (cb.getBienTheSanPham() != null) {
            try {
                eventPublisher.publishEvent(new InventoryRestockedEvent(this, cb.getBienTheSanPham().getId(), cb.getSoLuongHienTai(), cb.getKho() != null ? cb.getKho().getId() : null));
            } catch (Exception e) {
                log.warn("Không thể phát sự kiện InventoryRestockedEvent khi xác nhận hoàn kệ: {}", e.getMessage());
            }
        }
    }
}

