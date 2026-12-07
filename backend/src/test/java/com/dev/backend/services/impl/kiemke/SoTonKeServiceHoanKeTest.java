package com.dev.backend.services.impl.kiemke;

import com.dev.backend.entities.BienTheSanPham;
import com.dev.backend.entities.Kho;
import com.dev.backend.entities.LoHang;
import com.dev.backend.entities.TonKhoTheoLo;
import com.dev.backend.entities.TonKhoViTri;
import com.dev.backend.entities.ViTriKho;
import com.dev.backend.event.InventoryRestockedEvent;
import com.dev.backend.repository.CanhBaoRepository;
import com.dev.backend.repository.LoHangRepository;
import com.dev.backend.repository.TonKhoTheoLoRepository;
import com.dev.backend.repository.TonKhoViTriRepository;
import com.dev.backend.repository.ViTriKhoRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Sổ kệ với lệnh hoàn kệ có lô (đặc tả kiểm kê khoanh vùng 8.2): đơn hủy sau khi nhặt thì bớt sổ kệ nơi đã nhặt mà tồn lô
 * giữ nguyên ({@link SoTonKeService#goKhoiKe}); xếp lô lên kệ thì đóng lệnh cũ trước và nhả phần đang giữ.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SoTonKeServiceHoanKeTest {

    @Mock private TonKhoViTriRepository tonKhoViTriRepository;
    @Mock private TonKhoTheoLoRepository tonKhoTheoLoRepository;
    @Mock private ViTriKhoRepository viTriKhoRepository;
    @Mock private LoHangRepository loHangRepository;
    @Mock private KhoaKiemKeGuard guard;
    @Mock private EntityManager em;
    @Mock private CanhBaoRepository canhBaoRepository;
    @Mock private ApplicationEventPublisher eventPublisher;

    private SoTonKeService soTonKe;
    private final Kho kho = Kho.builder().id(1).build();
    private final ViTriKho keA = ViTriKho.builder().id(10).maViTri("A-01-01").kho(kho).build();
    private final ViTriKho keB = ViTriKho.builder().id(11).maViTri("B-01-01").kho(kho).build();
    private final BienTheSanPham bienThe = BienTheSanPham.builder().id(100).maSku("POLO-L").build();
    private final LoHang lo = LoHang.builder().id(5).maLo("L5").bienTheSanPham(bienThe).viTriKho(keA).build();
    private TonKhoViTri dongA;
    private TonKhoViTri dongB;

    @BeforeEach
    void setUp() {
        soTonKe = new SoTonKeService(tonKhoViTriRepository, tonKhoTheoLoRepository, viTriKhoRepository, loHangRepository, guard);
        ReflectionTestUtils.setField(soTonKe, "em", em);
        ReflectionTestUtils.setField(soTonKe, "canhBaoRepository", canhBaoRepository);
        ReflectionTestUtils.setField(soTonKe, "eventPublisher", eventPublisher);
        dongA = TonKhoViTri.builder().id(1).viTriKho(keA).loHang(lo).bienTheSanPham(bienThe).soLuong(6).build();
        dongB = TonKhoViTri.builder().id(2).viTriKho(keB).loHang(lo).bienTheSanPham(bienThe).soLuong(4).build();
        when(tonKhoViTriRepository.khoaTheoKhoVaLo(1, 5)).thenReturn(List.of(dongA, dongB));
        when(guard.keDangKiemCuaLo(1, 5)).thenReturn(Set.of());
    }

    /** Đã nhặt 1 ở kệ B và 1 ở hàng chưa có kệ: kệ B bớt 1, kệ A giữ nguyên, tồn lô không đổi. */
    @Test
    void goKhoiKe_botDungKeDaNhat() {
        soTonKe.goKhoiKe(1, lo, 2, BigDecimal.valueOf(11), 0, Map.of(11, 1));

        assertEquals(6, dongA.getSoLuong());
        assertEquals(3, dongB.getSoLuong());
        verify(tonKhoTheoLoRepository, never()).save(any());
    }

    /**
     * Biết kệ: chỉ bớt đúng kệ đã nhặt, không bớt sang kệ khác. Phần "đã nhặt ở hàng chưa có kệ" mà hàng chưa có kệ thường
     * không đủ (2 sản phẩm chưa có kệ đều là hàng chờ hoàn kệ của lệnh khác — sổ đã lệch từ trước) chỉ ghi log.
     */
    @Test
    void goKhoiKe_bietKe_khongBotSangKeKhac() {
        soTonKe.goKhoiKe(1, lo, 1, BigDecimal.valueOf(12), 2, Map.of());

        assertEquals(6, dongA.getSoLuong());
        assertEquals(4, dongB.getSoLuong());
        verify(tonKhoViTriRepository, never()).save(any());
    }

    /** Biết kệ, kệ đã nhặt có ít hơn số nhặt (sổ lệch): bớt hết kệ đó, không lấy thêm ở kệ A. */
    @Test
    void goKhoiKe_keDaNhatThieu_khongLanSangKeKhac() {
        soTonKe.goKhoiKe(1, lo, 6, BigDecimal.valueOf(10), 0, Map.of(11, 6));

        assertEquals(0, dongB.getSoLuong());
        assertEquals(6, dongA.getSoLuong());
    }

    /** Không rõ kệ, chỉ còn hàng ở kệ đang kiểm kê: không ném lỗi (hủy đơn từ sàn không được hỏng), chỉ ghi log. */
    @Test
    void goKhoiKe_khongRoKe_keDangKiemKe_khongNemLoi() {
        when(guard.keDangKiemCuaLo(1, 5)).thenReturn(Set.of(10, 11));

        soTonKe.goKhoiKe(1, lo, 2, BigDecimal.valueOf(10), 0, null);

        assertEquals(6, dongA.getSoLuong());
        assertEquals(4, dongB.getSoLuong());
    }

    /** Không rõ kệ (phân bổ chưa chia kệ): bớt theo thứ tự Đ3, kệ của lô trước. */
    @Test
    void goKhoiKe_khongRoKe_botKeCuaLoTruoc() {
        soTonKe.goKhoiKe(1, lo, 2, BigDecimal.valueOf(10), 0, null);

        assertEquals(4, dongA.getSoLuong());
        assertEquals(4, dongB.getSoLuong());
    }

    /** Xếp 4 sản phẩm của lô có 2 lệnh chờ (2 rồi 3): lệnh cũ đóng, lệnh sau còn 1, nhả 4 khỏi phần giữ, đẩy tồn lại. */
    @Test
    void xepKe_dongLenhCuTruocVaNhaPhanGiu() {
        TonKhoTheoLo ton = choXepKe(BigDecimal.valueOf(15), BigDecimal.valueOf(5));
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 5)).thenReturn(List.of(
                new Object[]{51, BigDecimal.valueOf(2)}, new Object[]{52, BigDecimal.valueOf(3)}));

        soTonKe.xepKe(1, 5, 11, 4);

        assertEquals(8, dongB.getSoLuong(), "kệ B nhận 4");
        verify(canhBaoRepository).danhDauDaCatKe(eq(51), any(), any());
        verify(canhBaoRepository).datSoChoHoanKe(52, BigDecimal.valueOf(1));
        assertEquals(0, BigDecimal.ONE.compareTo(ton.getSoLuongDaDat()), "đang giữ 5 - 4 = 1");
        ArgumentCaptor<InventoryRestockedEvent> ev = ArgumentCaptor.forClass(InventoryRestockedEvent.class);
        verify(eventPublisher).publishEvent(ev.capture());
        assertEquals(100, ev.getValue().getBienTheSanPhamId());
        assertEquals(0, BigDecimal.valueOf(4).compareTo(ev.getValue().getSoLuongHoanLai()));
    }

    /** Xếp nhiều hơn số chờ hoàn kệ: chỉ nhả đúng số của lệnh, phần còn lại là hàng chưa có kệ thường. */
    @Test
    void xepKe_nhieuHonSoChoHoanKe_chiNhaSoCuaLenh() {
        TonKhoTheoLo ton = choXepKe(BigDecimal.valueOf(15), BigDecimal.valueOf(2));
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 5)).thenReturn(List.<Object[]>of(new Object[]{51, BigDecimal.valueOf(2)}));

        soTonKe.xepKe(1, 5, 11, 5);

        verify(canhBaoRepository).danhDauDaCatKe(eq(51), any(), any());
        verify(canhBaoRepository, never()).datSoChoHoanKe(anyInt(), any());
        assertEquals(0, BigDecimal.ZERO.compareTo(ton.getSoLuongDaDat()));
    }

    /**
     * Lô có 5 chưa có kệ: 2 chờ hoàn kệ + 3 hàng thường (vd. khách trả, phiếu nhập). Xếp 3 không ưu tiên hoàn kệ (trả hàng
     * tại quầy, xếp theo chứng từ): tính vào hàng thường, lệnh giữ nguyên, hàng chờ hoàn kệ vẫn bị giữ.
     */
    @Test
    void xepKe_hangThuong_khongDongLenhHoanKe() {
        TonKhoTheoLo ton = choXepKe(BigDecimal.valueOf(15), BigDecimal.valueOf(2));
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 5)).thenReturn(List.<Object[]>of(new Object[]{51, BigDecimal.valueOf(2)}));

        soTonKe.xepKe(1, 5, 11, 3);

        verify(canhBaoRepository, never()).danhDauDaCatKe(anyInt(), any(), any());
        assertEquals(0, BigDecimal.valueOf(2).compareTo(ton.getSoLuongDaDat()));
        verify(eventPublisher, never()).publishEvent(any());
    }

    /** Cùng lô, xếp 2 từ nhóm Chờ hoàn kệ (ưu tiên hoàn kệ): lệnh đóng, nhả 2. */
    @Test
    void xepKe_uuTienHoanKe_dongLenh() {
        TonKhoTheoLo ton = choXepKe(BigDecimal.valueOf(15), BigDecimal.valueOf(2));
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 5)).thenReturn(List.<Object[]>of(new Object[]{51, BigDecimal.valueOf(2)}));

        soTonKe.xepKe(1, 5, 11, 2, true);

        verify(canhBaoRepository).danhDauDaCatKe(eq(51), any(), any());
        assertEquals(0, BigDecimal.ZERO.compareTo(ton.getSoLuongDaDat()));
    }

    /**
     * Lô có lệnh của phiếu nhặt (cũ) và lệnh giữ hàng khách trả của phiếu nhập 247 (mới). Xếp 1 từ màn lọc theo phiếu
     * 247: lệnh của phiếu 247 đóng trước, lệnh cũ giữ nguyên.
     */
    @Test
    void xepKe_uuTienPhieuNhap_dongLenhCuaPhieuTruoc() {
        TonKhoTheoLo ton = choXepKe(BigDecimal.valueOf(15), BigDecimal.valueOf(2));
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 5)).thenReturn(List.of(
                new Object[]{51, BigDecimal.valueOf(1), new BigDecimal("30.000")},
                new Object[]{52, BigDecimal.valueOf(1), new BigDecimal("-247.000")}));

        soTonKe.xepKe(1, 5, 11, 1, true, 247);

        verify(canhBaoRepository).danhDauDaCatKe(eq(52), any(), any());
        verify(canhBaoRepository, never()).danhDauDaCatKe(eq(51), any(), any());
        assertEquals(0, BigDecimal.ONE.compareTo(ton.getSoLuongDaDat()));
    }

    /** Lô không có lệnh hoàn kệ: xếp kệ như cũ, không đụng phần giữ, không đẩy tồn. */
    @Test
    void xepKe_khongCoLenh_khongNhaGiu() {
        TonKhoTheoLo ton = choXepKe(BigDecimal.valueOf(15), BigDecimal.valueOf(3));
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 5)).thenReturn(List.of());

        soTonKe.xepKe(1, 5, 11, 2);

        assertEquals(6, dongB.getSoLuong());
        assertEquals(0, BigDecimal.valueOf(3).compareTo(ton.getSoLuongDaDat()));
        verify(eventPublisher, never()).publishEvent(any());
    }

    /** Dòng tồn lô (đã khóa) và kệ B cho xepKe: tồn {@code ton} trên kệ A 6 + B 4. */
    private TonKhoTheoLo choXepKe(BigDecimal ton, BigDecimal daDat) {
        TonKhoTheoLo t = TonKhoTheoLo.builder().id(77).loHang(lo).kho(kho).soLuongTon(ton).soLuongDaDat(daDat).build();
        when(tonKhoTheoLoRepository.findIdsByKhoAndLots(eq(1), any())).thenReturn(List.of(77));
        when(tonKhoTheoLoRepository.lockLotsForUpdateByIds(any())).thenReturn(List.of(t));
        when(viTriKhoRepository.khoaTheoId(11)).thenReturn(Optional.of(keB));
        when(tonKhoViTriRepository.khoaTheoKeVaLo(11, 5)).thenReturn(Optional.of(dongB));
        return t;
    }
}
