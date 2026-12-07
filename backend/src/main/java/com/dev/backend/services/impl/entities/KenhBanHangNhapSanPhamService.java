package com.dev.backend.services.impl.entities;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.variables.IHanhDong;
import com.dev.backend.constant.variables.ITable;
import com.dev.backend.dto.request.CapNhatTuSanRequest;
import com.dev.backend.dto.request.NhapSanPhamTuSanRequest;
import com.dev.backend.dto.response.customize.CapNhatTuSanResultDto;
import com.dev.backend.dto.response.customize.NhapSanPhamTuSanResultDto;
import com.dev.backend.dto.response.customize.SanPhamSanChuaLienKetDto;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.entities.*;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.i18n.LoiTrangThaiException;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.repository.*;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;

/**
 * Dịch vụ xử lý bước 2 khi tải sản phẩm từ sàn:
 * - Gợi ý khớp hoặc đánh dấu tạo mới thuộc tính (màu sắc, kích cỡ, chất liệu) ở bước xem trước.
 * - Tạo sản phẩm, biến thể, thuộc tính còn thiếu và liên kết kênh an toàn trong giao dịch ngắn.
 * - Cập nhật chọn lọc tên hoặc giá từ sàn về dữ liệu gốc FCentric.
 */
@Service
@Slf4j
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class KenhBanHangNhapSanPhamService {

    static final String MAU_MAC_DINH = "Mặc định";
    static final String SIZE_MAC_DINH = "Freesize";
    static final String CHAT_LIEU_MAC_DINH = "Khác";
    static final String MA_MAU_HEX_MAC_DINH = "#64748B";

    KenhBanHangRepository kenhBanHangRepository;
    SanPhamQuanAoRepository sanPhamQuanAoRepository;
    BienTheSanPhamRepository bienTheSanPhamRepository;
    TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository;
    MauSacRepository mauSacRepository;
    SizeRepository sizeRepository;
    ChatLieuRepository chatLieuRepository;
    DanhMucQuanAoRepository danhMucQuanAoRepository;

    @NonFinal
    @Autowired(required = false)
    LichSuThayDoiService lichSuThayDoiService;

    @NonFinal
    @Autowired(required = false)
    NguoiDungRepository nguoiDungRepository;

    /** Chuẩn hóa tên thuộc tính để so khớp không phân biệt dấu, hoa thường và khoảng trắng thừa. */
    public static String chuanHoaTenThuocTinh(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim().replace('đ', 'd').replace('Đ', 'D');
        String decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return decomposed.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /** Bổ sung gợi ý khớp thuộc tính có sẵn trong FCentric hoặc gắn cờ tạo mới cho bước xem trước. */
    public void boSungGoiYThuocTinh(List<SanPhamSanChuaLienKetDto> ds) {
        if (ds == null || ds.isEmpty()) return;

        Map<String, MauSac> mauTheoTen = taiBanDoMauSac();
        Map<String, Size> sizeTheoTen = taiBanDoSize();
        Map<String, ChatLieu> chatLieuTheoTen = taiBanDoChatLieu();

        for (SanPhamSanChuaLienKetDto sp : ds) {
            if (sp == null || sp.getBienThes() == null) continue;
            for (SanPhamSanChuaLienKetDto.BienTheSanChuaLienKetDto bt : sp.getBienThes()) {
                if (bt == null) continue;
                String tenMau = fallback(bt.getMauSac(), MAU_MAC_DINH);
                String tenSize = fallback(bt.getKichCo(), SIZE_MAC_DINH);
                String tenChatLieu = fallback(bt.getChatLieu(), CHAT_LIEU_MAC_DINH);

                bt.setMauSac(tenMau);
                bt.setKichCo(tenSize);
                bt.setChatLieu(tenChatLieu);

                MauSac mau = mauTheoTen.get(chuanHoaTenThuocTinh(tenMau));
                Size size = sizeTheoTen.get(chuanHoaTenThuocTinh(tenSize));
                ChatLieu chatLieu = chatLieuTheoTen.get(chuanHoaTenThuocTinh(tenChatLieu));

                bt.setMauSacGoiYId(mau != null ? mau.getId() : null);
                bt.setTaoMoiMauSac(mau == null);
                bt.setKichCoGoiYId(size != null ? size.getId() : null);
                bt.setTaoMoiKichCo(size == null);
                bt.setChatLieuGoiYId(chatLieu != null ? chatLieu.getId() : null);
                bt.setTaoMoiChatLieu(chatLieu == null);
            }
        }
    }

    /** Tạo mới sản phẩm/biến thể/thuộc tính từ danh sách đã duyệt ở bước xem trước và liên kết ngay với kênh. */
    @Transactional(rollbackFor = Exception.class)
    public NhapSanPhamTuSanResultDto nhapSanPhamTuSan(String maKenh, NhapSanPhamTuSanRequest request) {
        KenhBanHang kenh = layKenhHoatDong(maKenh);
        List<NhapSanPhamTuSanRequest.MucSanPhamNhap> items = request != null && request.getSanPhams() != null
                ? request.getSanPhams()
                : List.of();
        if (items.isEmpty()) {
            return NhapSanPhamTuSanResultDto.builder().danhSachThuocTinhMoi(List.of()).build();
        }

        DanhMucQuanAo danhMucMacDinh = timDanhMucHopLe(request.getDanhMucId());
        String chatLieuMacDinhChung = fallback(request.getChatLieuMacDinh(), CHAT_LIEU_MAC_DINH);

        Map<Integer, MauSac> mauTheoId = new HashMap<>();
        Map<String, MauSac> mauTheoTen = new HashMap<>();
        Set<String> maMauDaDung = new HashSet<>();
        for (MauSac m : Optional.ofNullable(mauSacRepository.findAll()).orElse(List.of())) {
            if (m.getId() != null) mauTheoId.put(m.getId(), m);
            putIfKeyNonBlank(mauTheoTen, chuanHoaTenThuocTinh(m.getTenMau()), m);
            putIfKeyNonBlank(mauTheoTen, chuanHoaTenThuocTinh(m.getMaMau()), m);
            if (m.getMaMau() != null) maMauDaDung.add(m.getMaMau().toUpperCase(Locale.ROOT));
        }

        Map<Integer, Size> sizeTheoId = new HashMap<>();
        Map<String, Size> sizeTheoTen = new HashMap<>();
        Set<String> maSizeDaDung = new HashSet<>();
        for (Size s : Optional.ofNullable(sizeRepository.findAll()).orElse(List.of())) {
            if (s.getId() != null) sizeTheoId.put(s.getId(), s);
            putIfKeyNonBlank(sizeTheoTen, chuanHoaTenThuocTinh(s.getTenSize()), s);
            putIfKeyNonBlank(sizeTheoTen, chuanHoaTenThuocTinh(s.getMaSize()), s);
            if (s.getMaSize() != null) maSizeDaDung.add(s.getMaSize().toUpperCase(Locale.ROOT));
        }

        Map<Integer, ChatLieu> chatLieuTheoId = new HashMap<>();
        Map<String, ChatLieu> chatLieuTheoTen = new HashMap<>();
        Set<String> maChatLieuDaDung = new HashSet<>();
        for (ChatLieu c : Optional.ofNullable(chatLieuRepository.findAll()).orElse(List.of())) {
            if (c.getId() != null) chatLieuTheoId.put(c.getId(), c);
            putIfKeyNonBlank(chatLieuTheoTen, chuanHoaTenThuocTinh(c.getTenChatLieu()), c);
            putIfKeyNonBlank(chatLieuTheoTen, chuanHoaTenThuocTinh(c.getMaChatLieu()), c);
            if (c.getMaChatLieu() != null) maChatLieuDaDung.add(c.getMaChatLieu().toUpperCase(Locale.ROOT));
        }

        int soSpTaoMoi = 0;
        int soBtTaoMoi = 0;
        int soLkTaoMoi = 0;
        int soMauMoi = 0;
        int soSizeMoi = 0;
        int soChatLieuMoi = 0;
        int soBoQua = 0;
        List<String> thuocTinhMoi = new ArrayList<>();
        Instant now = Instant.now();

        for (NhapSanPhamTuSanRequest.MucSanPhamNhap mucSp : items) {
            if (mucSp == null || mucSp.getBienThes() == null || mucSp.getBienThes().isEmpty()) {
                soBoQua++;
                continue;
            }
            DanhMucQuanAo danhMucSp = mucSp.getDanhMucId() != null
                    ? timDanhMucTheoIdHoacMacDinh(mucSp.getDanhMucId(), danhMucMacDinh)
                    : danhMucMacDinh;

            SanPhamQuanAo sanPhamCha = timSanPhamChaDaCoTheoBienThe(mucSp.getBienThes());
            if (sanPhamCha == null) {
                BigDecimal giaMacDinh = mucSp.getBienThes().stream()
                        .map(NhapSanPhamTuSanRequest.MucBienTheNhap::getGiaBan)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse(BigDecimal.ZERO);
                String tenSp = clamp(fallback(mucSp.getTenSanPham(), "Sản phẩm từ " + kenh.getTenKenh()), 200);
                String maSp = taoMaDuyNhat(
                        "SP-SAN-" + slugCode(tenSp, 18),
                        50,
                        code -> sanPhamQuanAoRepository.findSanPhamQuanAoByMaSanPham(code).isPresent());
                sanPhamCha = sanPhamQuanAoRepository.save(SanPhamQuanAo.builder()
                        .maSanPham(maSp)
                        .tenSanPham(tenSp)
                        .donViTinh(SanPhamQuanAo.DON_VI_TINH_MAC_DINH)
                        .danhMuc(danhMucSp)
                        .moTa(mucSp.getMoTa())
                        .giaVonMacDinh(BigDecimal.ZERO)
                        .giaBanMacDinh(giaMacDinh.max(BigDecimal.ZERO))
                        .mucTonToiThieu(0)
                        .trangThai(1)
                        .ngayTao(now)
                        .build());
                soSpTaoMoi++;
            }

            for (NhapSanPhamTuSanRequest.MucBienTheNhap mucBt : mucSp.getBienThes()) {
                if (mucBt == null || isBlank(mucBt.getMaSanPhamKenh())) {
                    soBoQua++;
                    continue;
                }
                String skuCandidate = !isBlank(mucBt.getMaSkuSan()) ? mucBt.getMaSkuSan().trim() : null;
                BienTheSanPham bienThe = skuCandidate != null
                        ? bienTheSanPhamRepository.findByMaSkuIgnoreCase(clamp(skuCandidate, 100)).orElse(null)
                        : null;

                if (bienThe == null) {
                    MauSac mauSac = resolveHoacTaoMauSac(mucBt, mauTheoId, mauTheoTen, maMauDaDung, now);
                    if (mauSac.getId() == null || !mauTheoId.containsKey(mauSac.getId())) {
                        mauSac = mauSacRepository.save(mauSac);
                        if (mauSac.getId() != null) mauTheoId.put(mauSac.getId(), mauSac);
                        putIfKeyNonBlank(mauTheoTen, chuanHoaTenThuocTinh(mauSac.getTenMau()), mauSac);
                        soMauMoi++;
                        thuocTinhMoi.add("Màu sắc: " + mauSac.getTenMau());
                    }

                    Size size = resolveHoacTaoSize(mucBt, sizeTheoId, sizeTheoTen, maSizeDaDung, now);
                    if (size.getId() == null || !sizeTheoId.containsKey(size.getId())) {
                        size = sizeRepository.save(size);
                        if (size.getId() != null) sizeTheoId.put(size.getId(), size);
                        putIfKeyNonBlank(sizeTheoTen, chuanHoaTenThuocTinh(size.getTenSize()), size);
                        soSizeMoi++;
                        thuocTinhMoi.add("Kích cỡ: " + size.getTenSize());
                    }

                    ChatLieu chatLieu = resolveHoacTaoChatLieu(mucBt, chatLieuMacDinhChung, chatLieuTheoId, chatLieuTheoTen, maChatLieuDaDung, now);
                    if (chatLieu.getId() == null || !chatLieuTheoId.containsKey(chatLieu.getId())) {
                        chatLieu = chatLieuRepository.save(chatLieu);
                        if (chatLieu.getId() != null) chatLieuTheoId.put(chatLieu.getId(), chatLieu);
                        putIfKeyNonBlank(chatLieuTheoTen, chuanHoaTenThuocTinh(chatLieu.getTenChatLieu()), chatLieu);
                        soChatLieuMoi++;
                        thuocTinhMoi.add("Chất liệu: " + chatLieu.getTenChatLieu());
                    }

                    String maSku = chonHoacSinhMaSku(skuCandidate, mucBt.getMaSanPhamKenh());
                    BigDecimal giaBan = mucBt.getGiaBan() != null && mucBt.getGiaBan().compareTo(BigDecimal.ZERO) >= 0
                            ? mucBt.getGiaBan()
                            : BigDecimal.ZERO;
                    bienThe = bienTheSanPhamRepository.save(BienTheSanPham.builder()
                            .sanPham(sanPhamCha)
                            .mauSac(mauSac)
                            .size(size)
                            .chatLieu(chatLieu)
                            .maSku(maSku)
                            .giaVon(BigDecimal.ZERO)
                            .giaBan(giaBan)
                            .trangThai(1)
                            .ngayTao(now)
                            .build());
                    soBtTaoMoi++;
                }

                final BienTheSanPham bienTheLienKet = bienThe;
                TrangThaiDongBoSanPham mapping = trangThaiDongBoSanPhamRepository
                        .findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), bienTheLienKet.getId())
                        .orElseGet(() -> TrangThaiDongBoSanPham.builder()
                                .kenhBanHang(kenh)
                                .bienTheSanPham(bienTheLienKet)
                                .build());
                boolean laLienKetMoi = mapping.getId() == null;
                mapping.setMaSanPhamKenh(mucBt.getMaSanPhamKenh().trim());
                if (mucBt.getGiaBan() != null && mucBt.getGiaBan().compareTo(BigDecimal.ZERO) >= 0) {
                    mapping.setGiaBanSan(mucBt.getGiaBan());
                }
                mapping.setChoPhepDongBo(true);
                mapping.setTrangThaiDongBo("thanh_cong");
                mapping.setChiTietLoi(null);
                mapping.setNgayDongBoCuoi(now);
                trangThaiDongBoSanPhamRepository.save(mapping);
                if (laLienKetMoi) {
                    soLkTaoMoi++;
                }
            }
        }

        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_san_pham,
                String.format("Nhập sản phẩm từ %s: %d sản phẩm, %d phân loại, %d liên kết mới",
                        kenh.getMaKenh(), soSpTaoMoi, soBtTaoMoi, soLkTaoMoi));

        return NhapSanPhamTuSanResultDto.builder()
                .soSanPhamTaoMoi(soSpTaoMoi)
                .soBienTheTaoMoi(soBtTaoMoi)
                .soLienKetTaoMoi(soLkTaoMoi)
                .soMauSacTaoMoi(soMauMoi)
                .soKichCoTaoMoi(soSizeMoi)
                .soChatLieuTaoMoi(soChatLieuMoi)
                .danhSachThuocTinhMoi(thuocTinhMoi)
                .soBoQua(soBoQua)
                .build();
    }

    /** Cập nhật chọn lọc tên sản phẩm và/hoặc giá bán từ sàn về dữ liệu gốc FCentric cho các SKU đã liên kết. */
    @Transactional(rollbackFor = Exception.class)
    public CapNhatTuSanResultDto capNhatTuSan(String maKenh, CapNhatTuSanRequest request) {
        KenhBanHang kenh = layKenhHoatDong(maKenh);
        List<CapNhatTuSanRequest.MucCapNhatTuSan> mucs = request != null && request.getMucs() != null
                ? request.getMucs()
                : List.of();
        if (mucs.isEmpty()) {
            return CapNhatTuSanResultDto.builder().build();
        }

        Set<Integer> sanPhamDaCapNhatIds = new HashSet<>();
        int soBienTheCapNhat = 0;

        for (CapNhatTuSanRequest.MucCapNhatTuSan muc : mucs) {
            if (muc == null || muc.getLienKetId() == null) continue;
            TrangThaiDongBoSanPham mapping = trangThaiDongBoSanPhamRepository.findById(muc.getLienKetId())
                    .orElseThrow(() -> new CommonException(
                            ThongDiep.of("kenhBan.lienKetKhongThuocKenh", kenh.getMaKenh()),
                            HttpStatus.BAD_REQUEST, null));
            if (mapping.getKenhBanHang() == null || !Objects.equals(mapping.getKenhBanHang().getId(), kenh.getId())) {
                throw new CommonException(
                        ThongDiep.of("kenhBan.lienKetKhongThuocKenh", kenh.getMaKenh()),
                        HttpStatus.BAD_REQUEST, null);
            }
            BienTheSanPham bt = mapping.getBienTheSanPham();
            if (bt == null) continue;

            if (muc.isCapNhatTen() && !isBlank(muc.getTenMoi()) && bt.getSanPham() != null) {
                SanPhamQuanAo sp = bt.getSanPham();
                sp.setTenSanPham(clamp(muc.getTenMoi().trim(), 200));
                sanPhamQuanAoRepository.save(sp);
                if (sp.getId() != null) {
                    sanPhamDaCapNhatIds.add(sp.getId());
                } else {
                    sanPhamDaCapNhatIds.add(System.identityHashCode(sp));
                }
            }
            if (muc.isCapNhatGia() && muc.getGiaMoi() != null && muc.getGiaMoi().compareTo(BigDecimal.ZERO) >= 0) {
                bt.setGiaBan(muc.getGiaMoi());
                bienTheSanPhamRepository.save(bt);
                mapping.setGiaBanSan(muc.getGiaMoi());
                mapping.setNgayDongBoCuoi(Instant.now());
                trangThaiDongBoSanPhamRepository.save(mapping);
                soBienTheCapNhat++;
            }
        }

        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_san_pham,
                String.format("Cập nhật từ %s về FCentric: %d sản phẩm, %d biến thể",
                        kenh.getMaKenh(), sanPhamDaCapNhatIds.size(), soBienTheCapNhat));

        return CapNhatTuSanResultDto.builder()
                .soSanPhamCapNhat(sanPhamDaCapNhatIds.size())
                .soBienTheCapNhat(soBienTheCapNhat)
                .build();
    }

    private KenhBanHang layKenhHoatDong(String maKenh) {
        String key = maKenh != null ? maKenh.trim().toUpperCase(Locale.ROOT) : "";
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(key)
                .orElseGet(() -> maKenh != null ? kenhBanHangRepository.findByMaKenh(maKenh.trim()).orElse(null) : null);
        if (kenh == null || !Integer.valueOf(1).equals(kenh.getTrangThai())) {
            throw new LoiTrangThaiException(ThongDiep.of("kenhBan.kenhChuaKetNoi", maKenh));
        }
        return kenh;
    }

    private DanhMucQuanAo timDanhMucHopLe(Integer danhMucId) {
        if (danhMucId != null) {
            Optional<DanhMucQuanAo> byId = danhMucQuanAoRepository.findById(danhMucId);
            if (byId.isPresent()) return byId.get();
        }
        List<DanhMucQuanAo> all = Optional.ofNullable(danhMucQuanAoRepository.findAll()).orElse(List.of());
        return all.stream()
                .filter(dm -> Integer.valueOf(1).equals(dm.getTrangThai()))
                .findFirst()
                .or(() -> all.stream().findFirst())
                .orElseThrow(() -> new LoiTrangThaiException(ThongDiep.of("kenhBan.khongCoDanhMucDeNhapSanPham")));
    }

    private DanhMucQuanAo timDanhMucTheoIdHoacMacDinh(Integer danhMucId, DanhMucQuanAo fallback) {
        if (danhMucId == null) return fallback;
        return danhMucQuanAoRepository.findById(danhMucId).orElse(fallback);
    }

    private SanPhamQuanAo timSanPhamChaDaCoTheoBienThe(List<NhapSanPhamTuSanRequest.MucBienTheNhap> bienThes) {
        for (NhapSanPhamTuSanRequest.MucBienTheNhap btReq : bienThes) {
            if (btReq == null || isBlank(btReq.getMaSkuSan())) continue;
            Optional<BienTheSanPham> existing = bienTheSanPhamRepository.findByMaSkuIgnoreCase(clamp(btReq.getMaSkuSan().trim(), 100));
            if (existing.isPresent() && existing.get().getSanPham() != null) {
                return existing.get().getSanPham();
            }
        }
        return null;
    }

    private MauSac resolveHoacTaoMauSac(
            NhapSanPhamTuSanRequest.MucBienTheNhap mucBt,
            Map<Integer, MauSac> mauTheoId,
            Map<String, MauSac> mauTheoTen,
            Set<String> maMauDaDung,
            Instant now) {
        if (mucBt.getMauSacId() != null && mauTheoId.containsKey(mucBt.getMauSacId())) {
            return mauTheoId.get(mucBt.getMauSacId());
        }
        String ten = clamp(fallback(mucBt.getTenMauSac(), MAU_MAC_DINH), 100);
        MauSac existing = mauTheoTen.get(chuanHoaTenThuocTinh(ten));
        if (existing != null) return existing;

        String ma = taoMaTrongTap("MAU-" + slugCode(ten, 20), 50, maMauDaDung);
        return MauSac.builder()
                .maMau(ma)
                .tenMau(ten)
                .maMauHex(MA_MAU_HEX_MAC_DINH)
                .ngayTao(now)
                .build();
    }

    private Size resolveHoacTaoSize(
            NhapSanPhamTuSanRequest.MucBienTheNhap mucBt,
            Map<Integer, Size> sizeTheoId,
            Map<String, Size> sizeTheoTen,
            Set<String> maSizeDaDung,
            Instant now) {
        if (mucBt.getSizeId() != null && sizeTheoId.containsKey(mucBt.getSizeId())) {
            return sizeTheoId.get(mucBt.getSizeId());
        }
        String ten = clamp(fallback(mucBt.getTenSize(), SIZE_MAC_DINH), 50);
        Size existing = sizeTheoTen.get(chuanHoaTenThuocTinh(ten));
        if (existing != null) return existing;

        String ma = taoMaTrongTap("SZ-" + slugCode(ten, 12), 20, maSizeDaDung);
        return Size.builder()
                .maSize(ma)
                .tenSize(ten)
                .loaiSize("chu")
                .thuTuSapXep(0)
                .ngayTao(now)
                .build();
    }

    private ChatLieu resolveHoacTaoChatLieu(
            NhapSanPhamTuSanRequest.MucBienTheNhap mucBt,
            String chatLieuMacDinhChung,
            Map<Integer, ChatLieu> chatLieuTheoId,
            Map<String, ChatLieu> chatLieuTheoTen,
            Set<String> maChatLieuDaDung,
            Instant now) {
        if (mucBt.getChatLieuId() != null && chatLieuTheoId.containsKey(mucBt.getChatLieuId())) {
            return chatLieuTheoId.get(mucBt.getChatLieuId());
        }
        String ten = clamp(fallback(mucBt.getTenChatLieu(), chatLieuMacDinhChung), 100);
        ChatLieu existing = chatLieuTheoTen.get(chuanHoaTenThuocTinh(ten));
        if (existing != null) return existing;

        String ma = taoMaTrongTap("CL-" + slugCode(ten, 20), 50, maChatLieuDaDung);
        return ChatLieu.builder()
                .maChatLieu(ma)
                .tenChatLieu(ten)
                .ngayTao(now)
                .build();
    }

    private String chonHoacSinhMaSku(String skuCandidate, String maSanPhamKenh) {
        if (!isBlank(skuCandidate)) {
            String clean = clamp(skuCandidate.trim(), 100);
            if (!bienTheSanPhamRepository.existsByMaSku(clean)) {
                return clean;
            }
        }
        String seed = "SKU-SAN-" + slugCode(maSanPhamKenh, 30);
        return taoMaDuyNhat(seed, 100, bienTheSanPhamRepository::existsByMaSku);
    }

    private Map<String, MauSac> taiBanDoMauSac() {
        Map<String, MauSac> map = new HashMap<>();
        for (MauSac m : Optional.ofNullable(mauSacRepository.findAll()).orElse(List.of())) {
            putIfKeyNonBlank(map, chuanHoaTenThuocTinh(m.getTenMau()), m);
            putIfKeyNonBlank(map, chuanHoaTenThuocTinh(m.getMaMau()), m);
        }
        return map;
    }

    private Map<String, Size> taiBanDoSize() {
        Map<String, Size> map = new HashMap<>();
        for (Size s : Optional.ofNullable(sizeRepository.findAll()).orElse(List.of())) {
            putIfKeyNonBlank(map, chuanHoaTenThuocTinh(s.getTenSize()), s);
            putIfKeyNonBlank(map, chuanHoaTenThuocTinh(s.getMaSize()), s);
        }
        return map;
    }

    private Map<String, ChatLieu> taiBanDoChatLieu() {
        Map<String, ChatLieu> map = new HashMap<>();
        for (ChatLieu c : Optional.ofNullable(chatLieuRepository.findAll()).orElse(List.of())) {
            putIfKeyNonBlank(map, chuanHoaTenThuocTinh(c.getTenChatLieu()), c);
            putIfKeyNonBlank(map, chuanHoaTenThuocTinh(c.getMaChatLieu()), c);
        }
        return map;
    }

    private void ghiNhatKy(Integer kenhId, String hanhDong, String chiTiet) {
        if (lichSuThayDoiService == null || nguoiDungRepository == null || kenhId == null) return;
        try {
            NguoiDungAuthInfo auth = SecurityContextHolder.getUser();
            if (auth == null || auth.getId() == null) return;
            NguoiDung actor = nguoiDungRepository.findById(auth.getId()).orElse(null);
            if (actor == null) return;
            lichSuThayDoiService.createGiaoDichRieng(LichSuThayDoi.builder()
                    .loaiThamChieu(ITable.kenh_ban_hang)
                    .idThamChieu(kenhId)
                    .hanhDong(hanhDong)
                    .giaTriMoi(chiTiet)
                    .nguoiThucHien(actor)
                    .ngayThucHien(Instant.now())
                    .ghiChu("Nhập/cập nhật sản phẩm đa kênh FCentric")
                    .build());
        } catch (Exception ex) {
            log.debug("Bỏ qua lỗi ghi nhật ký nhập/cập nhật từ sàn: {}", ex.getMessage());
        }
    }

    private static String taoMaTrongTap(String base, int maxLen, Set<String> daDung) {
        String root = clamp(base, maxLen);
        if (daDung.add(root.toUpperCase(Locale.ROOT))) {
            return root;
        }
        for (int i = 2; i < 1000; i++) {
            String suffix = "-" + i;
            String candidate = clamp(root, maxLen - suffix.length()) + suffix;
            if (daDung.add(candidate.toUpperCase(Locale.ROOT))) {
                return candidate;
            }
        }
        return clamp(UUID.randomUUID().toString().replace("-", ""), maxLen);
    }

    private static String taoMaDuyNhat(String base, int maxLen, java.util.function.Predicate<String> daTonTai) {
        String root = clamp(base, maxLen);
        if (!daTonTai.test(root)) {
            return root;
        }
        for (int i = 2; i < 1000; i++) {
            String suffix = "-" + i;
            String candidate = clamp(root, maxLen - suffix.length()) + suffix;
            if (!daTonTai.test(candidate)) {
                return candidate;
            }
        }
        return clamp("SAN-" + UUID.randomUUID().toString().replace("-", ""), maxLen);
    }

    private static String slugCode(String raw, int maxLen) {
        String clean = chuanHoaTenThuocTinh(raw)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "")
                .toUpperCase(Locale.ROOT);
        if (clean.isEmpty()) clean = "ITEM";
        return clamp(clean, maxLen);
    }

    private static String clamp(String value, int maxLen) {
        if (value == null) return "";
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    private static String fallback(String value, String fallbackValue) {
        return isBlank(value) ? fallbackValue : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static <T> void putIfKeyNonBlank(Map<String, T> map, String key, T val) {
        if (key != null && !key.isBlank()) {
            map.putIfAbsent(key, val);
        }
    }
}
