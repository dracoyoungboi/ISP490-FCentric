package com.dev.backend.services.impl.entities;

import com.dev.backend.i18n.DichCauDaLuu;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.dto.request.DayChonLienKetRequest;
import com.dev.backend.dto.request.LayDonHangKenhRequest;
import com.dev.backend.dto.response.customize.DayChonLienKetResultDto;
import com.dev.backend.dto.response.customize.DayThayDoiDirtyResultDto;
import com.dev.backend.dto.response.customize.DayTonResultDto;
import com.dev.backend.dto.response.customize.DongBoNgayDto;
import com.dev.backend.dto.response.customize.DongBoTatCaDto;
import com.dev.backend.dto.response.customize.LayDonResultDto;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.exception.customize.LoiCoMaException;
import com.dev.backend.services.KenhBanHangDongBoService;
import jakarta.annotation.PreDestroy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * "Đồng bộ ngay" của một kênh chạy nền: đẩy tồn theo quy tắc đã lưu rồi lấy đơn 24 giờ qua.
 * Giao diện hỏi tiến độ mỗi giây thay vì giữ một request 30–45 giây.
 * Tiến độ giữ trong bộ nhớ theo kênh (khởi động lại máy chủ thì mất, SKU đã đẩy vẫn lưu);
 * mỗi kênh chỉ một đợt chạy cùng lúc, bấm lần nữa trả về đợt đang chạy.
 */
@Service
@Slf4j
public class DongBoNgayService {

    public static final String DANG_CHAY = "dang_chay";
    public static final String XONG = "xong";
    public static final String LOI = "loi";
    public static final String DA_DUNG = "da_dung";

    public static final String DOC_SAN_PHAM = "doc_san_pham";
    public static final String CAP_NHAT_SAN_PHAM = "cap_nhat_san_pham";
    public static final String DAY_TON = "day_ton";
    public static final String LAY_DON = "lay_don";

    /** Danh sách SKU lỗi trả về giao diện tối đa bấy nhiêu dòng; đủ số đếm nằm ở soLoi */
    static final int TOI_DA_DS_LOI = 50;
    /** Khoảng lấy đơn của đồng bộ tay, giống nút cũ */
    static final Duration KHOANG_LAY_DON = Duration.ofHours(24);
    /** Lý do hiện cho người dùng khi lỗi không rõ (không lộ chi tiết kỹ thuật) */
    static final String LOI_MAY_CHU = "Máy chủ gặp lỗi khi đồng bộ, vui lòng thử lại";
    /** Kênh đang có đợt đẩy tồn khác (thường là JOB-03 tự động) thì chờ tối đa bấy lâu rồi mới đẩy */
    static final Duration CHO_KENH_RANH_TOI_DA = Duration.ofMinutes(5);

    private final KenhBanHangDongBoService dongBoService;
    private final Executor luong;
    private final Clock dongHo;
    /** Bọc cả đợt trong một phiên JPA (như request HTTP có open-in-view) để đọc được quan hệ LAZY của dòng liên kết */
    private final Consumer<Runnable> phienJpa;
    private final Map<String, Phien> phienTheoKenh = new ConcurrentHashMap<>();

    @Autowired
    public DongBoNgayService(KenhBanHangDongBoService dongBoService, EntityManagerFactory emf) {
        this(dongBoService, taoLuong(), Clock.systemUTC(), viec -> chayTrongPhienJpa(emf, viec));
    }

    DongBoNgayService(KenhBanHangDongBoService dongBoService, Executor luong, Clock dongHo, Consumer<Runnable> phienJpa) {
        this.dongBoService = dongBoService;
        this.luong = luong;
        this.dongHo = dongHo;
        this.phienJpa = phienJpa;
    }

    /** Bắt đầu một đợt; kênh đang có đợt chạy thì trả đợt đó, không tạo đợt thứ hai. */
    public DongBoNgayDto batDau(String maKenh) {
        return batDau(maKenh, false);
    }

