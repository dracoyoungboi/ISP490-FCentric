package com.dev.backend.services.impl.entities;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.variables.IHanhDong;
import com.dev.backend.constant.variables.IRoleType;
import com.dev.backend.dto.request.ChiTietYeuCauMuaHangCreating;
import com.dev.backend.dto.request.YeuCauMuaHangCreating;
import com.dev.backend.dto.response.ResponseData;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.dto.response.entities.PhanQuyenNguoiDungKhoDto;
import com.dev.backend.dto.response.entities.YeuCauMuaHangDto;
import com.dev.backend.entities.*;
import com.dev.backend.constant.variables.INguonNhatKy;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.exception.customize.YeuCauKhongConKipException;
import com.dev.backend.mapper.YeuCauMuaHangMapper;
import com.dev.backend.repository.LichSuThayDoiRepository;
import com.dev.backend.repository.YeuCauMuaHangRepository;
import com.dev.backend.services.impl.BaseServiceImpl;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.i18n.TuChoiTruyCapException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class YeuCauMuaHangService extends BaseServiceImpl<YeuCauMuaHang, Integer> {

    // Trạng thái yêu cầu nhập hàng (khớp comment cột trang_thai của entity)
    public static final int TRANG_THAI_CHO_DUYET = 1;
    public static final int TRANG_THAI_DA_DUYET = 2;
    public static final int TRANG_THAI_DA_GUI_BAO_GIA = 3;
    public static final int TRANG_THAI_TU_CHOI = 4;
    /** Đã chấp nhận báo giá của một nhà cung cấp (DonMuaHangService.xetBaoGia); FE gọi "Đã chuyển thành đơn mua hàng". */
    public static final int TRANG_THAI_DA_CHON_NCC = 5;

    /** loai_tham_chieu của yêu cầu nhập hàng trong bảng lich_su_thay_doi. */
    public static final String LOAI_THAM_CHIEU = "yeu_cau_mua_hang";
    private static final int LY_DO_TU_CHOI_MAX = 500;
    /** Tạo yêu cầu: ghi chú tối đa, số dòng tối đa, số lượng tối đa mỗi dòng (khớp màn Tạo yêu cầu nhập hàng). */
    static final int GHI_CHU_MAX = 500;
    static final int SO_DONG_MAX = 1000;
    static final int SO_LUONG_MAX = 99999;
    private static final ZoneId MUI_GIO_VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter MA_NGAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    /** Ngày trong câu báo và lý do (dd/MM/yyyy). */
    private static final DateTimeFormatter NGAY_VN = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private KhoService khoService;
    @Autowired
    private NguoiDungService nguoiDungService;
    @Autowired
    private BienTheSanPhamService bienTheSanPhamService;
    @Autowired
    private ChiTietYeuCauMuaHangService chiTietYeuCauMuaHangService;


    @Autowired
    private YeuCauMuaHangMapper yeuCauMuaHangMapper;
    @Autowired
    private LichSuThayDoiService lichSuThayDoiService;
    @Autowired
    private LichSuThayDoiRepository lichSuThayDoiRepository;
    @Autowired(required = false)
    private ThongBaoMuaHangService thongBaoMuaHangService;
    /** Hạn báo giá của các đơn kèm yêu cầu; null khi unit test dựng tay (không điền hạn). */
    @Autowired(required = false)
    private HanBaoGia hanBaoGia;

    public YeuCauMuaHangService(YeuCauMuaHangRepository repository) {
        super(repository);
    }

    @Override
    protected EntityManager getEntityManager() {
        return this.entityManager;
    }

    // nhân viên kho yêu cầu nhập hàng
    @Transactional
    public ResponseEntity<ResponseData<YeuCauMuaHangDto>> create(YeuCauMuaHangCreating creating) {
        // kiểm tra xem NVK có quyền hạn kho này ko
        if (creating.getKhoNhapId() == null) throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmChonKhoNhan"));
        Kho khoNhap = khoService.getOne(creating.getKhoNhapId()).orElseThrow(
                () -> new CommonException(ThongDiep.of("sanPhamMuaHang.khoKhongTimThay", creating.getKhoNhapId()))
        );
        KhoService.kiemTraKhoNhapNcc(khoNhap);

        // lấy người dùng đang đăng nhập
        NguoiDungAuthInfo authInfo = SecurityContextHolder.getUser();
        if (authInfo == null) throw new CommonException(ThongDiep.of("sanPhamMuaHang.phaiDangNhapGoSai"));

        // lấy người dùng đang đăng nhập trong DB
        // người dùng đăng nhập thì để lại ID cho mình và mình lấy ID check trong DB
        NguoiDung nguoiTao = nguoiDungService.getOne(authInfo.getId()).orElseThrow(
                () -> new CommonException(ThongDiep.of("sanPhamMuaHang.nguoiDungKhongTonTaiHeThong", authInfo.getId()))
        );

        // phải có ít nhất 1 mặt hàng, số lượng > 0 (không để phiếu rỗng / số âm in ra)
        if (creating.getChiTietYeuCauMuaHangs() == null || creating.getChiTietYeuCauMuaHangs().isEmpty()) {
            throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmItNhatMotSanPham"));
        }
        kiemTraDongHang(creating.getChiTietYeuCauMuaHangs());
        kiemTraNgayGiao(creating.getNgayGiaoDuKien(), Instant.now(), soNgayBaoGia());
        String ghiChu = chuanHoaGhiChu(creating.getGhiChu());
        if (ghiChu != null && ghiChu.length() > GHI_CHU_MAX) {
            throw new CommonException(ThongDiep.of("sanPhamMuaHang.ghiChuToiDa", GHI_CHU_MAX));
        }

        // Kiểm mọi mã trước khi lưu: còn tồn tại và còn kinh doanh
        List<BienTheSanPham> bienThes = new ArrayList<>();
        for (ChiTietYeuCauMuaHangCreating item : creating.getChiTietYeuCauMuaHangs()) {
            BienTheSanPham bienThe = bienTheSanPhamService.getOne(item.getBienTheSanPhamId()).orElseThrow(
                    () -> new CommonException(ThongDiep.of("sanPhamMuaHang.bienTheKhongTimThay", item.getBienTheSanPhamId()))
            );
            kiemTraConKinhDoanh(bienThe);
            bienThes.add(bienThe);
        }

        Instant now = Instant.now();

        //tạo phiếu yêu cầu nhập hàng( build ra entities)
        YeuCauMuaHang yeuCauMuaHang = YeuCauMuaHang.builder()
                .khoNhap(khoNhap)
                .ngayGiaoDuKien(creating.getNgayGiaoDuKien())
                .ghiChu(ghiChu)
                .nguoiTao(nguoiTao)
                .trangThai(TRANG_THAI_CHO_DUYET)
                .ngayTao(now)
                .build();

        //lưu vào DB
        yeuCauMuaHang = create(yeuCauMuaHang);

        // Sinh mã phiếu cố định ngay khi tạo (cần id nên làm sau khi lưu).
        // Mã này dùng suốt vòng đời, kể cả khi đã gửi yêu cầu báo giá.
        yeuCauMuaHang.setSoYeuCauMuaHang(taoMaYeuCau(yeuCauMuaHang.getId(), now));
        yeuCauMuaHang = create(yeuCauMuaHang);

        //khởi tạo danh sách chi tiết YCMH
        List<ChiTietYeuCauMuaHang> chiTietYeuCauMuaHangs = new ArrayList<>();

        //duyệt qua danh sách mặt hàng (biến thể đã kiểm ở trên, cùng thứ tự)
        for (int i = 0; i < bienThes.size(); i++) {
            //tạo chi tiết yêu cầu mua hàng của biến thể, liên kết nó với phiếu tổng (yeuCauMuaHang)
            ChiTietYeuCauMuaHang chiTietYeuCauMuaHang = ChiTietYeuCauMuaHang.builder()
                    .yeuCauMuaHang(yeuCauMuaHang)
                    .bienTheSanPham(bienThes.get(i))
                    .soLuongDat(creating.getChiTietYeuCauMuaHangs().get(i).getSoLuongDat())
                    .build();
            //thêm vào danh sách
            chiTietYeuCauMuaHangs.add(chiTietYeuCauMuaHang);
        }
        //lưu hàng loạt danh sách chi tiết xuống DB
        yeuCauMuaHang.setChiTietYeuCauMuaHangs(chiTietYeuCauMuaHangService.create(chiTietYeuCauMuaHangs));
        // Báo quản lý kho nhập có yêu cầu chờ duyệt (gửi sau commit)
        if (thongBaoMuaHangService != null) thongBaoMuaHangService.yeuCauChoDuyet(yeuCauMuaHang, nguoiTao, chiTietYeuCauMuaHangs.size());
        // Nhân viên bán hàng cũng tạo được yêu cầu: không trả giá vốn của mã hàng (cùng luật API xem yêu cầu)
        YeuCauMuaHangDto dto = yeuCauMuaHangMapper.toDto(yeuCauMuaHang);
        DonMuaHangService.locDonMuaTheoPhamVi(dto, authInfo);
        return ResponseEntity.ok(
                ResponseData.<YeuCauMuaHangDto>builder()
                        .status(HttpStatus.OK.value())
                        .message("Success")
                        .data(dto)
                        .build()
        );
    }

    // ── Mã phiếu ───────────────────────────────────────────────────────────

    /**
     * Mã yêu cầu nhập hàng: "PR" + ngày tạo (yyyyMMdd, giờ VN) + id (≥ 4 chữ số),
     * vd. PR202610080012. Dựa trên id nên luôn duy nhất (cột có UNIQUE).
     */
    public static String taoMaYeuCau(Integer id, Instant ngayTao) {
        Instant moc = ngayTao != null ? ngayTao : Instant.now();
        return "PR" + MA_NGAY.format(moc.atZone(MUI_GIO_VN)) + String.format("%04d", id);
    }

    /** Bổ sung mã cho yêu cầu cũ chưa có mã (tạo trước khi có quy tắc sinh mã). */
    public void damBaoCoMa(YeuCauMuaHang yeuCauMuaHang) {
        if (yeuCauMuaHang.getSoYeuCauMuaHang() == null || yeuCauMuaHang.getSoYeuCauMuaHang().isBlank()) {
            yeuCauMuaHang.setSoYeuCauMuaHang(taoMaYeuCau(yeuCauMuaHang.getId(), yeuCauMuaHang.getNgayTao()));
        }
    }

    private static String chuanHoaGhiChu(String ghiChu) {
        if (ghiChu == null || ghiChu.isBlank()) return null;
        return ghiChu.trim();
    }

    /**
     * Các dòng hàng: tối đa SO_DONG_MAX dòng, mỗi mã một dòng, số lượng là số nguyên từ 1 tới SO_LUONG_MAX.
     * Mã đang nằm trong yêu cầu khác chưa xong không chặn (màn tạo chỉ cảnh báo).
     */
    static void kiemTraDongHang(List<ChiTietYeuCauMuaHangCreating> dongs) {
        if (dongs.size() > SO_DONG_MAX) {
            throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmToiDaDong", soVN(SO_DONG_MAX)));
        }
        Map<Integer, Integer> dongDauCua = new HashMap<>();
        for (int i = 0; i < dongs.size(); i++) {
            ChiTietYeuCauMuaHangCreating item = dongs.get(i);
            if (item == null || item.getBienTheSanPhamId() == null) {
                throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmDongChuaChonSanPham"));
            }
            BigDecimal soLuong = item.getSoLuongDat();
            if (soLuong == null || soLuong.compareTo(BigDecimal.ZERO) <= 0) {
                throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmSoLuongLonHon0"));
            }
            if (soLuong.stripTrailingZeros().scale() > 0) {
                throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmSoLuongSoNguyen"));
            }
            if (soLuong.compareTo(BigDecimal.valueOf(SO_LUONG_MAX)) > 0) {
                throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmSoLuongDongToiDa", soVN(SO_LUONG_MAX)));
            }
            Integer dongDau = dongDauCua.putIfAbsent(item.getBienTheSanPhamId(), i + 1);
            if (dongDau != null) {
                throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmTrungMaDong", (i + 1), dongDau));
            }
        }
    }

    /** Số nguyên kiểu Việt Nam: 1000 → "1.000". */
    private static String soVN(long n) {
        return String.valueOf(n).replaceAll("\\B(?=(\\d{3})+(?!\\d))", ".");
    }

    /**
     * Hạn giao bắt buộc và phải sau hạn báo giá nếu gửi yêu cầu báo giá ngay hôm nay (giờ Việt Nam): từ hôm nay +
     * {@code soNgayBaoGia} + 1 trở đi. Hạn sớm hơn thì nhà cung cấp chưa kịp báo giá đã tới hạn giao.
     */
    static void kiemTraNgayGiao(Instant ngayGiao, Instant bayGio, int soNgayBaoGia) {
        if (ngayGiao == null) throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmChonNgayGiao"));
        if (HanBaoGia.khongConKip(ngayGiao, bayGio, soNgayBaoGia)) {
            throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmHanGiaoSauHanBaoGia",
                    NGAY_VN.format(HanBaoGia.hanKhiGui(bayGio, soNgayBaoGia)),
                    NGAY_VN.format(HanBaoGia.hanGiaoSomNhat(bayGio, soNgayBaoGia))));
        }
    }

    /** Số ngày hạn báo giá đang cấu hình; unit test dựng tay (không có HanBaoGia) coi là 0. */
    int soNgayBaoGia() {
        return hanBaoGia == null ? 0 : hanBaoGia.soNgay();
    }

    /** Câu lý do tự từ chối lưu vào lịch sử (dữ liệu, giữ tiếng Việt; giao diện dựng lại câu theo ngôn ngữ). */
    static String lyDoKhongConKip(Instant hanGiao) {
        // i18n-giu-nguyen: ghi vào lich_su_thay_doi, giao diện dựng câu dịch từ tuChoiTuDong + ngayGiaoDuKien
        return "Không còn kịp hạn giao hết ngày " + NGAY_VN.format(HanBaoGia.ngayVn(hanGiao)) + " (hệ thống tự từ chối)";
    }

    /**
     * Hệ thống tự từ chối một yêu cầu (Chờ duyệt / Đã duyệt) không còn kịp hạn giao. Nơi gọi đã khóa yêu cầu và kiểm
     * trạng thái. Giữ người duyệt (nếu đã duyệt); lịch sử ghi người thực hiện trống, nguồn hệ thống; báo người lập yêu cầu
     * bằng thông báo từ chối sẵn có.
     */
    @Transactional
    public void tuChoiTuDong(YeuCauMuaHang yeuCau, Instant now) {
        Integer trangThaiCu = yeuCau.getTrangThai();
        String lyDo = lyDoKhongConKip(yeuCau.getNgayGiaoDuKien());
        yeuCau.setTrangThai(TRANG_THAI_TU_CHOI);
        yeuCau.setNgayCapNhat(now);
        damBaoCoMa(yeuCau);
        create(yeuCau);
        lichSuThayDoiService.create(LichSuThayDoi.builder()
                .loaiThamChieu(LOAI_THAM_CHIEU)
                .idThamChieu(yeuCau.getId())
                .maDoiTuong(yeuCau.getSoYeuCauMuaHang())
                .kho(yeuCau.getKhoNhap())
                .hanhDong(IHanhDong.tu_choi_yeu_cau_mua_hang)
                .giaTriCu(trangThaiCu == null ? null : String.valueOf(trangThaiCu))
                .giaTriMoi(String.valueOf(TRANG_THAI_TU_CHOI))
                .nguon(INguonNhatKy.he_thong)
                .ngayThucHien(now)
                .ghiChu(lyDo)
                .build());
        if (thongBaoMuaHangService != null) {
            thongBaoMuaHangService.yeuCauDaXet(yeuCau, false, lyDo, null);
            // Đã duyệt rồi mới bị tự từ chối: việc "gửi yêu cầu báo giá" của nhân viên mua hàng coi như xong
            if (Objects.equals(trangThaiCu, TRANG_THAI_DA_DUYET)) thongBaoMuaHangService.yeuCauDaGuiBaoGia(yeuCau.getId());
        }
    }

    /** Id các yêu cầu Chờ duyệt / Đã duyệt có hạn giao trước hạn giao sớm nhất lúc {@code now} (lượt xét mỗi giờ). */
    @Transactional(readOnly = true)
    public List<Integer> idYeuCauKhongConKip(Instant now) {
        java.time.LocalDate somNhat = HanBaoGia.hanGiaoSomNhat(now, soNgayBaoGia());
        return yeuCauMuaHangRepository().idTheoTrangThaiHanGiaoTruoc(
                List.of(TRANG_THAI_CHO_DUYET, TRANG_THAI_DA_DUYET), somNhat.atStartOfDay(MUI_GIO_VN).toInstant());
    }

    /**
     * Lượt xét mỗi giờ: khóa yêu cầu, kiểm lại trạng thái và hạn giao rồi tự từ chối nếu không còn kịp. Trả true nếu đã
     * từ chối. Mỗi yêu cầu một giao dịch: một yêu cầu lỗi không chặn yêu cầu khác.
     */
    @Transactional
    public boolean tuChoiNeuKhongConKip(Integer id, Instant now) {
        YeuCauMuaHang yeuCau = entityManager.find(YeuCauMuaHang.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (yeuCau == null) return false;
        boolean dangMo = Objects.equals(yeuCau.getTrangThai(), TRANG_THAI_CHO_DUYET)
                || Objects.equals(yeuCau.getTrangThai(), TRANG_THAI_DA_DUYET);
        if (!dangMo || !HanBaoGia.khongConKip(yeuCau.getNgayGiaoDuKien(), now, soNgayBaoGia())) return false;
        tuChoiTuDong(yeuCau, now);
        return true;
    }

    /** Câu báo khi người bấm duyệt / gửi yêu cầu báo giá đúng lúc yêu cầu không còn kịp (hệ thống vừa tự từ chối). */
    static ThongDiep loiDaTuChoiKhongConKip(YeuCauMuaHang yeuCau) {
        return ThongDiep.of("sanPhamMuaHang.ycmDaTuChoiKhongConKip", yeuCau.getSoYeuCauMuaHang(),
                NGAY_VN.format(HanBaoGia.ngayVn(yeuCau.getNgayGiaoDuKien())));
    }

    private YeuCauMuaHangRepository yeuCauMuaHangRepository() {
        return (YeuCauMuaHangRepository) repository;
    }

    /** Màn Tạo yêu cầu nhập và hộp ở Gợi ý nhập hàng: số ngày hạn báo giá, hạn báo giá nếu gửi hôm nay, hạn giao sớm nhất. */
    public Map<String, Object> hanGiaoSomNhat() {
        Instant now = Instant.now();
        int soNgay = soNgayBaoGia();
        Map<String, Object> kq = new java.util.LinkedHashMap<>();
        kq.put("soNgayBaoGia", soNgay);
        kq.put("hanBaoGiaNeuGui", HanBaoGia.hanKhiGui(now, soNgay).toString());
        kq.put("hanGiaoSomNhat", HanBaoGia.hanGiaoSomNhat(now, soNgay).toString());
        return kq;
    }

    /**
     * Chỉ nhập mã đang bán (1) của sản phẩm Còn hàng (1) hoặc Hết hàng (0, hệ thống tự đặt) — cùng điều kiện danh mục
     * của màn tạo (HangNhapKhoTongRepository); sản phẩm Ngừng hoạt động (2) hay trạng thái khác thì chặn.
     */
    static void kiemTraConKinhDoanh(BienTheSanPham bienThe) {
        SanPhamQuanAo sanPham = bienThe.getSanPham();
        boolean bienTheDangBan = Integer.valueOf(1).equals(bienThe.getTrangThai());
        Integer ttSanPham = sanPham != null ? sanPham.getTrangThai() : null;
        boolean sanPhamKinhDoanh = Integer.valueOf(0).equals(ttSanPham) || Integer.valueOf(1).equals(ttSanPham);
        if (!bienTheDangBan || !sanPhamKinhDoanh) {
            String ma = bienThe.getMaSku() != null ? bienThe.getMaSku() : "id " + bienThe.getId();
            throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmMaNgungKinhDoanh", ma));
        }
    }

    // ── Duyệt / từ chối ────────────────────────────────────────────────────

    /**
     * Duyệt (2) hoặc từ chối (4) một yêu cầu đang Chờ duyệt (1).
     * - Chỉ quản trị viên, hoặc quản lý kho CỦA ĐÚNG kho nhập của yêu cầu.
     * - Từ chối bắt buộc có lý do (≤ 500 ký tự).
     * - Lưu người duyệt (cả khi từ chối — người ra quyết định) và ghi
     *   lich_su_thay_doi: ai, lúc nào, trạng thái cũ/mới, lý do từ chối.
     * - Khoá dòng (PESSIMISTIC_WRITE) để hai người bấm cùng lúc không cùng
     *   vượt qua bước kiểm tra trạng thái.
     * - Duyệt mà hạn giao không còn kịp (hạn báo giá nếu gửi hôm nay không trước hạn giao): hệ thống tự từ chối yêu cầu
     *   ngay (lưu, không hoàn tác) rồi trả 409 YEU_CAU_KHONG_CON_KIP.
     */
    @Transactional(noRollbackFor = YeuCauKhongConKipException.class)
    public void duyetTuChoi(Integer id, Integer trangThaiMoi, String lyDoTuChoi) {
        if (trangThaiMoi == null
                || (trangThaiMoi != TRANG_THAI_DA_DUYET && trangThaiMoi != TRANG_THAI_TU_CHOI)) {
            throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmTrangThaiDuyetKhongHopLe"));
        }
        NguoiDungAuthInfo authInfo = SecurityContextHolder.getUser();
        if (authInfo == null) {
            throw new CommonException(ThongDiep.of("sanPhamMuaHang.phaiDangNhap"), HttpStatus.UNAUTHORIZED, null);
        }

        YeuCauMuaHang yeuCauMuaHang = entityManager.find(YeuCauMuaHang.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (yeuCauMuaHang == null) {
            throw new CommonException(ThongDiep.of("sanPhamMuaHang.yeuCauMuaKhongTimThay", id));
        }
        if (!Objects.equals(yeuCauMuaHang.getTrangThai(), TRANG_THAI_CHO_DUYET)) {
            throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmChiDuyetChoDuyet"));
        }
        if (!coQuyenDuyetKho(authInfo, yeuCauMuaHang.getKhoNhap())) {
            String tenKho = yeuCauMuaHang.getKhoNhap() != null ? yeuCauMuaHang.getKhoNhap().getTenKho() : "";
            throw new TuChoiTruyCapException(ThongDiep.of("sanPhamMuaHang.ycmKhongPhaiQuanLyKho", tenKho));
        }
        if (trangThaiMoi == TRANG_THAI_DA_DUYET
                && HanBaoGia.khongConKip(yeuCauMuaHang.getNgayGiaoDuKien(), Instant.now(), soNgayBaoGia())) {
            tuChoiTuDong(yeuCauMuaHang, Instant.now());
            throw new YeuCauKhongConKipException(loiDaTuChoiKhongConKip(yeuCauMuaHang));
        }

        String lyDo = lyDoTuChoi == null ? null : lyDoTuChoi.trim();
        if (trangThaiMoi == TRANG_THAI_TU_CHOI) {
            if (lyDo == null || lyDo.isEmpty()) {
                throw new CommonException(ThongDiep.of("sanPhamMuaHang.ycmNhapLyDoTuChoi"));
            }
            if (lyDo.length() > LY_DO_TU_CHOI_MAX) {
                throw new CommonException(ThongDiep.of("sanPhamMuaHang.lyDoTuChoiQuaDai", LY_DO_TU_CHOI_MAX));
            }
        }

        NguoiDung nguoiDuyet = nguoiDungService.getOne(authInfo.getId()).orElseThrow(
                () -> new CommonException(ThongDiep.of("sanPhamMuaHang.nguoiDungKhongTonTaiHeThong", authInfo.getId()))
        );
        Instant now = Instant.now();

        yeuCauMuaHang.setTrangThai(trangThaiMoi);
        yeuCauMuaHang.setNguoiDuyet(nguoiDuyet);
        yeuCauMuaHang.setNgayCapNhat(now);
        damBaoCoMa(yeuCauMuaHang);
        create(yeuCauMuaHang);

        lichSuThayDoiService.create(LichSuThayDoi.builder()
                .loaiThamChieu(LOAI_THAM_CHIEU)
                .idThamChieu(yeuCauMuaHang.getId())
                .kho(yeuCauMuaHang.getKhoNhap())
                .hanhDong(trangThaiMoi == TRANG_THAI_DA_DUYET
                        ? IHanhDong.duyet_yeu_cau_mua_hang
                        : IHanhDong.tu_choi_yeu_cau_mua_hang)
                .giaTriCu(String.valueOf(TRANG_THAI_CHO_DUYET))
                .giaTriMoi(String.valueOf(trangThaiMoi))
                .nguoiThucHien(nguoiDuyet)
                .ngayThucHien(now)
                .ghiChu(trangThaiMoi == TRANG_THAI_TU_CHOI ? lyDo : null)
                .build());
        // Báo người lập yêu cầu kết quả duyệt (gửi sau commit)
        if (thongBaoMuaHangService != null) {
            thongBaoMuaHangService.yeuCauDaXet(yeuCauMuaHang, trangThaiMoi == TRANG_THAI_DA_DUYET, lyDo, nguoiDuyet);
        }
    }

    /**
     * Quản trị viên: mọi kho. Quản lý kho: kho mình được phân quyền (còn hiệu lực) — mọi quản lý kho của kho đều duyệt
     * được, không riêng người quản lý chính (Kho.quanLy chỉ để hiển thị, và người đó luôn có phân quyền tại kho).
     */
    static boolean coQuyenDuyetKho(NguoiDungAuthInfo authInfo, Kho kho) {
        Set<String> vaiTro = authInfo.getVaiTro() == null ? Set.of() : authInfo.getVaiTro();
        if (vaiTro.contains(IRoleType.quan_tri_vien)) return true;
        if (!vaiTro.contains(IRoleType.quan_ly_kho) || kho == null) return false;
        List<PhanQuyenNguoiDungKhoDto> phanQuyen = authInfo.getPhanQuyenNguoiDungKhos();
        return phanQuyen != null && phanQuyen.stream().anyMatch(pq ->
                pq.getKho() != null
                        && Objects.equals(pq.getKho().getId(), kho.getId())
                        && (pq.getTrangThai() == null || pq.getTrangThai() == 1));
    }

    /**
     * Điền lý do từ chối + thời điểm duyệt/từ chối gần nhất (từ lich_su_thay_doi)
     * vào DTO chi tiết. Yêu cầu chưa từng được duyệt/từ chối -> giữ null.
     */
    @Transactional(readOnly = true)
    public YeuCauMuaHangDto boSungThongTinDuyet(YeuCauMuaHangDto dto) {
        if (dto == null || dto.getId() == null) return dto;
        lichSuThayDoiRepository
                .findFirstByLoaiThamChieuAndIdThamChieuAndHanhDongInOrderByNgayThucHienDescIdDesc(
                        LOAI_THAM_CHIEU, dto.getId(),
                        List.of(IHanhDong.duyet_yeu_cau_mua_hang, IHanhDong.tu_choi_yeu_cau_mua_hang))
                .ifPresent(lichSu -> {
                    dto.setNgayDuyet(lichSu.getNgayThucHien());
                    if (IHanhDong.tu_choi_yeu_cau_mua_hang.equals(lichSu.getHanhDong())) {
                        dto.setLyDoTuChoi(lichSu.getGhiChu());
                        // Hệ thống tự từ chối (không còn kịp hạn giao): không có người thực hiện, nguồn hệ thống
                        boolean tuDong = lichSu.getNguoiThucHien() == null
                                && INguonNhatKy.he_thong.equals(lichSu.getNguon());
                        dto.setTuChoiTuDong(tuDong);
                        if (tuDong) {
                            // Đã duyệt trước khi bị tự từ chối: giữ mốc duyệt cho tiến trình và dòng Người duyệt
                            lichSuThayDoiRepository
                                    .findFirstByLoaiThamChieuAndIdThamChieuAndHanhDongInOrderByNgayThucHienDescIdDesc(
                                            LOAI_THAM_CHIEU, dto.getId(), List.of(IHanhDong.duyet_yeu_cau_mua_hang))
                                    .ifPresent(duyet -> dto.setNgayPheDuyet(duyet.getNgayThucHien()));
                        }
                    }
                });
        return dto;
    }

    /**
     * API chi tiết: hạn báo giá của các đơn kèm yêu cầu (đơn đã lọc theo phạm vi nằm trong dto), số ngày chờ báo giá
     * đang cấu hình và hạn nếu gửi ngay lúc này (màn Gửi yêu cầu báo giá).
     */
    @Transactional(readOnly = true)
    public YeuCauMuaHangDto boSungHanBaoGia(YeuCauMuaHangDto dto, YeuCauMuaHang yeuCau) {
        if (dto == null || hanBaoGia == null) return dto;
        Instant now = Instant.now();
        int soNgay = hanBaoGia.soNgay();
        dto.setSoNgayBaoGia(soNgay);
        dto.setHanBaoGiaNeuGui(HanBaoGia.hanKhiGui(now, soNgay));
        if (yeuCau != null && yeuCau.getDonMuaHangs() != null && dto.getDonMuaHangs() != null) {
            hanBaoGia.boSung(dto.getDonMuaHangs(), yeuCau.getDonMuaHangs(), now);
        }
        return dto;
    }
}
