package com.dev.backend.services.impl.entities;

import org.springframework.security.core.context.SecurityContextHolder;
import com.dev.backend.constant.GlobalCache;
import com.dev.backend.constant.enums.FileType;
import com.dev.backend.constant.enums.OtpType;
import com.dev.backend.constant.variables.IHanhDong;
import com.dev.backend.constant.variables.IRoleType;
import com.dev.backend.constant.variables.ITable;
import com.dev.backend.dto.OtpScheduleObj;
import com.dev.backend.dto.request.*;
import com.dev.backend.dto.response.LoginResponse;
import com.dev.backend.dto.response.ResponseData;
import com.dev.backend.dto.response.entities.KhoPhuTrachHieuLucDto;
import com.dev.backend.dto.response.entities.LienKetMatKhauDto;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.dto.response.entities.NguoiDungDto;
import com.dev.backend.dto.response.entities.PhienDangNhapDto;
import com.dev.backend.entities.LienKetDatMatKhau;
import com.dev.backend.entities.NguoiDung;
import com.dev.backend.entities.PhanQuyenNguoiDungKho;
import com.dev.backend.entities.PhienDangNhap;
import com.dev.backend.entities.TepTin;
import com.dev.backend.exception.customize.AccountDisabledException;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.exception.customize.LoiCoMaException;
import com.dev.backend.exception.customize.MaLoi;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.mapper.NguoiDungMapper;
import com.dev.backend.mapper.PhanQuyenNguoiDungKhoMapper;
import com.dev.backend.repository.NguoiDungRepository;
import com.dev.backend.services.CalcService;
import com.dev.backend.services.JwtService;
import com.dev.backend.services.MinioService;
import com.dev.backend.services.email.CachDoiMatKhau;
import com.dev.backend.services.email.EmailNghiepVuService;
import com.dev.backend.services.impl.BaseServiceImpl;
import com.dev.backend.services.impl.utils.LoginRateLimiter;
import com.dev.backend.services.impl.utils.NhatKyBaoMatService;
import com.dev.backend.services.impl.utils.NhatKyNghiepVu;
import com.dev.backend.services.impl.utils.PasswordResetRateLimiter;
import com.dev.backend.services.multitable.PhanQuyenNguoiDungService;
import com.dev.backend.utils.AvatarImageValidator;
import com.dev.backend.utils.HoTen;
import com.dev.backend.utils.MatKhau;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class NguoiDungService extends BaseServiceImpl<NguoiDung, Integer> {
    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PhanQuyenNguoiDungKhoService phanQuyenNguoiDungKhoService;

    @Autowired
    private NguoiDungMapper nguoiDungMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private CalcService calcService;

    @Autowired
    private PhanQuyenNguoiDungKhoMapper pqndkMapper;

    @Autowired
    private MinioService minioService;

    @Autowired
    private TepTinService tepTinService;

    @Autowired
    private PasswordResetRateLimiter passwordResetRateLimiter;

    @Autowired
    private LoginRateLimiter loginRateLimiter;

    // Nhật ký bảo mật (đăng nhập, khóa tài khoản, mật khẩu): lỗi ghi không làm hỏng thao tác chính
    @Autowired
    private NhatKyBaoMatService nhatKyBaoMatService;

    // Nhật ký sửa tài khoản (sua_tai_khoan): ghi trong giao dịch, giữ mãi (nhóm Bảo mật)
    @Autowired
    private NhatKyNghiepVu nhatKyNghiepVu;

    // H5: báo quản trị viên khi email của tài khoản người khác vừa được đổi / thêm; test dựng tay không có thì bỏ qua
    @Autowired(required = false)
    private ThongBaoHeThongService thongBaoHeThongService;

    // Mọi email nhân sự (E1, E2, E3, M4) đi qua đây: dựng dữ liệu trong transaction, gửi sau commit, không ném lỗi
    @Autowired
    private EmailNghiepVuService emailNghiepVuService;

    // Phiên đăng nhập theo thiết bị (bảng phien_dang_nhap): ghi khi đăng nhập, thu hồi khi đăng xuất / đổi mật khẩu
    @Autowired
    private PhienDangNhapService phienDangNhapService;

    // Liên kết đặt mật khẩu dùng một lần (E2, E3) thay cho mật khẩu tạm gửi dạng rõ
    @Autowired
    private LienKetDatMatKhauService lienKetDatMatKhauService;

    // Gán nơi làm việc cho tài khoản mới qua cùng luồng lưu của ngăn kéo Phân quyền; @Lazy tránh vòng phụ thuộc
    @Autowired
    @Lazy
    private PhanQuyenNguoiDungService phanQuyenNguoiDungService;

    private static final Logger logger = LoggerFactory.getLogger(NguoiDungService.class);

    @Override
    protected EntityManager getEntityManager() {
        return entityManager;
    }

    public NguoiDungService(NguoiDungRepository repository) {
        super(repository);
    }

    private final NguoiDungRepository nguoiDungRepository = (NguoiDungRepository) super.getRepository();

    // SĐT di động Việt Nam (định dạng trong nước): 10 chữ số, bắt đầu bằng
    // 03/05/07/08/09
    private static final Pattern VIETNAM_PHONE_PATTERN = Pattern.compile("^0[35789][0-9]{8}$");
    // Trùng EMAIL_REGEX của popup Thêm người dùng (AddUserDialog.jsx); sửa một bên thì sửa cả bên kia.
    // Phần trước @: không bắt đầu/kết thúc bằng dấu chấm, không hai dấu chấm liền nhau.
    // Tên miền: từng phần bắt đầu và kết thúc bằng chữ hoặc số, đuôi cuối là chữ (≥ 2 ký tự).
    // Những địa chỉ như ".an@gmail.com", "an..b@gmail.com", "an@-gmail.com" không nhận được thư đặt mật khẩu.
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[A-Za-z0-9_%+-]+(?:\\.[A-Za-z0-9_%+-]+)*"
                    + "@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*"
                    + "\\.[A-Za-z]{2,}$");
    // Bằng độ dài cột email của bảng nguoi_dung. BẮT BUỘC kiểm độ dài trước EMAIL_PATTERN: regex Java đệ quy theo từng
    // nhóm "(?:\.…)*", chuỗi vài nghìn ký tự nhiều dấu chấm gây StackOverflowError (lỗi 500)
    private static final int EMAIL_TOI_DA = 100;

    // Tên đăng nhập: cùng luật với AddUserDialog.jsx. Cột ten_dang_nhap dùng collation không phân biệt hoa/thường và
    // dấu nên chỉ cho chữ không dấu; bắt đầu bằng chữ hoặc số (không nhận "...", ".admin").
    private static final Pattern TEN_DANG_NHAP_KY_TU = Pattern.compile("^[A-Za-z0-9._-]+$");
    private static final Pattern TEN_DANG_NHAP_BAT_DAU = Pattern.compile("^[A-Za-z0-9]");
    private static final int TEN_DANG_NHAP_TOI_THIEU = 3;
    // Bằng độ dài cột ten_dang_nhap
    private static final int TEN_DANG_NHAP_TOI_DA = 50;

    /** Nhận chuỗi đã cắt khoảng trắng hai đầu, khác rỗng. */
    private static void validateTenDangNhap(String tenDangNhap) {
        if (!TEN_DANG_NHAP_KY_TU.matcher(tenDangNhap).matches()) {
            throw new CommonException(ThongDiep.of("heThong.tenDangNhapKyTu"));
        }
        if (!TEN_DANG_NHAP_BAT_DAU.matcher(tenDangNhap).find()) {
            throw new CommonException(ThongDiep.of("heThong.tenDangNhapBatDau"));
        }
        if (tenDangNhap.length() < TEN_DANG_NHAP_TOI_THIEU) {
            throw new CommonException(ThongDiep.of("heThong.tenDangNhapNgan", TEN_DANG_NHAP_TOI_THIEU));
        }
        if (tenDangNhap.length() > TEN_DANG_NHAP_TOI_DA) {
            throw new CommonException(ThongDiep.of("heThong.tenDangNhapDai", TEN_DANG_NHAP_TOI_DA));
        }
    }

    // SĐT là tùy chọn: null/blank hợp lệ; có giá trị thì phải đúng định dạng
    private static void validatePhone(String phone) {
        if (phone != null
                && !phone.isBlank()
                && !VIETNAM_PHONE_PATTERN.matcher(phone.trim()).matches()) {
            throw new CommonException(ThongDiep.of("heThong.soDienThoaiKhongHopLe"));
        }
    }

    private static void validateEmail(String email) {
        if (email != null && email.trim().length() > EMAIL_TOI_DA) {
            throw new CommonException(ThongDiep.of("heThong.emailDai", EMAIL_TOI_DA));
        }
        if (email == null || email.isBlank() || !EMAIL_PATTERN.matcher(email.trim()).matches()) {
            throw new CommonException(ThongDiep.of("heThong.emailSaiDinhDang"));
        }
    }

    // blank -> null (giữ số 0 đầu vì lưu dạng chuỗi), ngược lại trim
    private static String normalizePhone(String phone) {
        return (phone == null || phone.isBlank()) ? null : phone.trim();
    }

    @Transactional
    public ResponseEntity<ResponseData<LoginResponse>> login(LoginRequest loginRequest, String clientIp, String userAgent) {
        String username = loginRequest.getUsername();
        String rawPassword = loginRequest.getPassword() == null ? "" : loginRequest.getPassword();
        // check thông tin user đã có trong hệ thống hay chưa
        Optional<NguoiDung> findingNguoiDung = resolveAccount(username);
        Integer accountId = findingNguoiDung.map(NguoiDung::getId).orElse(null);
        // Kiểm khoá + ghi nhận lần thử TRƯỚC BCrypt, đếm theo tài khoản (tên đăng nhập / email / SĐT và mọi biến
        // thể dấu, hoa thường chung một bộ đếm) và theo cặp (tài khoản, IP): người khác dò từ một IP không khoá được
        // chủ tài khoản. Đang khoá thì từ chối, không chạy BCrypt.
        throwIfPasswordLocked(loginRateLimiter.tryAcquire(username, accountId, clientIp), false);

        if (findingNguoiDung.isEmpty()) {
            // vẫn chạy BCrypt để thời gian phản hồi giống trường hợp sai mật khẩu (không lộ
            // tài khoản có tồn tại)
            passwordEncoder.matches(rawPassword, dummyPasswordHash());
            loginRateLimiter.recordFailureFromIp(clientIp);
            throw new CommonException(ThongDiep.of("heThong.dangNhapSai"));
        }
        NguoiDung nguoiDung = findingNguoiDung.get();
        if (!passwordEncoder.matches(rawPassword, nguoiDung.getMatKhauHash())) {
            loginRateLimiter.recordFailureFromIp(clientIp);
            // Ghi ngay (không theo giao dịch): ngay sau đây ném lỗi, giao dịch đăng nhập rollback
            ghiNhatKyDangNhap(IHanhDong.dang_nhap_that_bai, nguoiDung.getId(), "Sai mật khẩu", clientIp);
            throw new CommonException(ThongDiep.of("heThong.dangNhapSai"));
        }
        // Đúng mật khẩu: xoá bộ đếm sai của tài khoản
        loginRateLimiter.recordSuccess(username, accountId);

        // Tài khoản bị khóa, hoặc không mang vai trò nhân sự (khách hàng không phải người dùng hệ thống),
        // không được đăng nhập — đọc trực tiếp từ DB. Không tính là lần sai (luôn thấy đúng thông báo bị khóa, mở
        // lại thì vào được ngay), nên nhật ký giới hạn một dòng mỗi tài khoản mỗi 10 phút: biết mật khẩu và thử lặp
        // cũng không làm phình bảng (bản ghi bảo mật không bị job dọn)
        if (!nguoiDung.duocDangNhap()) {
            String ip = NhatKyBaoMatService.ip(clientIp);
            String moTa = "Đúng mật khẩu nhưng tài khoản không được phép đăng nhập";
            nhatKyBaoMatService.ghiNgayGioiHan(IHanhDong.dang_nhap_that_bai, ITable.nguoi_dung, nguoiDung.getId(),
                    nguoiDung.getId(), ip == null ? moTa : moTa + ", " + ip, KHOANG_GHI_TAI_KHOAN_BI_KHOA);
            throw new AccountDisabledException();
        }
        nhatKyBaoMatService.ghiSauCommit(IHanhDong.dang_nhap, ITable.nguoi_dung, nguoiDung.getId(), nguoiDung.getId(),
                NhatKyBaoMatService.ip(clientIp));

        return ResponseEntity.ok(
                ResponseData.<LoginResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(
                                LoginResponse.builder()
                                        .nguoiDung(nguoiDungMapper.toDto(nguoiDung))
                                        .token(issueTokenWithSession(nguoiDung, userAgent, clientIp))
                                        .build())
                        .message("Success")
                        .error(null)
                        .build());
    }

    static final java.time.Duration KHOANG_GHI_TAI_KHOAN_BI_KHOA = java.time.Duration.ofMinutes(10);

    private void ghiNhatKyDangNhap(String hanhDong, Integer nguoiDungId, String moTa, String clientIp) {
        String ip = NhatKyBaoMatService.ip(clientIp);
        nhatKyBaoMatService.ghiNgay(hanhDong, ITable.nguoi_dung, nguoiDungId, nguoiDungId,
                ip == null ? moTa : moTa + ", " + ip);
    }

    static final String LOGIN_LOCKED_MESSAGE = ThongDiep.vi("heThong.dangNhapSaiQuaNhieu");
    static final String CHANGE_PASSWORD_LOCKED_MESSAGE = ThongDiep.vi("heThong.nhapSaiMatKhauHienTaiQuaNhieu");

    // 429 khi tài khoản (hoặc chuỗi nhập) đang bị khoá do sai mật khẩu nhiều lần; cùng một thông báo dù tài khoản
    // có tồn tại hay không
    // doiMatKhau: câu của LOGIN_LOCKED_MESSAGE (false) hay CHANGE_PASSWORD_LOCKED_MESSAGE (true), kèm thời gian chờ
    private static void throwIfPasswordLocked(LoginRateLimiter.Decision decision, boolean doiMatKhau) {
        if (decision.allowed())
            return;
        long seconds = decision.retryAfterSeconds();
        ThongDiep loi;
        if (seconds < 60) {
            loi = doiMatKhau ? ThongDiep.of("heThong.doiMatKhauSaiChoGiay", seconds)
                    : ThongDiep.of("heThong.dangNhapSaiChoGiay", seconds);
        } else {
            loi = doiMatKhau ? ThongDiep.of("heThong.doiMatKhauSaiChoPhut", (seconds + 59) / 60)
                    : ThongDiep.of("heThong.dangNhapSaiChoPhut", (seconds + 59) / 60);
        }
        throw new CommonException(loi,
                HttpStatus.TOO_MANY_REQUESTS,
                Map.of("code", "LOGIN_RATE_LIMITED", "retryAfterSeconds", seconds));
    }

    // Sai tên đăng nhập hay sai mật khẩu đều trả cùng thông báo (không lộ tài khoản
    // có tồn tại)
    static final String LOGIN_FAILED_MESSAGE = ThongDiep.vi("heThong.dangNhapSai");

    private volatile String dummyPasswordHash;

    private String dummyPasswordHash() {
        if (dummyPasswordHash == null) {
            dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
        }
        return dummyPasswordHash;
    }

    private static final java.time.Duration PHIEN_TTL = java.time.Duration.ofHours(24);

    // Cấp token cho lần ĐĂNG NHẬP: ghi một phiên mới rồi nhúng mã phiên (sid) vào token. Ghi phiên thất bại
    // (bảng phien_dang_nhap chưa có / DB lỗi) -> token KHÔNG có sid, AuthInterceptor bỏ qua kiểm phiên (tương thích ngược).
    private String issueTokenWithSession(NguoiDung nguoiDung, String userAgent, String clientIp) {
        String sid = null;
        try {
            Instant now = Instant.now();
            sid = phienDangNhapService.taoPhien(nguoiDung.getId(), userAgent, clientIp, now, now.plus(PHIEN_TTL));
        } catch (Exception e) {
            logger.warn("Không ghi được phiên đăng nhập cho user {} (bảng phien_dang_nhap chưa có?): {}",
                    nguoiDung.getId(), e.getMessage());
            sid = null;
        }
        return buildToken(nguoiDung, sid);
    }

    // Cấp lại token GIỮ NGUYÊN phiên hiện tại (vd. sau khi đổi mật khẩu): không tạo phiên mới.
    private String issueTokenGiuPhien(NguoiDung nguoiDung, String sid) {
        return buildToken(nguoiDung, sid);
    }

    // Dựng JWT kèm claim "cv" (dấu vân tay mật khẩu hiện tại) và "sid" (mã phiên; null = không ghi claim, bỏ qua kiểm phiên)
    private String buildToken(NguoiDung nguoiDung, String sid) {
        // lấy danh sách phân quyền người dùng để truyền ra token
        List<PhanQuyenNguoiDungKho> phanQuyenNguoiDungKhos = phanQuyenNguoiDungKhoService
                .findByNguoiDungIdAndActive(nguoiDung.getId());

        // lấy ra danh sách vai trò cho người dùng
        Set<String> vaiTros = new HashSet<>();
        vaiTros.add(nguoiDung.getVaiTro());

        // tạo token người dùng
        return jwtService.generateTokenWithPermissions(
                nguoiDung.getId(),
                nguoiDung.getTenDangNhap(),
                nguoiDung.getHoTen(),
                nguoiDung.getEmail(),
                nguoiDung.getSoDienThoai(),
                vaiTros,
                nguoiDung.getTrangThai(),
                nguoiDung.getNgayTao(),
                nguoiDung.getNgayCapNhat(),
                pqndkMapper.toDtoList(phanQuyenNguoiDungKhos),
                "Google",
                jwtService.credentialVersion(nguoiDung.getMatKhauHash()),
                sid);
    }

    // Mã phiên của người đang đăng nhập (lấy từ token), null nếu token cũ không có sid
    private String currentSid() {
        NguoiDungAuthInfo info = com.dev.backend.config.SecurityContextHolder.getUser();
        return info == null ? null : info.getPhienId();
    }

    // Id người đang đăng nhập (lấy từ token trong context; AuthInterceptor đã xác thực tài khoản tồn tại/hoạt động mỗi request)
    private Integer currentUserId() {
        NguoiDungAuthInfo info = com.dev.backend.config.SecurityContextHolder.getUser();
        if (info == null || info.getId() == null) {
            throw new CommonException(ThongDiep.of("heThong.phienDangNhapKhongHopLe"));
        }
        return info.getId();
    }

    // Chạy một việc SAU KHI giao dịch hiện tại commit (nếu đang trong giao dịch); ngoài giao dịch thì chạy ngay.
    private void chaySauCommit(Runnable viec) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    viec.run();
                }
            });
        } else {
            viec.run();
        }
    }

    // Sau khi giao dịch đổi/đặt mật khẩu commit: thu hồi mọi phiên của người dùng. Lỗi bảng phiên chỉ ghi log.
    private void thuHoiTatCaSauCommit(Integer userId, String viec) {
        chaySauCommit(() -> {
            try {
                phienDangNhapService.thuHoiTatCa(userId);
            } catch (Exception e) {
                logger.warn("Không thu hồi được phiên sau {} (user {}): {}", viec, userId, e.getMessage());
            }
        });
    }

    // Đăng xuất: thu hồi phiên hiện tại để các request sau không dùng được nữa. Token cũ (không có sid) thì bỏ qua.
    public ResponseEntity<ResponseData<String>> logout() {
        String sid = currentSid();
        if (sid != null && !sid.isBlank()) {
            try {
                phienDangNhapService.thuHoiPhien(sid);
            } catch (Exception e) {
                logger.warn("Không thu hồi được phiên khi đăng xuất (sid {}): {}", sid, e.getMessage());
            }
        }
        return ResponseEntity.ok(
                ResponseData.<String>builder()
                        .status(HttpStatus.OK.value())
                        .data("Success")
                        .message(ThongDiep.dich("heThong.daDangXuat"))
                        .error(null)
                        .build());
    }

    // ===== Thiết bị / phiên đăng nhập của người đang đăng nhập (màn "Thiết bị đang đăng nhập" ở Hồ sơ) =====

    /** Danh sách thiết bị/phiên còn hiệu lực của chính mình; thiết bị hiện tại xếp đầu và được đánh dấu. */
    public List<PhienDangNhapDto> dsPhienCuaToi() {
        Integer userId = currentUserId();
        String sidHienTai = currentSid();
        return phienDangNhapService.dsPhienHieuLuc(userId).stream()
                .map(p -> PhienDangNhapDto.builder()
                        .id(p.getId())
                        .thietBiNay(p.getPhienId() != null && p.getPhienId().equals(sidHienTai))
                        .userAgent(p.getUserAgent())
                        .diaChiIp(p.getDiaChiIp())
                        .viTri(p.getViTri())
                        .taoLuc(p.getTaoLuc())
                        .truyCapCuoi(p.getTruyCapCuoi())
                        .build())
                // Thiết bị hiện tại lên đầu; còn lại giữ thứ tự "mới hoạt động trước" của truy vấn (sort ổn định)
                .sorted((a, b) -> Boolean.compare(b.isThietBiNay(), a.isThietBiNay()))
                .toList();
    }

    /** Đăng xuất một thiết bị cụ thể của chính mình (chỉ thu hồi được phiên thuộc về mình). */
    public ResponseEntity<ResponseData<String>> dangXuatPhien(Integer phienId) {
        int soDong = phienDangNhapService.thuHoiTheoId(phienId, currentUserId());
        if (soDong == 0) {
            throw new CommonException(ThongDiep.of("heThong.khongTimThayPhienDangXuat"));
        }
        return ResponseEntity.ok(ResponseData.<String>builder()
                .status(HttpStatus.OK.value()).data("Success").message(ThongDiep.dich("heThong.daDangXuatThietBi")).error(null).build());
    }

    /** Đăng xuất tất cả thiết bị KHÁC (giữ thiết bị hiện tại). */
    public ResponseEntity<ResponseData<String>> dangXuatThietBiKhac() {
        Integer userId = currentUserId();
        String sid = currentSid();
        if (sid == null || sid.isBlank()) {
            throw new CommonException(ThongDiep.of("heThong.khongXacDinhThietBi"));
        }
        phienDangNhapService.thuHoiCacPhienKhac(userId, sid);
        return ResponseEntity.ok(ResponseData.<String>builder()
                .status(HttpStatus.OK.value()).data("Success").message(ThongDiep.dich("heThong.daDangXuatThietBiKhac")).error(null).build());
    }

    @Transactional
    public ResponseEntity<ResponseData<NguoiDungDto>> update(UpdateNguoiDungRequest request) {
        if (request == null || request.getId() == null) {
            throw new CommonException(ThongDiep.of("heThong.maNguoiDungTrong"));
        }

        NguoiDungAuthInfo contextUser = com.dev.backend.config.SecurityContextHolder.getUser();
        if (contextUser == null || contextUser.getId() == null) {
            throw new CommonException(ThongDiep.of("heThong.nguoiDungChuaXacThuc"));
        }

        boolean isAdmin = contextUser.getVaiTro() != null && contextUser.getVaiTro().contains(IRoleType.quan_tri_vien);
        if (!isAdmin && !contextUser.getId().equals(request.getId())) {
            throw new CommonException(ThongDiep.of("heThong.khongDuocSuaNguoiKhac"));
        }

        NguoiDung nguoiDung = nguoiDungRepository.findById(request.getId())
                .orElseThrow(() -> new CommonException(ThongDiep.of("heThong.nguoiDungKhongTimThayId", request.getId())));
        Map<String, Object> truocSua = anhTaiKhoan(nguoiDung);
        if (request.getTenDangNhap() != null && !request.getTenDangNhap().isBlank()) {
            String newUsername = request.getTenDangNhap().trim();
            if (!newUsername.equalsIgnoreCase(nguoiDung.getTenDangNhap())) {
                // Hồ sơ cá nhân ghi "Tên đăng nhập không đổi được": chỉ quản trị viên được đổi
                if (!isAdmin) {
                    throw new CommonException(ThongDiep.of("heThong.khongDoiDuocTenDangNhap"));
                }
                // Chỉ kiểm khi đổi tên: tài khoản cũ giữ nguyên tên vẫn lưu hồ sơ được
                validateTenDangNhap(newUsername);
                if (nguoiDungRepository.existsByTenDangNhap(newUsername)) {
                    throw new CommonException(ThongDiep.of("heThong.tenDangNhapDaTonTaiHeThong"));
                }
                nguoiDung.setTenDangNhap(newUsername);
            }
        }
        // Họ tên trống = không thay đổi
        if (!HoTen.chuanHoa(request.getHoTen()).isEmpty()) {
            nguoiDung.setHoTen(hoTenSauKiem(request.getHoTen(), nguoiDung.getHoTen()));
        }
        // Hệ thống không cho đổi email: email dùng để đăng nhập, nhận mật khẩu tạm thời và mã đặt lại mật khẩu.
        // Tài khoản chưa có email thì được thêm một lần.
        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            String newEmail = request.getEmail().trim();
            String emailHienTai = nguoiDung.getEmail() == null ? "" : nguoiDung.getEmail().trim();
            if (!newEmail.equalsIgnoreCase(emailHienTai)) {
                if (!emailHienTai.isEmpty()) {
                    throw new CommonException(ThongDiep.of("heThong.khongDoiDuocEmail"));
                }
                validateEmail(newEmail);
                if (nguoiDungRepository.existsByEmail(newEmail)) {
                    throw new CommonException(ThongDiep.of("heThong.emailDaTonTaiHeThong"));
                }
                nguoiDung.setEmail(newEmail);
            }
        }
        // SĐT để trống = không thay đổi (không phải xóa); có giá trị thì phải đúng định
        // dạng
        String soDienThoai = normalizePhone(request.getSoDienThoai());
        if (soDienThoai != null) {
            validatePhone(soDienThoai);
            chanSoDienThoaiCuaNguoiKhac(soDienThoai, nguoiDung);
            nguoiDung.setSoDienThoai(soDienThoai);
        }
        nguoiDung = nguoiDungRepository.save(nguoiDung);
        ghiSuaTaiKhoan(nguoiDung, truocSua, contextUser.getId());
        return ResponseEntity.ok(
                ResponseData.<NguoiDungDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(nguoiDungMapper.toDto(nguoiDung))
                        .message(ThongDiep.dich("heThong.capNhatNguoiDungThanhCong"))
                        .error(null)
                        .build());
    }

    /** Các trường tài khoản được ghi nhật ký khi sửa (không bao giờ có mật khẩu). */
    private static Map<String, Object> anhTaiKhoan(NguoiDung n) {
        return NhatKyNghiepVu.anh(
                "tenDangNhap", n.getTenDangNhap(),
                "hoTen", n.getHoTen(),
                "email", n.getEmail(),
                "soDienThoai", n.getSoDienThoai());
    }

    /**
     * sua_tai_khoan: chỉ các trường đổi. Email đổi (hoặc thêm lần đầu) bởi người khác chủ tài khoản thì báo mọi quản trị
     * viên trừ người vừa sửa (H5) — email là nơi nhận liên kết đặt lại mật khẩu.
     */
    private void ghiSuaTaiKhoan(NguoiDung nguoiDung, Map<String, Object> truoc, Integer nguoiSuaId) {
        boolean suaNguoiKhac = nguoiSuaId != null && !nguoiSuaId.equals(nguoiDung.getId());
        NhatKyNghiepVu.Dong dong = NhatKyNghiepVu.dong(ITable.nguoi_dung, nguoiDung.getId(), IHanhDong.sua_tai_khoan)
                .ma(nguoiDung.getTenDangNhap())
                .thayDoi(truoc, anhTaiKhoan(nguoiDung))
                .ghiChu(suaNguoiKhac ? "Quản trị viên sửa tài khoản" : "Tự sửa tài khoản");
        if (!dong.coThayDoi()) return;
        nhatKyNghiepVu.ghi(dong);
        if (suaNguoiKhac && dong.giaTriMoi().containsKey("email") && thongBaoHeThongService != null) {
            thongBaoHeThongService.emailTaiKhoanDaDoi(nguoiDung.getId(), nguoiDung.getTenDangNhap(), nguoiSuaId);
        }
    }

    // Họ tên mới phải qua luật HoTen. Gửi lại đúng họ tên đang lưu thì giữ nguyên, không kiểm lại: tên tạo trước khi
    // có luật (vd. có số) vẫn sửa được số điện thoại mà không bị bắt đổi tên.
    private static String hoTenSauKiem(String moi, String dangLuu) {
        String hoTen = HoTen.chuanHoa(moi);
        if (!hoTen.isEmpty() && hoTen.equals(HoTen.chuanHoa(dangLuu))) {
            return dangLuu;
        }
        String loi = HoTen.loi(moi);
        if (loi != null) {
            throw new CommonException(loi);
        }
        return hoTen;
    }

    // lấy người dùng đang đăng nhập từ context (token) — không tin tưởng id từ
    // frontend
    private NguoiDung getCurrentUserFromContext() {
        NguoiDungAuthInfo info = com.dev.backend.config.SecurityContextHolder.getUser();
        if (info == null || info.getId() == null) {
            throw new CommonException(ThongDiep.of("heThong.phienDangNhapKhongHopLe"));
        }
        return nguoiDungRepository.findById(info.getId())
                .orElseThrow(() -> new CommonException(ThongDiep.of("heThong.nguoiDungKhongTimThay")));
    }

    // Vai trò được hiển thị mục "Kho phụ trách" trên hồ sơ cá nhân.
    // quan_tri_vien luôn ẩn (toàn quyền mọi kho) — phân quyền kho thực tế (hoạt động + còn
    // hiệu lực) mới là nguồn đúng.
    private static final Set<String> EMPLOYEE_ROLES = Set.of(
            IRoleType.quan_ly_kho,
            IRoleType.nhan_vien_kho,
            IRoleType.nhan_vien_ban_hang,
            IRoleType.nhan_vien_mua_hang);

    /**
     * Danh sách Người dùng của quản trị viên (POST /api/v1/admin/filter): lọc như {@link #filter} rồi gắn kho phụ
     * trách đang hiệu lực cho từng người trong trang bằng một truy vấn (không truy vấn lặp theo từng dòng).
     */
    public Page<NguoiDungDto> locChoQuanTri(BaseFilterRequest request) {
        Page<NguoiDungDto> trang = nguoiDungMapper.toDtoPage(filter(request));
        ganKhoPhuTrachHieuLuc(trang.getContent());
        return trang;
    }

    // Quản trị viên toàn quyền ở mọi kho nên không gắn; người chưa có kho hiệu lực giữ null
    void ganKhoPhuTrachHieuLuc(List<NguoiDungDto> danhSach) {
        List<Integer> ids = danhSach.stream()
                .filter(NguoiDungService::lamViecTheoKho)
                .map(NguoiDungDto::getId)
                .toList();
        if (ids.isEmpty()) {
            return;
        }
        Map<Integer, KhoPhuTrachHieuLucDto> khoTheoNguoi = phanQuyenNguoiDungKhoService.layKhoPhuTrachHieuLucTheoNguoiDung(ids);
        for (NguoiDungDto dto : danhSach) {
            if (lamViecTheoKho(dto)) {
                dto.setKhoPhuTrachHieuLuc(khoTheoNguoi.get(dto.getId()));
            }
        }
    }

    // Set.of(...).contains(null) ném NPE nên kiểm vai trò null trước
    private static boolean lamViecTheoKho(NguoiDungDto dto) {
        return dto.getId() != null && dto.getVaiTro() != null && EMPLOYEE_ROLES.contains(dto.getVaiTro());
    }

    // Điền danh sách kho phụ trách (chỉ mã + tên, đã lọc hoạt động/hiệu lực/ngày
    // bắt đầu) vào DTO hồ sơ
    private void fillKhoPhuTrachActive(NguoiDungDto dto, NguoiDung nguoiDung) {
        String vaiTro = nguoiDung.getVaiTro();
        if (vaiTro == null || !EMPLOYEE_ROLES.contains(vaiTro)) {
            dto.setKhoPhuTrachActive(Collections.emptyList());
            return;
        }
        dto.setKhoPhuTrachActive(
                phanQuyenNguoiDungKhoService.findActiveKhoInfoByNguoiDungId(nguoiDung.getId()));
    }

    public ResponseEntity<ResponseData<NguoiDungDto>> getMe() {
        NguoiDung nguoiDung = getCurrentUserFromContext();
        NguoiDungDto dto = nguoiDungMapper.toDto(nguoiDung);
        fillKhoPhuTrachActive(dto, nguoiDung);
        return ResponseEntity.ok(
                ResponseData.<NguoiDungDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dto)
                        .message("Success")
                        .error(null)
                        .build());
    }

    @Transactional
    public ResponseEntity<ResponseData<NguoiDungDto>> updateMe(UpdateMeRequest request) {
        NguoiDung nguoiDung = getCurrentUserFromContext();
        Map<String, Object> truocSua = anhTaiKhoan(nguoiDung);
        nguoiDung.setHoTen(hoTenSauKiem(request.getHoTen(), nguoiDung.getHoTen()));
        // cho phép xóa số điện thoại: rỗng -> null (giống createInternalUserByAdmin)
        String soDienThoai = normalizePhone(request.getSoDienThoai());
        validatePhone(soDienThoai);
        chanSoDienThoaiCuaNguoiKhac(soDienThoai, nguoiDung);
        nguoiDung.setSoDienThoai(soDienThoai);

        nguoiDung = nguoiDungRepository.save(nguoiDung); // ngayCapNhat tự cập nhật (@Generated UPDATE)
        // Màn Hồ sơ: SĐT cũng dùng để đăng nhập nên cũng để vết như khi sửa ở màn quản trị
        ghiSuaTaiKhoan(nguoiDung, truocSua, nguoiDung.getId());

        NguoiDungDto dto = nguoiDungMapper.toDto(nguoiDung);
        fillKhoPhuTrachActive(dto, nguoiDung);

        return ResponseEntity.ok(
                ResponseData.<NguoiDungDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dto)
                        .message(ThongDiep.dich("heThong.capNhatHoSoThanhCong"))
                        .error(null)
                        .build());
    }

    public Optional<NguoiDung> findByEmail(String email) {
        return nguoiDungRepository.findByEmail(email);
    }

    // ===== Ảnh đại diện (tự phục vụ — user luôn lấy từ context đăng nhập, không
    // nhận id từ client) =====

    /**
     * Upload/đổi ảnh đại diện của người đang đăng nhập.
     * Thứ tự an toàn: validate nội dung -> upload object MinIO TRƯỚC -> lưu DB.
     * DB lỗi thì transaction rollback (gồm dòng tep_tin mới) + xóa object mồ côi.
     * Ảnh cũ chỉ bị xóa SAU khi DB đã commit (MinIO không rollback theo
     * transaction).
     */
    @Transactional
    public ResponseEntity<ResponseData<NguoiDungDto>> updateMyAvatar(MultipartFile file) {
        String format = AvatarImageValidator.validate(file); // lỗi -> CommonException 400, chưa đụng DB/MinIO

        NguoiDung nguoiDung = getCurrentUserFromContext();
        TepTin tepTinCu = nguoiDung.getAvatarTepTin();

        // Tên lưu trữ sinh tự động, phần mở rộng lấy từ format thật của nội dung (không
        // tin tên tệp)
        String objectName;
        try {
            objectName = minioService.upload(file, "avatars/" + UUID.randomUUID() + "." + format);
        } catch (Exception e) {
            logger.error("Upload ảnh đại diện (user {}) lên MinIO thất bại: {}", nguoiDung.getId(), e.getMessage());
            throw new CommonException(ThongDiep.of("heThong.khongTaiDuocAnhLenMayChu"));
        }

        try {
            TepTin tepTinMoi = tepTinService.create(TepTin.builder()
                    .tenTepGoc(file.getOriginalFilename() != null && !file.getOriginalFilename().isBlank()
                            ? file.getOriginalFilename()
                            : objectName)
                    .tenTaiLen(objectName)
                    .tenLuuTru(objectName)
                    .duongDan(minioService.getPublicUrl(objectName))
                    .loaiTepTin(FileType.IMAGE.toString())
                    .duoiTep("." + format)
                    .kichCo((int) file.getSize())
                    .trangThai(1)
                    .ngayTao(Instant.now())
                    .build());

            nguoiDung.setAvatarTepTin(tepTinMoi);
            nguoiDungRepository.save(nguoiDung); // ngayCapNhat tự cập nhật (@Generated UPDATE)
        } catch (Exception e) {
            // Dòng tep_tin mới rollback theo transaction; object MinIO không rollback ->
            // xóa thủ công
            minioService.delete(objectName);
            logger.error("Lưu ảnh đại diện (user {}) vào DB thất bại: {}", nguoiDung.getId(), e.getMessage());
            throw new CommonException(ThongDiep.of("heThong.luuAnhDaiDienThatBai"));
        }

        // Xóa ảnh cũ sau commit, có kiểm tra còn ai tham chiếu không (concurrent-safe)
        cleanupOldAvatarAfterCommit(tepTinCu);

        NguoiDungDto dto = nguoiDungMapper.toDto(nguoiDung);
        fillKhoPhuTrachActive(dto, nguoiDung);

        return ResponseEntity.ok(
                ResponseData.<NguoiDungDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dto)
                        .message(ThongDiep.dich("heThong.capNhatAnhDaiDienThanhCong"))
                        .error(null)
                        .build());
    }

    /**
     * Xóa ảnh đại diện của người đang đăng nhập. Tệp cũ chỉ bị xóa sau khi DB
     * đã commit; không có ảnh thì vẫn trả về thành công (idempotent).
     */
    @Transactional
    public ResponseEntity<ResponseData<NguoiDungDto>> removeMyAvatar() {
        NguoiDung nguoiDung = getCurrentUserFromContext();
        TepTin tepTinCu = nguoiDung.getAvatarTepTin();

        nguoiDung.setAvatarTepTin(null);
        nguoiDung = nguoiDungRepository.save(nguoiDung);

        cleanupOldAvatarAfterCommit(tepTinCu);

        NguoiDungDto dto = nguoiDungMapper.toDto(nguoiDung);
        fillKhoPhuTrachActive(dto, nguoiDung);

        return ResponseEntity.ok(
                ResponseData.<NguoiDungDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dto)
                        .message(ThongDiep.dich("heThong.xoaAnhDaiDienThanhCong"))
                        .error(null)
                        .build());
    }

    /**
     * Xóa ảnh cũ sau khi DB đã commit (MinIO không rollback theo transaction).
     * - Kiểm tra không còn người dùng nào tham chiếu tệp cũ mới xóa (tránh xóa
     * tệp đang được chia sẻ hoặc đang được request song song giữ làm ảnh hiện tại).
     * - Lỗi dọn dẹp chỉ log cảnh báo, KHÔNG làm response của lần lưu đã thành công
     * bị báo lỗi.
     */
    private void cleanupOldAvatarAfterCommit(TepTin tepTinCu) {
        Runnable cleanup = () -> {
            if (tepTinCu == null) {
                return;
            }
            try {
                if (nguoiDungRepository.existsByAvatarTepTinId(tepTinCu.getId())) {
                    // Vẫn còn người dùng tham chiếu tệp cũ -> giữ nguyên
                    return;
                }
                tepTinService.hardDeleteNoMessage(tepTinCu.getId());
            } catch (Exception e) {
                logger.warn("Không xóa được ảnh đại diện cũ (tep_tin id {}): {}",
                        tepTinCu.getId(), e.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cleanup.run();
                }
            });
        } else {
            // Không có transaction đang hoạt động (vd. unit test) -> chạy trực tiếp
            cleanup.run();
        }
    }

    // OTP đặt lại mật khẩu: hiệu lực 5 phút, tối đa 5 lần nhập sai
    static final long RESET_OTP_TTL_SECONDS = 300;
    static final int RESET_OTP_MAX_FAILED_ATTEMPTS = 5;
    private static final String KHOA_RESET_OTP_INVALID = "heThong.maXacNhanKhongTonTai";
    // mã lỗi trong data.code để FE phân biệt: sai mã (nhập lại) / hết hạn-huỷ (phải
    // gửi lại mã)
    static final String RESET_OTP_WRONG_CODE = "RESET_OTP_WRONG";
    static final String RESET_OTP_EXPIRED_CODE = "RESET_OTP_EXPIRED";
    // mật khẩu mới trùng mật khẩu đang dùng (mã vẫn còn, nhập mật khẩu khác) — xem chanTrungMatKhauDangDung
    static final String RESET_MAT_KHAU_TRUNG_CU_CODE = "RESET_MAT_KHAU_TRUNG_CU";

    private static boolean isResetOtpOf(OtpScheduleObj otpScheduleObj, String email) {
        return otpScheduleObj.getType() == OtpType.RESET_PASSWORD
                && Objects.equals(otpScheduleObj.getEmail(), email);
    }

    // Phản hồi chung cho mọi yêu cầu hợp lệ: không cho biết tài khoản có tồn tại /
    // bị khoá / có email hay không
    // Thời hạn trong câu dựng từ RESET_OTP_TTL_SECONDS (không viết cứng "5 phút"); "mã xác nhận" thay cho "OTP".
    // Số phút hiệu lực làm tròn lên như DinhDangEmail.phut (câu tiếng Việt giữ nguyên "Mã có hiệu lực 5 phút.")
    static final long RESET_OTP_TTL_PHUT = Math.max(1, (RESET_OTP_TTL_SECONDS + 59) / 60);
    static final String FORGOT_PASSWORD_GENERIC_MESSAGE = ThongDiep.vi("heThong.quenMatKhauDaGuiMa", RESET_OTP_TTL_PHUT);

    public ResponseEntity<ResponseData<String>> forgotPassword(ForgotPasswordRequest fpRequest, String clientIp) {
        String identifier = fpRequest.getUsername() == null ? "" : fpRequest.getUsername().trim();
        if (identifier.isEmpty()) {
            throw new CommonException(ThongDiep.of("heThong.nhapEmailHoacTenDangNhap"));
        }

        // tài khoản sẽ nhận email (null: không tồn tại / bị khoá / chưa có email ->
        // không gửi, chỉ ghi log)
        NguoiDung recipient = resolveAccount(identifier).filter(this::canReceiveResetOtp).orElse(null);

        // giới hạn theo chuỗi nhập + IP áp dụng cho MỌI yêu cầu (kể cả tài khoản không
        // tồn tại) -> phản hồi giống nhau;
        // theo tài khoản + quota hệ thống chỉ khi thực sự gửi. Kiểm tra + ghi nhận
        // trong 1 lần (bị chặn thì không ghi gì).
        PasswordResetRateLimiter.Decision decision = passwordResetRateLimiter.tryAcquire(
                identifier.toLowerCase(Locale.ROOT), clientIp, recipient == null ? null : recipient.getId());
        if (!decision.allowed()) {
            logger.warn("[forgotPassword] Vượt giới hạn gửi OTP ({}), chờ {} giây", decision.reason(),
                    decision.retryAfterSeconds());
        }
        throwIfRateLimited(decision);

        if (recipient != null) {
            sendResetOtp(recipient);
        }

        return ResponseEntity.ok(
                ResponseData.<String>builder()
                        .status(HttpStatus.OK.value())
                        .data("Success")
                        .message(ThongDiep.dich("heThong.quenMatKhauDaGuiMa", RESET_OTP_TTL_PHUT))
                        .build());
    }

    // Tài khoản không nhận được OTP thì chỉ ghi log, KHÔNG báo về client (không lộ
    // trạng thái tài khoản)
    private boolean canReceiveResetOtp(NguoiDung nguoiDung) {
        if (!nguoiDung.duocDangNhap()) {
            logger.warn("[forgotPassword] Tài khoản id={} bị khoá hoặc không mang vai trò nhân sự, không gửi OTP",
                    nguoiDung.getId());
            return false;
        }
        // không có email thì không gửi được OTP (và OTP email null làm hỏng các vòng so
        // khớp email)
        if (nguoiDung.getEmail() == null || nguoiDung.getEmail().isBlank()) {
            logger.warn("[forgotPassword] Tài khoản id={} chưa có email, không gửi OTP", nguoiDung.getId());
            return false;
        }
        return true;
    }

    // Tạo OTP + gửi email (bất đồng bộ, lỗi SMTP chỉ ghi log server)
    private void sendResetOtp(NguoiDung nguoiDung) {
        // Tạo OTP
        String otp = calcService.getRandomActiveCode(6L);
        Instant taoLuc = Instant.now();
        OtpScheduleObj resetOtp = OtpScheduleObj.builder()
                .email(nguoiDung.getEmail())
                .otp(otp)
                .createdAt(taoLuc)
                .type(OtpType.RESET_PASSWORD)
                .build();
        // gửi lại OTP: xoá mã RESET_PASSWORD cũ của email này rồi mới thêm mã mới, để
        // mã còn hiệu lực
        // luôn là mã trong email mới nhất. Khoá để 2 yêu cầu đồng thời không để lại 2
        // mã cùng lúc.
        synchronized (GlobalCache.OTP_SCHEDULE_OBJS) {
            GlobalCache.OTP_SCHEDULE_OBJS.removeIf(o -> isResetOtpOf(o, nguoiDung.getEmail()));
            GlobalCache.OTP_SCHEDULE_OBJS.add(resetOtp);
        }

        // E1: gửi sau commit ở luồng riêng, không truy vấn CSDL thêm (phản hồi mất cùng thời gian dù tài khoản có hay
        // không); lỗi SMTP chỉ ghi log server, không trả về client. Hết hạn = lúc tạo + TTL (không viết cứng).
        emailNghiepVuService.guiMaDatLaiMatKhau(nguoiDung, otp, taoLuc, taoLuc.plusSeconds(RESET_OTP_TTL_SECONDS));
    }

    private static void throwIfRateLimited(PasswordResetRateLimiter.Decision decision) {
        if (decision.allowed())
            return;
        long seconds = decision.retryAfterSeconds();
        if (decision.reason() == PasswordResetRateLimiter.Reason.GLOBAL_LIMIT) {
            throw new CommonException(
                    ThongDiep.of("heThong.tamNgungGuiMa"),
                    HttpStatus.SERVICE_UNAVAILABLE,
                    Map.of("code", "OTP_SERVICE_BUSY", "retryAfterSeconds", seconds));
        }
        ThongDiep message = decision.reason() == PasswordResetRateLimiter.Reason.COOLDOWN
                ? ThongDiep.of("heThong.doiTruocKhiYeuCauMa", seconds)
                : ThongDiep.of("heThong.yeuCauMaQuaNhieu", (seconds + 59) / 60);
        throw new CommonException(message, HttpStatus.TOO_MANY_REQUESTS,
                Map.of("code", "OTP_RATE_LIMITED", "retryAfterSeconds", seconds));
    }

    /**
     * Tìm tài khoản theo chuỗi đăng nhập (tên đăng nhập / email / SĐT) theo thứ tự
     * ưu tiên.
     * SĐT không UNIQUE: trùng nhiều tài khoản thì coi như không tìm thấy (trước đây
     * truy vấn OR ném lỗi 500).
     */
    /**
     * Số điện thoại cũng dùng để đăng nhập và nhận mã quên mật khẩu: một số chỉ thuộc một tài khoản.
     * Hai tài khoản cùng số thì resolveAccount không chọn được ai, cả hai mất đăng nhập bằng SĐT.
     * Giữ nguyên số đang có thì không kiểm (tài khoản cũ đã lỡ trùng vẫn lưu được phần khác của hồ sơ).
     */
    private void chanSoDienThoaiCuaNguoiKhac(String soDienThoai, NguoiDung nguoiDung) {
        if (soDienThoai == null || soDienThoai.equals(nguoiDung.getSoDienThoai())) {
            return;
        }
        Integer toiId = nguoiDung.getId();
        boolean trung = nguoiDungRepository.findAllBySoDienThoai(soDienThoai).stream()
                .anyMatch(khac -> !khac.getId().equals(toiId));
        if (trung) {
            throw new CommonException(ThongDiep.of("heThong.soDienThoaiDaDuocDung"));
        }
    }

    Optional<NguoiDung> resolveAccount(String rawIdentifier) {
        if (rawIdentifier == null || rawIdentifier.isBlank())
            return Optional.empty();
        String identifier = rawIdentifier.trim();
        Optional<NguoiDung> byUsername = nguoiDungRepository.findByTenDangNhap(identifier);
        if (byUsername.isPresent())
            return byUsername;
        Optional<NguoiDung> byEmail = nguoiDungRepository.findByEmail(identifier);
        if (byEmail.isPresent())
            return byEmail;
        List<NguoiDung> byPhone = nguoiDungRepository.findAllBySoDienThoai(identifier);
        if (byPhone.size() > 1) {
            logger.warn("[resolveAccount] Số điện thoại gắn với {} tài khoản, yêu cầu dùng tên đăng nhập/email",
                    byPhone.size());
            return Optional.empty();
        }
        return byPhone.stream().findFirst();
    }

    // Luật mật khẩu mới ở utils/MatKhau (8–64 ký tự không dấu, không dấu cách, đủ 4 loại ký tự)
    private static void kiemMatKhauMoi(String matKhau) {
        ThongDiep loi = MatKhau.loi(matKhau);
        if (loi != null) throw new CommonException(loi);
    }

    // Bước "Xác thực OTP" (FE bước 2): chỉ kiểm tra mã, KHÔNG tiêu thụ mã — mã vẫn
    // dùng được ở bước đổi mật khẩu.
    // Dùng chung bộ đếm nhập sai với resetPassword nên không mở thêm đường dò mã.
    public ResponseEntity<ResponseData<String>> verifyResetOtp(VerifyResetOtpRequest request) {
        NguoiDung nguoiDung = findUserForPasswordReset(request.getUsername());
        checkResetOtp(nguoiDung, request.getOtp());

        return ResponseEntity.ok(
                ResponseData.<String>builder()
                        .status(HttpStatus.OK.value())
                        .data("Success")
                        .message("Success")
                        .build());
    }

    public ResponseEntity<ResponseData<String>> resetPassword(ResetPasswordRequest rpRequest) {
        // kiểm tra trước khi đụng tới OTP để không làm mất mã / tính là nhập sai
        kiemMatKhauMoi(rpRequest.getPassword());

        // tìm xem thông tin người dùng có trong hệ thống hay chưa
        NguoiDung nguoiDung = findUserForPasswordReset(rpRequest.getUsername());

        OtpScheduleObj findingResetOtp = checkResetOtp(nguoiDung, rpRequest.getOtp());
        // mã đúng rồi mới so với mật khẩu đang dùng; trùng thì trừ một lượt của mã
        chanTrungMatKhauDangDung(findingResetOtp, nguoiDung, rpRequest.getPassword());

        // Xoá OTP khỏi bộ nhớ đệm trước khi đổi MK: remove() là nguyên tử nên mỗi mã
        // chỉ dùng được 1 lần,
        // request đồng thời dùng cùng mã (hoặc mã vừa bị huỷ do nhập sai quá số lần) sẽ
        // bị từ chối
        if (!GlobalCache.OTP_SCHEDULE_OBJS.remove(findingResetOtp)) {
            throw resetOtpExpired(ThongDiep.of(KHOA_RESET_OTP_INVALID));
        }

        // sau khi thoả mãn các dk trên thì cho phép đặt lại MK. Mật khẩu do chính chủ đặt (đã chứng minh qua email) nên
        // gỡ luôn cờ phải đổi mật khẩu tạm, và hủy liên kết đặt mật khẩu còn mở (không để liên kết cũ ghi đè mật khẩu này)
        nguoiDung.setMatKhauHash(passwordEncoder.encode(rpRequest.getPassword()));
        nguoiDung.setMustChangePassword(false);
        nguoiDungRepository.save(nguoiDung);
        lienKetDatMatKhauService.huyConMo(nguoiDung.getId(), Instant.now());
        // đã chứng minh quyền sở hữu qua mã gửi email: gỡ khoá do nhập sai mật khẩu cũ
        loginRateLimiter.recordSuccess(null, nguoiDung.getId());
        // M4 (gửi sau commit, không chứa mật khẩu)
        emailNghiepVuService.guiDaDoiMatKhau(nguoiDung, CachDoiMatKhau.DAT_LAI_BANG_MA, Instant.now());
        nhatKyBaoMatService.ghiSauCommit(IHanhDong.dat_lai_mat_khau, ITable.nguoi_dung, nguoiDung.getId(),
                nguoiDung.getId(), "Đặt lại bằng mã gửi qua email");

        // Đặt lại mật khẩu bằng mã = đăng xuất mọi thiết bị: thu hồi toàn bộ phiên của tài khoản (ngoài claim "cv" đã
        // chặn token cũ) để danh sách thiết bị không còn phiên treo. Làm sau commit: lỡ rollback thì không thu hồi oan.
        thuHoiTatCaSauCommit(nguoiDung.getId(), "đặt lại mật khẩu");

        return ResponseEntity.ok(
                ResponseData.<String>builder()
                        .status(HttpStatus.OK.value())
                        .data("Success")
                        .message("Success")
                        .build()

        );
    }

    // Không tìm thấy / bị khoá / không mang vai trò nhân sự -> cùng lỗi "mã không tồn tại hoặc đã hết hạn"
    // (không lộ tài khoản có tồn tại)
    private NguoiDung findUserForPasswordReset(String username) {
        return resolveAccount(username)
                .filter(NguoiDung::duocDangNhap)
                .orElseThrow(() -> resetOtpExpired(ThongDiep.of(KHOA_RESET_OTP_INVALID)));
    }

    /**
     * Kiểm tra OTP đặt lại mật khẩu của người dùng (không xoá mã khi đúng). Lỗi trả
     * kèm data.code để FE xử lý:
     * RESET_OTP_WRONG (sai, còn lượt thử) / RESET_OTP_EXPIRED (không có, hết hạn
     * hoặc đã huỷ -> phải gửi lại mã).
     */
    private OtpScheduleObj checkResetOtp(NguoiDung nguoiDung, String otp) {
        // tìm otp của người dùng có tồn tại trong danh sách OTP đã gửi hay ko
        OtpScheduleObj findingResetOtp = GlobalCache.OTP_SCHEDULE_OBJS.stream()
                .filter(otpScheduleObj -> isResetOtpOf(otpScheduleObj, nguoiDung.getEmail()))
                .findFirst()
                .orElseThrow(() -> resetOtpExpired(ThongDiep.of(KHOA_RESET_OTP_INVALID)));

        // kiểm tra otp còn hạn hay không(trong vòng 5p)
        if (Instant.now().isAfter(findingResetOtp.getCreatedAt().plusSeconds(RESET_OTP_TTL_SECONDS))) {
            GlobalCache.OTP_SCHEDULE_OBJS.remove(findingResetOtp);
            throw resetOtpExpired(ThongDiep.of(KHOA_RESET_OTP_INVALID));
        }

        // So mã và đếm lần sai trong khóa của chính mã (như Cổng nhà cung cấp). Không khóa thì gửi hàng trăm yêu cầu
        // cùng lúc: mọi yêu cầu đã lấy được mã trước khi lần sai thứ 5 hủy nó vẫn được so tiếp, thử được quá 5 lần.
        synchronized (findingResetOtp) {
            // Mã đã bị hủy trong lúc yêu cầu này chờ khóa: sai đủ lần, đã dùng để đặt mật khẩu, hoặc có mã mới thay
            if (findingResetOtp.getFailedAttempts().get() >= RESET_OTP_MAX_FAILED_ATTEMPTS
                    || !GlobalCache.OTP_SCHEDULE_OBJS.contains(findingResetOtp)) {
                GlobalCache.OTP_SCHEDULE_OBJS.remove(findingResetOtp);
                throw resetOtpExpired(ThongDiep.of(KHOA_RESET_OTP_INVALID));
            }
            if (!maKhop(findingResetOtp.getOtp(), otp)) {
                // nhập sai quá số lần cho phép thì huỷ mã, buộc yêu cầu mã mới (chống dò mã 6 số)
                int failed = findingResetOtp.getFailedAttempts().incrementAndGet();
                if (failed >= RESET_OTP_MAX_FAILED_ATTEMPTS) {
                    GlobalCache.OTP_SCHEDULE_OBJS.remove(findingResetOtp);
                    throw resetOtpExpired(ThongDiep.of("heThong.nhapSaiMaXacNhanQuaNhieu", RESET_OTP_MAX_FAILED_ATTEMPTS));
                }
                int remaining = RESET_OTP_MAX_FAILED_ATTEMPTS - failed;
                throw new CommonException(ThongDiep.of("heThong.maXacNhanSaiConLan", remaining),
                        HttpStatus.BAD_REQUEST,
                        Map.of("code", RESET_OTP_WRONG_CODE, "remainingAttempts", remaining));
            }
        }
        return findingResetOtp;
    }

    /**
     * Quên mật khẩu: không cho đặt lại đúng mật khẩu đang dùng (chốt 27/11/2026). Hộp Đổi mật khẩu chặn việc này
     * bằng cách so với ô Mật khẩu hiện tại; ở đây người dùng không gõ mật khẩu cũ nên so mật khẩu mới với bản băm
     * đang lưu.
     * <p>
     * Câu "phải khác mật khẩu đang dùng" xác nhận luôn rằng chuỗi vừa gõ CHÍNH LÀ mật khẩu đang dùng. Ai chiếm được
     * email nhận mã có thể gõ thử nhiều lần để dò ra mật khẩu cũ, rồi đem đi thử ở nơi khác nếu chủ tài khoản dùng
     * chung mật khẩu. Nên:
     * <ul>
     *   <li>chỉ kiểm sau khi mã đã đúng: người không có mã không bao giờ thấy câu này;</li>
     *   <li>mỗi lần trùng tính là một lần sai của chính mã, chung {@link #RESET_OTP_MAX_FAILED_ATTEMPTS} lượt với
     *       lần nhập sai mã; hết lượt thì hủy mã, phải gửi mã mới qua email (có giới hạn gửi lại);</li>
     *   <li>kiểm lại mã còn dùng được và so mật khẩu trong khóa của chính mã, như {@link #checkResetOtp}: gửi nhiều
     *       yêu cầu cùng lúc cũng không so được quá số lượt.</li>
     * </ul>
     * Luồng đặt mật khẩu qua liên kết không cần kiểm: lúc tạo liên kết (tài khoản mới, quản trị viên cấp lại) máy chủ
     * đã thay mật khẩu bằng chuỗi ngẫu nhiên không ai biết, nên không còn mật khẩu cũ nào để trùng.
     */
    private void chanTrungMatKhauDangDung(OtpScheduleObj ma, NguoiDung nguoiDung, String matKhauMoi) {
        synchronized (ma) {
            // mã đã bị hủy trong lúc chờ khóa: hết lượt, đã dùng để đặt mật khẩu, hoặc có mã mới thay
            if (ma.getFailedAttempts().get() >= RESET_OTP_MAX_FAILED_ATTEMPTS
                    || !GlobalCache.OTP_SCHEDULE_OBJS.contains(ma)) {
                GlobalCache.OTP_SCHEDULE_OBJS.remove(ma);
                throw resetOtpExpired(ThongDiep.of(KHOA_RESET_OTP_INVALID));
            }
            if (!passwordEncoder.matches(matKhauMoi, nguoiDung.getMatKhauHash())) return;

            int daSai = ma.getFailedAttempts().incrementAndGet();
            if (daSai >= RESET_OTP_MAX_FAILED_ATTEMPTS) {
                GlobalCache.OTP_SCHEDULE_OBJS.remove(ma);
                // mã trả RESET_OTP_EXPIRED: giao diện đưa về bước nhập mã để gửi mã mới
                throw resetOtpExpired(ThongDiep.of("heThong.thuQuaNhieuLanMaDaHuy", RESET_OTP_MAX_FAILED_ATTEMPTS));
            }
            int conLai = RESET_OTP_MAX_FAILED_ATTEMPTS - daSai;
            // mã riêng để giao diện hiện lỗi dưới ô Mật khẩu mới, giữ nguyên bước và mã đang nhập
            throw new CommonException(ThongDiep.of("heThong.matKhauMoiTrungMatKhauCu", conLai),
                    HttpStatus.BAD_REQUEST,
                    Map.of("code", RESET_MAT_KHAU_TRUNG_CU_CODE, "remainingAttempts", conLai));
        }
    }

    /** So mã trong thời gian không đổi: thời gian phản hồi không lộ mã nhập đúng được mấy chữ số đầu. */
    private static boolean maKhop(String maDung, String maNhap) {
        return maNhap != null
                && MessageDigest.isEqual(maDung.getBytes(StandardCharsets.UTF_8), maNhap.getBytes(StandardCharsets.UTF_8));
    }

    private static CommonException resetOtpExpired(ThongDiep message) {
        return new CommonException(message, HttpStatus.BAD_REQUEST, Map.of("code", RESET_OTP_EXPIRED_CODE));
    }

    public Page<NguoiDung> getUserListByAdmin(Pageable pageable) {
        return nguoiDungRepository.findAll(pageable);
    }

    public NguoiDung getDetailByAdmin(Integer id) {
        if (id == null) {
            throw new CommonException(ThongDiep.of("heThong.maNguoiDungTrong"));
        }

        NguoiDungAuthInfo currentUser = com.dev.backend.config.SecurityContextHolder.getUser();
        if (currentUser != null && currentUser.getId() != null) {
            boolean isAdmin = currentUser.getVaiTro() != null
                    && currentUser.getVaiTro().contains(IRoleType.quan_tri_vien);
            if (!isAdmin && !currentUser.getId().equals(id)) {
                throw new CommonException(ThongDiep.of("heThong.khongDuocXemNguoiKhac"));
            }
        }

        NguoiDung nguoiDung = nguoiDungRepository.findById(id)
                .orElseThrow(() -> new CommonException(ThongDiep.of("heThong.nguoiDungKhongTimThay")));

        // Lấy danh sách phân quyền kho
        List<PhanQuyenNguoiDungKho> dsPhanQuyen = phanQuyenNguoiDungKhoService.findByNguoiDungIdAndActive(id);

        // Gán danh sách này vào trường @Transient vừa tạo
        if (dsPhanQuyen != null) {
            nguoiDung.setKhoPhuTrach(dsPhanQuyen);
        }

        return nguoiDung;
    }

    @Transactional
    public NguoiDung toggleStatusByAdmin(Integer userId) {

        // lay current id
        Integer currentUserId = null;

        Authentication authentication = SecurityContextHolder
                .getContext()
                .getAuthentication();

        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            Object userIdClaim = jwt.getClaim("id");
            if (userIdClaim != null) {
                currentUserId = Integer.valueOf(userIdClaim.toString());
            }
        }
        // Hệ thống xác thực bằng AuthInterceptor (không qua Spring Security) nên lấy người đang đăng nhập từ context riêng
        NguoiDungAuthInfo contextUser = com.dev.backend.config.SecurityContextHolder.getUser();
        if (currentUserId == null && contextUser != null) {
            currentUserId = contextUser.getId();
        }

        // lay id bi thao tac
        NguoiDung nguoiDung = nguoiDungRepository.findById(userId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("heThong.nguoiDungKhongTimThay")));

        // chan tu khoa
        if (nguoiDung.getId().equals(currentUserId)) {
            throw new CommonException(ThongDiep.of("heThong.khongTuKhoaChinhMinh"));
        }

        // toggle trang thai
        if (nguoiDung.getTrangThai() != null && nguoiDung.getTrangThai() == 1) {
            nguoiDung.setTrangThai(0);
        } else {
            nguoiDung.setTrangThai(1);
        }

        nguoiDung.setNgayCapNhat(Instant.now());

        NguoiDung daLuu = nguoiDungRepository.save(nguoiDung);
        nhatKyBaoMatService.ghiSauCommit(
                daLuu.getTrangThai() == 1 ? IHanhDong.mo_khoa_tai_khoan : IHanhDong.khoa_tai_khoan,
                ITable.nguoi_dung, daLuu.getId(), currentUserId, null);
        return daLuu;
    }

    @Transactional
    public NguoiDung createInternalUserByAdmin(NguoiDungCreating request) {
        String vaiTro = vaiTroTaiKhoanMoi(request.getVaiTro());
        if (request.getTenDangNhap() == null || request.getTenDangNhap().isBlank()) {
            throw new CommonException(ThongDiep.of("heThong.tenDangNhapTrong"));
        }
        String tenDangNhap = request.getTenDangNhap().trim();
        validateTenDangNhap(tenDangNhap);
        if (nguoiDungRepository.existsByTenDangNhap(tenDangNhap)) {
            throw new CommonException(ThongDiep.of("heThong.tenDangNhapDaTonTai"));
        }
        // Họ tên không bắt buộc ở API (trống thì dùng tên đăng nhập); có nhập thì phải đúng luật
        String hoTen = HoTen.chuanHoa(request.getHoTen());
        String loiHoTen = hoTen.isEmpty() ? null : HoTen.loi(request.getHoTen());
        if (loiHoTen != null) {
            throw new CommonException(loiHoTen);
        }

        if (request.getEmail() == null || request.getEmail().isBlank()) {
            throw new CommonException(ThongDiep.of("heThong.emailTrongKhiTaoTaiKhoan"));
        }
        String email = request.getEmail().trim();
        validateEmail(email);
        if (nguoiDungRepository.existsByEmail(email)) {
            throw new CommonException(ThongDiep.of("heThong.emailDaTonTai"));
        }

        // SĐT tùy chọn: blank -> null; có giá trị thì phải đúng định dạng rồi mới kiểm tra trùng
        String soDienThoai = normalizePhone(request.getSoDienThoai());
        validatePhone(soDienThoai);
        if (soDienThoai != null && nguoiDungRepository.existsBySoDienThoai(soDienThoai)) {
            throw new CommonException(ThongDiep.of("heThong.soDienThoaiDaTonTai"));
        }

        // Vai trò làm theo kho (mọi vai trò nhân sự trừ Quản trị viên, như PhanQuyenNguoiDungServiceImpl.lamViecTheoKho)
        // phải có nơi làm việc ngay khi tạo: không có kho thì đăng nhập vào không làm được gì
        boolean lamTheoKho = !IRoleType.quan_tri_vien.equals(vaiTro);
        if (lamTheoKho && request.getKhoId() == null) {
            throw new CommonException(ThongDiep.of("heThong.chonNoiLamViec"));
        }

        NguoiDung nguoiDung = new NguoiDung();
        nguoiDung.setTenDangNhap(tenDangNhap);
        nguoiDung.setEmail(email);
        // họ tên trống thì dùng tên đăng nhập (email không ra "Xin chào ,")
        nguoiDung.setHoTen(hoTen.isEmpty() ? tenDangNhap : hoTen);
        nguoiDung.setSoDienThoai(soDienThoai);
        nguoiDung.setVaiTro(vaiTro);
        nguoiDung.setTrangThai(1);
        // Chưa có mật khẩu dùng được (chuỗi ngẫu nhiên không ai biết): người dùng tự đặt qua liên kết trong E2.
        // Cờ bật = "chưa đặt mật khẩu riêng"; đặt qua liên kết hoặc Quên mật khẩu thì cờ tắt.
        nguoiDung.setMatKhauHash(passwordEncoder.encode(matKhauKhongAiBiet()));
        nguoiDung.setMustChangePassword(true);

        NguoiDung saved = create(nguoiDung);

        NguoiDungAuthInfo quanTri = com.dev.backend.config.SecurityContextHolder.getUser();
        Integer quanTriId = quanTri == null ? null : quanTri.getId();
        LienKetDatMatKhauService.LienKetMoi lienKet = lienKetDatMatKhauService.tao(saved.getId(),
                LienKetDatMatKhauService.TAO_TAI_KHOAN, quanTriId, Instant.now());
        // E2: gửi sau commit (lỗi trùng khóa lúc commit thì không gửi cho tài khoản không tồn tại)
        emailNghiepVuService.guiTaiKhoanMoi(saved, lienKet.ma(), lienKet.hetHanLuc());
        nhatKyBaoMatService.ghiSauCommit(IHanhDong.tao_tai_khoan, ITable.nguoi_dung, saved.getId(),
                quanTriId, "Vai trò " + vaiTro);

        // Làm cuối cùng: kho ngừng hoạt động / kho ảo thì báo lỗi, cả giao dịch hoàn tác (email, nhật ký chỉ chạy sau commit)
        if (lamTheoKho) {
            phanQuyenNguoiDungService.phanKhoTaiKhoanMoi(saved.getId(), vaiTro, request.getKhoId());
        }

        return saved;
    }

    // Vai trò của tài khoản mới: để trống thì là Nhân viên kho (mặc định của popup Thêm người dùng).
    // Chỉ nhận vai trò nhân sự; khách hàng không phải người dùng hệ thống, "all" chỉ dùng trong @RequireAuth.
    private static String vaiTroTaiKhoanMoi(String vaiTro) {
        if (vaiTro == null || vaiTro.isBlank()) {
            return IRoleType.nhan_vien_kho;
        }
        String ma = vaiTro.trim();
        if (!IRoleType.laNoiBo(ma)) {
            throw new CommonException(ThongDiep.of("heThong.vaiTroKhongHopLe"));
        }
        return ma;
    }

    @Transactional
    public ResponseEntity<ResponseData<String>> changePassword(ChangePasswordRequest changePass) {
        // validate trước khi chạm tới passwordEncoder (tránh encode/matches null ->
        // 500)
        if (changePass.getCurrentPassword() == null || changePass.getCurrentPassword().isBlank()) {
            throw new CommonException(ThongDiep.of("heThong.matKhauHienTaiTrong"));
        }
        // kiểm mật khẩu mới TRƯỚC khi so mật khẩu hiện tại: không để lỗi này xác nhận ngầm mật khẩu hiện tại đúng.
        String matKhauMoi = changePass.getNewPassword();
        kiemMatKhauMoi(matKhauMoi);
        if (matKhauMoi.equals(changePass.getCurrentPassword())) {
            throw new CommonException(ThongDiep.of("heThong.matKhauMoiTrungHienTai"));
        }

        // lấy user từ context đăng nhập (token), không tin tưởng id từ frontend;
        // dùng id trong token thay vì email (email có thể đã bị thay đổi -> stale)
        NguoiDung nguoiDung = getCurrentUserFromContext();

        // Dùng chung bộ đếm sai với đăng nhập (cùng một mật khẩu bị dò): token bị lộ cũng không đoán mãi được
        throwIfPasswordLocked(loginRateLimiter.tryAcquire(null, nguoiDung.getId()), true);
        // so khớp mật khẩu hiện tại với hash trong DB (so sánh chính xác, không trim)
        if (!passwordEncoder.matches(changePass.getCurrentPassword(), nguoiDung.getMatKhauHash())) {
            throw new CommonException(ThongDiep.of("heThong.matKhauHienTaiSai"));
        }
        loginRateLimiter.recordSuccess(null, nguoiDung.getId());

        // chỉ encode mật khẩu mới sau khi đã validate
        nguoiDung.setMatKhauHash(passwordEncoder.encode(matKhauMoi));
        nguoiDung.setMustChangePassword(false);

        update(nguoiDung.getId(), nguoiDung);
        // liên kết đặt mật khẩu còn mở (vd. quản trị viên vừa gửi) không được ghi đè mật khẩu vừa đổi
        lienKetDatMatKhauService.huyConMo(nguoiDung.getId(), Instant.now());
        // M4 (gửi sau commit, không chứa mật khẩu)
        emailNghiepVuService.guiDaDoiMatKhau(nguoiDung, CachDoiMatKhau.DOI_KHI_DA_DANG_NHAP, Instant.now());
        nhatKyBaoMatService.ghiSauCommit(IHanhDong.doi_mat_khau, ITable.nguoi_dung, nguoiDung.getId(),
                nguoiDung.getId(), null);

        // Đổi mật khẩu thu hồi mọi token cũ qua claim "cv" (kể cả token đang dùng) -> cấp token mới cho phiên HIỆN TẠI
        // (giữ nguyên sid) để FE lưu lại, không bị đăng xuất. Việc đụng bảng phien_dang_nhap làm SAU KHI commit đổi
        // mật khẩu (afterCommit) để nếu giao dịch này rollback thì không lỡ thu hồi phiên thiết bị khác:
        //   - gia hạn het_han_luc của phiên hiện tại cho KHỚP hạn token mới (24h), tránh bị đá ra theo hạn cũ;
        //   - thu hồi các phiên khác để danh sách thiết bị phản ánh đúng.
        // Token cũ không có sid: cấp lại token không sid như trước, và thu hồi TẤT CẢ phiên (dọn phiên treo của thiết bị khác).
        final String sid = currentSid();
        final Integer userId = nguoiDung.getId();
        final Instant hetHanMoi = Instant.now().plus(PHIEN_TTL);
        chaySauCommit(() -> {
            try {
                if (sid != null) {
                    phienDangNhapService.giaHanPhien(sid, hetHanMoi);
                    phienDangNhapService.thuHoiCacPhienKhac(userId, sid);
                } else {
                    phienDangNhapService.thuHoiTatCa(userId);
                }
            } catch (Exception e) {
                logger.warn("Không cập nhật được phiên sau đổi mật khẩu (user {}): {}", userId, e.getMessage());
            }
        });
        return ResponseEntity.ok(
                ResponseData.<String>builder()
                        .status(HttpStatus.OK.value())
                        .data(issueTokenGiuPhien(nguoiDung, sid))
                        .message(ThongDiep.dich("heThong.doiMatKhauThanhCong"))
                        .build());
    }

    // Mật khẩu không ai biết (32 byte ngẫu nhiên): tài khoản chưa đăng nhập được cho tới khi đặt mật khẩu qua liên kết
    private static String matKhauKhongAiBiet() {
        byte[] bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Quản trị viên cấp lại mật khẩu (chốt 01/11/2026, Đ2): mật khẩu cũ mất hiệu lực ngay, mọi thiết bị bị đăng xuất,
     * người dùng đặt mật khẩu mới qua liên kết dùng một lần trong E3. Không tự cấp lại cho chính mình.
     */
    @Transactional
    public void resetPasswordRandomByAdmin(Integer userId) {
        NguoiDung nguoiDung = nguoiDungRepository.findById(userId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("heThong.nguoiDungKhongTimThay")));

        NguoiDungAuthInfo quanTri = com.dev.backend.config.SecurityContextHolder.getUser();
        Integer quanTriId = quanTri == null ? null : quanTri.getId();
        if (quanTriId != null && quanTriId.equals(nguoiDung.getId())) {
            throw new CommonException(ThongDiep.of("heThong.khongGuiLienKetChoChinhMinh"));
        }
        // tài khoản không mang vai trò nhân sự không dùng được hệ thống (trang đặt mật khẩu cũng từ chối liên kết)
        if (!IRoleType.laNoiBo(nguoiDung.getVaiTro())) {
            throw new CommonException(ThongDiep.of("heThong.khongPhaiTaiKhoanNhanSu"));
        }
        if (nguoiDung.getEmail() == null || nguoiDung.getEmail().isBlank()) {
            throw new CommonException(ThongDiep.of("heThong.nguoiDungChuaCoEmail"));
        }

        Instant luc = Instant.now();
        // Đổi mật khẩu băm: token cũ bị thu hồi qua claim "cv" ở request kế tiếp
        nguoiDung.setMatKhauHash(passwordEncoder.encode(matKhauKhongAiBiet()));
        nguoiDung.setMustChangePassword(true);
        nguoiDung.setNgayCapNhat(luc);
        nguoiDungRepository.save(nguoiDung);
        // quản trị viên cấp lại mật khẩu: gỡ khoá do nhập sai (cách duy nhất để gỡ khoá mà không chờ hết hạn)
        loginRateLimiter.recordSuccess(null, nguoiDung.getId());

        LienKetDatMatKhauService.LienKetMoi lienKet = lienKetDatMatKhauService.tao(nguoiDung.getId(),
                LienKetDatMatKhauService.CAP_LAI, quanTriId, luc);
        // E3 gửi sau commit; không gửi M4 (đã có E3)
        emailNghiepVuService.guiCapLaiMatKhau(nguoiDung, lienKet.ma(), luc, lienKet.hetHanLuc());
        nhatKyBaoMatService.ghiSauCommit(IHanhDong.dat_lai_mat_khau, ITable.nguoi_dung, nguoiDung.getId(),
                quanTriId, "Quản trị viên gửi liên kết đặt lại mật khẩu qua email");
        // danh sách thiết bị không còn phiên treo (token cũ đã hết hiệu lực vì mật khẩu đổi)
        thuHoiTatCaSauCommit(nguoiDung.getId(), "cấp lại mật khẩu");
    }

    // ===== Đặt mật khẩu qua liên kết trong email (trang /set-password, không cần đăng nhập) =====

    /** Trang Đặt mật khẩu mở ra: kiểm liên kết, trả tài khoản + hạn. Không tiêu mã (máy quét link mở thử cũng không sao). */
    public ResponseEntity<ResponseData<LienKetMatKhauDto>> kiemTraLienKetMatKhau(KiemTraLienKetMatKhauRequest request) {
        LienKetDatMatKhau lienKet = lienKetDatMatKhauService.timConHieuLuc(request == null ? null : request.getMa(),
                Instant.now());
        NguoiDung nguoiDung = chuLienKet(lienKet);
        return ResponseEntity.ok(ResponseData.<LienKetMatKhauDto>builder()
                .status(HttpStatus.OK.value())
                .data(LienKetMatKhauDto.builder()
                        .tenDangNhap(nguoiDung.getTenDangNhap())
                        .hoTen(nguoiDung.getHoTen())
                        .email(nguoiDung.getEmail())
                        .mucDich(lienKet.getMucDich())
                        .hetHanLuc(lienKet.getHetHanLuc())
                        .dangKhoa(!Integer.valueOf(1).equals(nguoiDung.getTrangThai()))
                        .build())
                .message("Success")
                .build());
    }

    /**
     * Đặt mật khẩu bằng liên kết: dùng một lần (khóa dòng liên kết tới hết giao dịch), gỡ cờ phải đổi mật khẩu, đăng
     * xuất mọi thiết bị, gửi M4 (trừ lần đặt đầu của tài khoản mới). Mật khẩu kiểm theo utils/MatKhau như Quên mật
     * khẩu và Đổi mật khẩu.
     */
    @Transactional
    public ResponseEntity<ResponseData<String>> datMatKhauQuaLienKet(DatMatKhauQuaLienKetRequest request) {
        String matKhau = request == null ? null : request.getMatKhauMoi();
        // kiểm mật khẩu trước khi đụng tới liên kết: nhập sai thì liên kết vẫn còn nguyên
        kiemMatKhauMoi(matKhau);

        Instant luc = Instant.now();
        // Khóa dòng liên kết: request khác cùng mã (hoặc quản trị viên đang gửi liên kết mới) chờ tới khi giao dịch này
        // xong rồi mới đọc, nên thấy đúng "đã dùng" / "đã thay"
        LienKetDatMatKhau lienKet = lienKetDatMatKhauService.khoaDeDung(request.getMa(), luc);
        NguoiDung nguoiDung = chuLienKet(lienKet);
        lienKet.setDaDungLuc(luc);

        nguoiDung.setMatKhauHash(passwordEncoder.encode(matKhau));
        nguoiDung.setMustChangePassword(false);
        nguoiDungRepository.save(nguoiDung);
        lienKetDatMatKhauService.huyConMo(nguoiDung.getId(), luc);
        // đã chứng minh quyền sở hữu email: gỡ khoá do nhập sai
        loginRateLimiter.recordSuccess(null, nguoiDung.getId());
        boolean lanDau = LienKetDatMatKhauService.TAO_TAI_KHOAN.equals(lienKet.getMucDich());
        // Tài khoản mới chưa từng có mật khẩu của người dùng: thư "Mật khẩu đã được đổi" ngay sau khi tự đặt là thừa
        if (!lanDau) {
            emailNghiepVuService.guiDaDoiMatKhau(nguoiDung, CachDoiMatKhau.DAT_QUA_LIEN_KET, luc);
        }
        nhatKyBaoMatService.ghiSauCommit(IHanhDong.dat_lai_mat_khau, ITable.nguoi_dung, nguoiDung.getId(),
                nguoiDung.getId(), lanDau ? "Đặt mật khẩu lần đầu qua liên kết email" : "Đặt lại mật khẩu qua liên kết email");
        thuHoiTatCaSauCommit(nguoiDung.getId(), "đặt mật khẩu qua liên kết");

        return ResponseEntity.ok(ResponseData.<String>builder()
                .status(HttpStatus.OK.value())
                .data(nguoiDung.getTenDangNhap())
                .message(ThongDiep.dich("heThong.daDatMatKhau"))
                .build());
    }

    // Tài khoản của liên kết: không còn, hoặc không mang vai trò nhân sự thì coi như liên kết không đúng
    private NguoiDung chuLienKet(LienKetDatMatKhau lienKet) {
        return nguoiDungRepository.findById(lienKet.getNguoiDungId())
                .filter(nd -> IRoleType.laNoiBo(nd.getVaiTro()))
                .orElseThrow(() -> new LoiCoMaException(HttpStatus.BAD_REQUEST, MaLoi.LIEN_KET_KHONG_HOP_LE,
                        ThongDiep.of("heThong.lienKetKhongHopLe")));
    }
}