    /**
     * Khởi chạy đợt đồng bộ tay trên luồng nền riêng (mỗi kênh tối đa 1 đợt chạy cùng lúc):
     * kiểm tra kết nối -> lưu phiếu theo dõi `Phien` vào RAM -> đẩy vào ThreadPool rồi trả ngay DTO để FE poll mỗi 1 giây.
     */
    public DongBoNgayDto batDau(String maKenh, boolean epDayToanBo) {
        String ma = chuanHoaMa(maKenh);
        // Kiểm tra trước khi lập phiếu theo dõi, để mã kênh không có thật không nằm lại trong bộ nhớ
        if (!dongBoService.coKenh(ma)) {
            throw new CommonException(ThongDiep.of("kenhBan.khongTimThayKenhBanHang", ma), HttpStatus.NOT_FOUND, null);
        }
        // Kênh chưa kết nối (hoặc vừa ngắt) thì báo ngay, không mở đợt chỉ để thất bại ở bước đầu
        dongBoService.kiemTraDaKetNoi(ma);
        NguoiDungAuthInfo nguoi = SecurityContextHolder.getUser();
        Integer khoId = SecurityContextHolder.getKhoId();
        Phien moi = new Phien(ma, nguoi != null ? nguoi.getHoTen() : null, dongHo, epDayToanBo);
        Phien phien = phienTheoKenh.compute(ma, (k, cu) -> cu != null && cu.dangChay() ? cu : moi);
        if (phien != moi) {
            return phien.chup();
        }
        try {
            luong.execute(() -> chay(moi, nguoi, khoId));
        } catch (RejectedExecutionException e) {
            moi.ketThuc(LOI, "Máy chủ đang tắt, chưa chạy được đồng bộ", null);
        }
        return moi.chup();
    }

    /**
     * Đồng bộ chọn lọc cho danh sách SKU đã chọn:
     * - TON hoặc GIA với <= 5 SKU hợp lệ: chạy đồng bộ ngay và trả danh sách dòng đã cập nhật.
     * - > 5 SKU hoặc THONG_TIN_ANH / TRON_BO: chạy nền qua phiên dùng chung để không chặn HTTP request.
     */
    public DayChonLienKetResultDto dayChon(String maKenh, DayChonLienKetRequest request) {
        String ma = chuanHoaMa(maKenh);
        DayChonLienKetResultDto tomTat = dongBoService.xacThucVaTomTatDayChon(ma, request);
        String pv = tomTat.getPhamVi();
        int soHopLe = Math.max(0, tomTat.getTongYeuCau() - tomTat.getSoBoQuaNgung());
        if (soHopLe == 0) {
            return tomTat;
        }
        Phien dangChay = phienTheoKenh.get(ma);
        if (dangChay != null && dangChay.dangChay()) {
            return DayChonLienKetResultDto.builder()
                    .chayNen(true)
                    .phienNen(dangChay.chup())
                    .phamVi(pv)
                    .tongYeuCau(tomTat.getTongYeuCau())
                    .soBoQuaNgung(tomTat.getSoBoQuaNgung())
                    .soSanPhamCha(tomTat.getSoSanPhamCha())
                    .build();
        }
        boolean chayNhanh = ("TON".equals(pv) || "GIA".equals(pv)) && soHopLe <= 5;
        if (chayNhanh) {
            return dongBoService.thucThiDayChonLienKet(
                    ma,
                    request.getLienKetIds(),
                    pv,
                    KenhBanHangDongBoService.TheoDoiDayTon.KHONG_THEO_DOI);
        }
        DongBoNgayDto phienDto = batDauChonLoc(ma, request.getLienKetIds(), pv);
        return DayChonLienKetResultDto.builder()
                .chayNen(true)
                .phienNen(phienDto)
                .phamVi(pv)
                .tongYeuCau(tomTat.getTongYeuCau())
                .soBoQuaNgung(tomTat.getSoBoQuaNgung())
                .soSanPhamCha(tomTat.getSoSanPhamCha())
                .build();
    }

    /** Khởi chạy phiên đồng bộ chọn lọc trên luồng nền, dùng chung khóa phiên theo kênh. */
    public DongBoNgayDto batDauChonLoc(String maKenh, List<Integer> lienKetIds, String phamVi) {
        String ma = chuanHoaMa(maKenh);
        if (!dongBoService.coKenh(ma)) {
            throw new CommonException(ThongDiep.of("kenhBan.khongTimThayKenhBanHang", ma), HttpStatus.NOT_FOUND, null);
        }
        dongBoService.kiemTraDaKetNoi(ma);
        NguoiDungAuthInfo nguoi = SecurityContextHolder.getUser();
        Integer khoId = SecurityContextHolder.getKhoId();
        List<Integer> idsCopy = lienKetIds != null ? List.copyOf(lienKetIds) : List.of();
        Phien moi = new Phien(ma, nguoi != null ? nguoi.getHoTen() : null, dongHo, false, idsCopy, phamVi);
        Phien phien = phienTheoKenh.compute(ma, (k, cu) -> cu != null && cu.dangChay() ? cu : moi);
        if (phien != moi) {
            return phien.chup();
        }
        try {
            luong.execute(() -> chay(moi, nguoi, khoId));
        } catch (RejectedExecutionException e) {
            moi.ketThuc(LOI, "Máy chủ đang tắt, chưa chạy được đồng bộ", null);
        }
        return moi.chup();
    }

    /** Đợt gần nhất của kênh (đang chạy hoặc đã xong); null nếu chưa có đợt nào từ khi máy chủ khởi động. */
    public DongBoNgayDto hienTai(String maKenh) {
        Phien phien = phienTheoKenh.get(chuanHoaMa(maKenh));
        return phien != null ? phien.chup() : null;
    }

    /** Yêu cầu dừng: đợt dừng sau SKU đang đẩy và bỏ bước lấy đơn. */
    public DongBoNgayDto dung(String maKenh) {
        Phien phien = phienTheoKenh.get(chuanHoaMa(maKenh));
        if (phien == null) {
            return null;
        }
        phien.yeuCauDung();
        return phien.chup();
    }

    /**
     * Khởi chạy song song không chặn đợt đồng bộ ngay cho tất cả các kênh đang sẵn sàng
     * (bỏ qua kênh đang tạm ngưng tự động do sự cố); mỗi kênh cô lập lỗi riêng và tái sử dụng phiên đang chạy.
     */
    public DongBoTatCaDto batDauTatCa() {
        List<String> sanSang = dongBoService.layDanhSachMaKenhSanSangDongBo();
        List<String> tamNgung = dongBoService.layDanhSachMaKenhTamNgung();
        Map<String, DongBoNgayDto> phienMap = new java.util.LinkedHashMap<>();
        if (sanSang != null) {
            for (String ma : sanSang) {
                try {
                    DongBoNgayDto dto = batDau(ma, false);
                    if (dto != null) {
                        phienMap.put(dto.getMaKenh() != null ? dto.getMaKenh() : ma, dto);
                    }
                } catch (Exception e) {
                    log.warn("[Đồng bộ tất cả] Không thể khởi chạy đồng bộ kênh {}: {}", ma, e.getMessage());
                    phienMap.put(ma, DongBoNgayDto.builder()
                            .maKenh(ma)
                            .trangThai(LOI)
                            .loi(DichCauDaLuu.dich(thongDiepLoi(e)))
                            .build());
                }
            }
        }
        return tongHopTatCa(phienMap, tamNgung);
    }

    /** Ảnh chụp tổng hợp tiến độ các đợt đồng bộ gần nhất trên mọi kênh. */
    public DongBoTatCaDto hienTaiTatCa() {
        Map<String, DongBoNgayDto> phienMap = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Phien> entry : phienTheoKenh.entrySet()) {
            if (entry.getValue() != null) {
                phienMap.put(entry.getKey(), entry.getValue().chup());
            }
        }
        return tongHopTatCa(phienMap, dongBoService.layDanhSachMaKenhTamNgung());
    }

    private static DongBoTatCaDto tongHopTatCa(Map<String, DongBoNgayDto> phienMap, List<String> tamNgung) {
        int dangChay = 0;
        int xong = 0;
        int loi = 0;
        for (DongBoNgayDto dto : phienMap.values()) {
            if (dto == null) continue;
            if (DANG_CHAY.equals(dto.getTrangThai())) {
                dangChay++;
            } else if (LOI.equals(dto.getTrangThai())) {
                loi++;
            } else {
                xong++;
            }
        }
        return DongBoTatCaDto.builder()
                .dangChay(dangChay > 0)
                .tongKenh(phienMap.size())
                .kenhDangChay(dangChay)
                .kenhXong(xong)
                .kenhLoi(loi)
                .kenhBoQuaTamNgung(tamNgung != null ? tamNgung : List.of())
                .phienTheoKenh(phienMap)
                .build();
    }

    @PreDestroy
    void dungKhiTatMay() {
        phienTheoKenh.values().forEach(Phien::yeuCauDung);
        if (luong instanceof ExecutorService es) {
            es.shutdown();
        }
    }

    void chay(Phien phien, NguoiDungAuthInfo nguoi, Integer khoId) {
        // Nhật ký kênh ghi đúng người bấm
        SecurityContextHolder.setUser(nguoi);
        SecurityContextHolder.setKhoId(khoId);
        try {
            phienJpa.accept(() -> chayCacBuoc(phien));
        } catch (Exception e) {
            log.warn("[Đồng bộ ngay] Kênh {} dừng vì lỗi: {}", phien.maKenh, e.getMessage(), e);
            phien.ketThuc(LOI, thongDiepLoi(e), null);
        } finally {
            // Lỗi nặng (Error) không vào catch trên và vẫn được ném tiếp; đợt phải kết thúc ở đây,
            // nếu không sẽ kẹt "đang chạy" và mọi lần bấm sau chỉ trả lại đợt kẹt tới khi khởi động lại máy chủ.
            phien.ketThuc(LOI, LOI_MAY_CHU, null);
            SecurityContextHolder.clear();
        }
    }

    // Chạy tuần tự 4 pha trong một phiên JPA mở sẵn:
    // Bước 1: kiểm tra kết nối -> Bước 2: đẩy SP dirty (thông tin/giá/ảnh) -> Bước 3: đẩy tồn Delta -> Bước 4: kéo đơn 24h + đối soát
    private void chayCacBuoc(Phien phien) {
        dongBoService.kiemTraDaKetNoi(phien.maKenh);
        if (phien.canDung()) {
            phien.ketThuc(DA_DUNG, null, null);
            return;
        }
        if (phien.lienKetIds != null) {
            DayChonLienKetResultDto kq = dongBoService.thucThiDayChonLienKet(
                    phien.maKenh, phien.lienKetIds, phien.phamVi, phien);
            if (kq != null && kq.getLoiKenh() != null) {
                phien.ketThuc(LOI, kq.getLoiKenh(), null);
                return;
            }
            if (phien.canDung()) {
                phien.ketThuc(DA_DUNG, null, null);
                return;
            }
            phien.ketThuc(XONG, null, 0);
            return;
        }

        DayThayDoiDirtyResultDto dirtyKq = dongBoService.dayThayDoiSanPhamDirty(phien.maKenh, phien);
        phien.hoanTatCapNhatSanPham(dirtyKq);
        if (dirtyKq != null && dirtyKq.getLoiKenh() != null) {
            phien.ketThuc(LOI, dirtyKq.getLoiKenh(), null);
            return;
        }
        if (phien.canDung()) {
            phien.ketThuc(DA_DUNG, null, null);
            return;
        }

        DayTonResultDto ton = dongBoService.dayTonTheoQuyTacDaLuu(phien.maKenh, phien);
        if (ton.getLoiKenh() != null) {
            phien.ketThuc(LOI, ton.getLoiKenh(), ton.getSoChuaDay());
            return;
        }
        if (phien.canDung()) {
            phien.ketThuc(DA_DUNG, null, ton.getSoChuaDay());
            return;
        }
        phien.sangLayDon();
        Instant den = dongHo.instant();
        LayDonResultDto don = dongBoService.layDonHang(phien.maKenh,
                new LayDonHangKenhRequest(den.minus(KHOANG_LAY_DON).toString(), den.toString()));
        phien.xong(don != null ? don.getSoDonMoi() : 0);
    }

    private static String thongDiepLoi(Exception e) {
        // Lỗi nghiệp vụ (kể cả lỗi có mã, vd. không cấp lại được khóa) có câu viết cho người dùng
        boolean loiNghiepVu = e instanceof CommonException || e instanceof LoiCoMaException;
        if (loiNghiepVu && e.getMessage() != null && !e.getMessage().isBlank()) {
            return e.getMessage();
        }
        return LOI_MAY_CHU;
    }

    private static String chuanHoaMa(String maKenh) {
        if (maKenh == null || maKenh.isBlank()) {
            throw new CommonException(ThongDiep.of("kenhBan.maKenhTrong"), HttpStatus.BAD_REQUEST, null);
        }
        return maKenh.trim().toUpperCase(Locale.ROOT);
    }

    private static ExecutorService taoLuong() {
        AtomicInteger dem = new AtomicInteger();
        return Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "dong-bo-ngay-" + dem.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    /** Mở một EntityManager cho luồng nền suốt đợt, giống OpenEntityManagerInViewInterceptor của request HTTP. */
    public static void chayTrongPhienJpa(EntityManagerFactory emf, Runnable viec) {
        if (TransactionSynchronizationManager.hasResource(emf)) {
            viec.run();
            return;
        }
        EntityManager em = emf.createEntityManager();
        TransactionSynchronizationManager.bindResource(emf, new EntityManagerHolder(em));
        try {
            viec.run();
        } finally {
            TransactionSynchronizationManager.unbindResource(emf);
            EntityManagerFactoryUtils.closeEntityManager(em);
        }
    }

    /** Một đợt đồng bộ tay; nhận tiến độ từ vòng đẩy tồn và chụp lại cho giao diện. */
    static final class Phien implements KenhBanHangDongBoService.TheoDoiDayTon {
        final String maPhien = UUID.randomUUID().toString();
        final String maKenh;
        final String nguoiBam;
        final boolean epDayToanBo;
        final List<Integer> lienKetIds;
        final String phamVi;
        private final Clock dongHo;
        private final Instant batDau;

        private String trangThai = DANG_CHAY;
        private String giaiDoan = DOC_SAN_PHAM;
        private Integer tongSpCapNhat;
        private int daXuLyCapNhat;
        private int soCapNhatThongTin;
        private int soCapNhatGia;
        private int soLoiCapNhat;
        private final List<DongBoNgayDto.LoiSkuDto> dsLoiCapNhat = new ArrayList<>();
        private Integer tongSku;
        private int daXuLy;
        private int soThanhCong;
        private int soLoi;
        private int soBoQuaKhongDoi;
        private Integer soChuaDay;
        private String skuDangDay;
        private Integer soDonMoi;
        private String loi;
        private volatile boolean yeuCauDung;
        private Instant batDauDayTon;
        private Instant ketThucDayTon;
        private Instant thoiDiemKetThuc;
        private final List<DongBoNgayDto.LoiSkuDto> dsLoi = new ArrayList<>();

        Phien(String maKenh, String nguoiBam, Clock dongHo, boolean epDayToanBo) {
            this(maKenh, nguoiBam, dongHo, epDayToanBo, null, null);
        }

        Phien(String maKenh, String nguoiBam, Clock dongHo, boolean epDayToanBo, List<Integer> lienKetIds, String phamVi) {
            this.maKenh = maKenh;
            this.nguoiBam = nguoiBam;
            this.dongHo = dongHo;
            this.epDayToanBo = epDayToanBo;
            this.lienKetIds = lienKetIds;
            this.phamVi = phamVi;
            this.batDau = dongHo.instant();
        }

        @Override
        public synchronized void batDauCapNhatSanPham(int tongSpDirty) {
            giaiDoan = CAP_NHAT_SAN_PHAM;
            tongSpCapNhat = Math.max(0, tongSpDirty);
        }

        @Override
        public synchronized void dangCapNhatSanPham(String tenHoacMa) {
            skuDangDay = tenHoacMa;
        }

        @Override
        public synchronized void daCapNhatSanPham(int thongTinOk, int giaOk, List<DongBoNgayDto.LoiSkuDto> loiMoi) {
            daXuLyCapNhat++;
            soCapNhatThongTin += Math.max(0, thongTinOk);
            soCapNhatGia += Math.max(0, giaOk);
            if (loiMoi != null && !loiMoi.isEmpty()) {
                soLoiCapNhat += loiMoi.size();
                for (DongBoNgayDto.LoiSkuDto l : loiMoi) {
                    if (dsLoiCapNhat.size() >= TOI_DA_DS_LOI) break;
                    dsLoiCapNhat.add(l);
                }
            }
        }

        synchronized void hoanTatCapNhatSanPham(DayThayDoiDirtyResultDto kq) {
            if (tongSpCapNhat == null) {
                tongSpCapNhat = kq != null ? Math.max(0, kq.getTongSanPham()) : 0;
            }
            if (kq != null) {
                if (kq.getLoiKenh() != null && kq.getTongSanPham() > 0 && DOC_SAN_PHAM.equals(giaiDoan)) {
                    giaiDoan = CAP_NHAT_SAN_PHAM;
                }
                if (daXuLyCapNhat == 0) {
                    daXuLyCapNhat = Math.max(0, kq.getDaXuLySanPham());
                    soCapNhatThongTin = Math.max(0, kq.getSoCapNhatThongTin());
                    soCapNhatGia = Math.max(0, kq.getSoCapNhatGia());
                    soLoiCapNhat = Math.max(0, kq.getSoLoiCapNhat());
                    if (kq.getDsLoi() != null) {
                        for (DongBoNgayDto.LoiSkuDto l : kq.getDsLoi()) {
                            if (dsLoiCapNhat.size() >= TOI_DA_DS_LOI) break;
                            dsLoiCapNhat.add(l);
                        }
                    }
                    if (daXuLyCapNhat > 0 || soCapNhatThongTin > 0 || soCapNhatGia > 0 || soLoiCapNhat > 0) {
                        giaiDoan = CAP_NHAT_SAN_PHAM;
                    }
                }
            }
            skuDangDay = null;
        }

        @Override
        public synchronized void batDauDay(int tong) {
            giaiDoan = DAY_TON;
            tongSku = tong;
            batDauDayTon = dongHo.instant();
        }

        @Override
        public synchronized void dangDay(String maSku) {
            skuDangDay = maSku;
        }

        @Override
        public synchronized void daDay(String maSku, String tenSku, boolean thanhCong, String lyDo) {
            daXuLy++;
            if (thanhCong) {
                soThanhCong++;
                return;
            }
            soLoi++;
            if (dsLoi.size() < TOI_DA_DS_LOI) {
                dsLoi.add(DongBoNgayDto.LoiSkuDto.builder().maSku(maSku).tenSku(tenSku).lyDo(lyDo).build());
            }
        }

        @Override
        public boolean canDung() {
            return yeuCauDung;
        }

        /** Người bấm đang chờ kết quả: chờ đợt đẩy tồn khác của kênh xong thay vì báo lỗi ngay */
        @Override
        public Duration choKenhRanhToiDa() {
            return CHO_KENH_RANH_TOI_DA;
        }

        /** Đồng bộ tay luôn thử lại ngay SKU đang lỗi, không chờ backoff 60 phút của job định kỳ */
        @Override
        public boolean boQuaBackoffLoi() {
            return true;
        }

        @Override
        public boolean epDayToanBo() {
            return epDayToanBo;
        }

        @Override
        public synchronized void daBoQuaKhongDoi(int soSkuKhongDoi) {
            this.soBoQuaKhongDoi += Math.max(0, soSkuKhongDoi);
        }

        synchronized void yeuCauDung() {
            if (DANG_CHAY.equals(trangThai)) {
                yeuCauDung = true;
            }
        }

        synchronized boolean dangChay() {
            return DANG_CHAY.equals(trangThai);
        }

        synchronized void sangLayDon() {
            dongBuocDayTon();
            giaiDoan = LAY_DON;
            skuDangDay = null;
        }

        synchronized void xong(int soDon) {
            if (!dangChay()) return;
            soDonMoi = soDon;
            ketThuc(XONG, null, 0);
        }

        /** Chỉ đợt đang chạy mới kết thúc được; gọi lần hai không đổi kết quả. */
        synchronized void ketThuc(String ketQua, String lyDo, Integer chuaDay) {
            if (!dangChay()) return;
            dongBuocDayTon();
            trangThai = ketQua;
            loi = lyDo;
            soChuaDay = chuaDay;
            skuDangDay = null;
            thoiDiemKetThuc = dongHo.instant();
        }

        private void dongBuocDayTon() {
            if (batDauDayTon != null && ketThucDayTon == null) {
                ketThucDayTon = dongHo.instant();
            }
        }

        synchronized DongBoNgayDto chup() {
            Instant bayGio = dongHo.instant();
            Instant mocCuoi = thoiDiemKetThuc != null ? thoiDiemKetThuc : bayGio;
            Long dayTonMs = batDauDayTon == null ? null
                    : Duration.between(batDauDayTon, ketThucDayTon != null ? ketThucDayTon : bayGio).toMillis();
            return DongBoNgayDto.builder()
                    .maPhien(maPhien)
                    .maKenh(maKenh)
                    .trangThai(trangThai)
                    .giaiDoan(giaiDoan)
                    .tongSpCapNhat(tongSpCapNhat)
                    .daXuLyCapNhat(daXuLyCapNhat)
                    .soCapNhatThongTin(soCapNhatThongTin)
                    .soCapNhatGia(soCapNhatGia)
                    .soLoiCapNhat(soLoiCapNhat)
                    .dsLoiCapNhat(dsLoiCapNhat.stream().map(Phien::dichLyDo).toList())
                    .tongSku(tongSku)
                    .daXuLy(daXuLy)
                    .soThanhCong(soThanhCong)
                    .soLoi(soLoi)
                    .soBoQuaKhongDoi(soBoQuaKhongDoi)
                    .epDayToanBo(epDayToanBo)
                    .soChuaDay(soChuaDay)
                    .skuDangDay(skuDangDay)
                    .soDonMoi(soDonMoi)
                    // Câu lỗi giữ tiếng Việt trong phiên; dịch lúc trả về theo ngôn ngữ người xem (chup gọi trong request)
                    .loi(DichCauDaLuu.dich(loi))
                    .yeuCauDung(yeuCauDung)
                    .nguoiBam(nguoiBam)
                    .batDau(batDau)
                    .ketThuc(thoiDiemKetThuc)
                    .daChayMs(Duration.between(batDau, mocCuoi).toMillis())
                    .dayTonDaChayMs(dayTonMs)
                    .dsLoi(dsLoi.stream().map(Phien::dichLyDo).toList())
                    .build();
        }

        /** Dòng lỗi SKU với lý do theo ngôn ngữ người xem; bản trong phiên giữ tiếng Việt (tạo dòng mới khi dịch). */
        private static DongBoNgayDto.LoiSkuDto dichLyDo(DongBoNgayDto.LoiSkuDto dong) {
            String lyDo = DichCauDaLuu.dich(dong.getLyDo());
            if (lyDo == null || lyDo.equals(dong.getLyDo())) return dong;
            return DongBoNgayDto.LoiSkuDto.builder().maSku(dong.getMaSku()).tenSku(dong.getTenSku()).lyDo(lyDo).build();
        }
    }
}
