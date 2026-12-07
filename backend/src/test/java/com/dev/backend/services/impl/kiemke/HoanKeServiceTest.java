package com.dev.backend.services.impl.kiemke;

import com.dev.backend.entities.BienTheSanPham;
import com.dev.backend.entities.CanhBao;
import com.dev.backend.entities.DanhSachNhatHang;
import com.dev.backend.entities.Kho;
import com.dev.backend.entities.LoHang;
import com.dev.backend.entities.TonKhoTheoLo;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.repository.CanhBaoRepository;
import com.dev.backend.repository.TonKhoTheoLoRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Lệnh hoàn kệ có lô: bớt sổ kệ nơi đã nhặt, giữ hàng ở so_luong_da_dat, mỗi lô một lệnh; phần không biết lô ghi lệnh
 * kiểu cũ (không lô, không giữ).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HoanKeServiceTest {

    @Mock private CanhBaoRepository canhBaoRepository;
    @Mock private TonKhoTheoLoRepository tonKhoTheoLoRepository;
    @Mock private SoTonKeService soTonKe;
    @Mock private KhoaKiemKeGuard guard;
    @Mock private EntityManager em;

    private HoanKeService hoanKe;
    private final Kho kho = Kho.builder().id(1).build();
    private final DanhSachNhatHang phieuNhat = DanhSachNhatHang.builder().id(9).maPickList("PL-1").khoXuat(kho).build();
    private final BienTheSanPham bienThe = BienTheSanPham.builder().id(100).maSku("POLO-L").build();
    private final LoHang l1 = LoHang.builder().id(1).maLo("L1").bienTheSanPham(bienThe).build();
    private final LoHang l2 = LoHang.builder().id(2).maLo("L2").bienTheSanPham(bienThe).build();
    private TonKhoTheoLo ton1;
    private TonKhoTheoLo ton2;

    @BeforeEach
    void setUp() {
        hoanKe = new HoanKeService(canhBaoRepository, tonKhoTheoLoRepository, soTonKe, guard);
        ReflectionTestUtils.setField(hoanKe, "em", em);
        when(soTonKe.khoCoKe(1)).thenReturn(true);
        ton1 = TonKhoTheoLo.builder().id(71).loHang(l1).kho(kho).soLuongTon(BigDecimal.TEN).soLuongDaDat(BigDecimal.ONE).build();
        ton2 = TonKhoTheoLo.builder().id(72).loHang(l2).kho(kho).soLuongTon(BigDecimal.valueOf(3)).soLuongDaDat(BigDecimal.ZERO).build();
    }

    /**
     * L1: 1 ở kệ 7 + 2 không rõ kệ, L2: 1 ở hàng chưa có kệ. L1 đã có 2 sản phẩm chờ hoàn kệ của lệnh khác: lần gỡ thứ
     * hai của L1 phải tính cả phần vừa gỡ. Mỗi lô một lệnh có lô, đang giữ cộng thêm đúng số.
     */
    @Test
    void taoLenh_moiLoMotLenh_giuHang_botSoKe() {
        when(tonKhoTheoLoRepository.findIdsByKhoAndLots(eq(1), any())).thenReturn(List.of(72, 71));
        when(tonKhoTheoLoRepository.lockLotsForUpdateByIds(List.of(71, 72))).thenReturn(List.of(ton1, ton2));
        when(canhBaoRepository.sumChoHoanKeTheoLo(eq(1), any())).thenReturn(List.<Object[]>of(new Object[]{1, BigDecimal.valueOf(2)}));

        int daGhi = hoanKe.taoLenh(phieuNhat, bienThe, List.of(
                new HoanKeService.PhanHoan(l1, Map.of(7, 1), 1),
                new HoanKeService.PhanHoan(l1, null, 2),
                new HoanKeService.PhanHoan(l2, Map.of(), 1)), 0);

        assertEquals(4, daGhi);
        InOrder thuTu = inOrder(guard, soTonKe);
        thuTu.verify(guard).giuKho(1);
        thuTu.verify(soTonKe).goKhoiKe(1, l1, 1, BigDecimal.TEN, 2, Map.of(7, 1));
        thuTu.verify(soTonKe).goKhoiKe(1, l1, 2, BigDecimal.TEN, 3, null);
        thuTu.verify(soTonKe).goKhoiKe(1, l2, 1, BigDecimal.valueOf(3), 0, Map.of());
        assertEquals(0, BigDecimal.valueOf(4).compareTo(ton1.getSoLuongDaDat()), "đang giữ 1 + 3");
        assertEquals(0, BigDecimal.ONE.compareTo(ton2.getSoLuongDaDat()));

        ArgumentCaptor<CanhBao> lenh = ArgumentCaptor.forClass(CanhBao.class);
        verify(canhBaoRepository, times(2)).save(lenh.capture());
        CanhBao a = lenh.getAllValues().get(0);
        CanhBao b = lenh.getAllValues().get(1);
        assertSame(l1, a.getLoHang());
        assertEquals(0, BigDecimal.valueOf(3).compareTo(a.getSoLuongHienTai()));
        assertSame(l2, b.getLoHang());
        assertEquals(0, BigDecimal.ONE.compareTo(b.getSoLuongHienTai()));
        assertEquals("HOAN_KE_CHO_CAT", a.getLoaiCanhBao());
        assertEquals(0, BigDecimal.valueOf(9).compareTo(a.getNguongCanhBao()), "ngưỡng = id phiếu nhặt");
        assertSame(kho, a.getKho());
    }

    /** Lô không còn dòng tồn ở kho: không giữ được, phần đó ghi lệnh không lô; sổ kệ không đổi. */
    @Test
    void taoLenh_loKhongCoDongTon_ghiLenhKhongLo() {
        when(tonKhoTheoLoRepository.findIdsByKhoAndLots(eq(1), any())).thenReturn(List.of());
        when(canhBaoRepository.sumChoHoanKeTheoLo(eq(1), any())).thenReturn(List.of());

        int daGhi = hoanKe.taoLenh(phieuNhat, bienThe, List.of(new HoanKeService.PhanHoan(l1, Map.of(7, 2), 2)), 1);

        assertEquals(3, daGhi, "trả cả phần đã ghi lệnh không lô: bên gọi không ghi thêm lệnh cho phần đó");
        verify(soTonKe, never()).goKhoiKe(anyInt(), any(), anyInt(), any(), anyInt(), any());
        verify(canhBaoRepository, never()).sumChoHoanKeTheoLo(anyInt(), any());
        ArgumentCaptor<CanhBao> lenh = ArgumentCaptor.forClass(CanhBao.class);
        verify(canhBaoRepository).save(lenh.capture());
        assertNull(lenh.getValue().getLoHang());
        assertEquals(0, BigDecimal.valueOf(3).compareTo(lenh.getValue().getSoLuongHienTai()));
    }

    /** Chỉ có phần không biết lô: một lệnh kiểu cũ, không khóa kho, không giữ hàng. */
    @Test
    void taoLenh_chiPhanKhongLo() {
        int daGhi = hoanKe.taoLenh(phieuNhat, bienThe, List.of(), 5);

        assertEquals(5, daGhi);
        verify(guard, never()).giuKho(anyInt());
        ArgumentCaptor<CanhBao> lenh = ArgumentCaptor.forClass(CanhBao.class);
        verify(canhBaoRepository).save(lenh.capture());
        assertNull(lenh.getValue().getLoHang());
        assertEquals(0, BigDecimal.valueOf(5).compareTo(lenh.getValue().getSoLuongHienTai()));
        verify(tonKhoTheoLoRepository, never()).save(any());
    }

    /** Lô còn đủ hàng chưa có kệ cho các lệnh chờ: phải cất bằng Xếp kệ, đóng tay bị từ chối. */
    @Test
    void dongPhanLech_conDuHangChuaCoKe_tuChoi() {
        CanhBao cb = lenhCo(31, l1, 3);
        khoaTonL1();
        when(soTonKe.chuaCoKe(1, 1, BigDecimal.TEN)).thenReturn(3);
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 1)).thenReturn(List.<Object[]>of(new Object[]{31, BigDecimal.valueOf(3)}));

        assertThrows(CommonException.class, () -> hoanKe.dongPhanLech(cb, 5));
        verify(canhBaoRepository, never()).danhDauDaCatKe(anyInt(), any(), any());
        verify(canhBaoRepository, never()).datSoChoHoanKe(anyInt(), any());
    }

    /**
     * Kho chưa khai báo kệ nào: hủy sau khi nhặt không giữ hàng (không có kệ để Xếp kệ, không có lệch để xác nhận — giữ thì
     * kẹt mãi), không đụng sổ kệ; cả phần biết lô ghi một lệnh không lô để nhắc cất.
     */
    @Test
    void taoLenh_khoKhongKe_khongGiu_ghiLenhKhongLo() {
        when(soTonKe.khoCoKe(1)).thenReturn(false);

        int daGhi = hoanKe.taoLenh(phieuNhat, bienThe, List.of(new HoanKeService.PhanHoan(l1, Map.of(), 2)), 1);

        assertEquals(3, daGhi);
        verify(guard, never()).giuKho(anyInt());
        verify(soTonKe, never()).goKhoiKe(anyInt(), any(), anyInt(), any(), anyInt(), any());
        verify(tonKhoTheoLoRepository, never()).save(any());
        ArgumentCaptor<CanhBao> lenh = ArgumentCaptor.forClass(CanhBao.class);
        verify(canhBaoRepository).save(lenh.capture());
        assertNull(lenh.getValue().getLoHang());
        assertEquals(0, BigDecimal.valueOf(3).compareTo(lenh.getValue().getSoLuongHienTai()));
    }

    /** Lô chỉ còn 1 chưa có kệ cho lệnh 3: lệch 2 — lệnh còn 1 (xếp kệ được), nhả 2 khỏi phần giữ. */
    @Test
    void dongPhanLech_botDungPhanLech() {
        CanhBao cb = lenhCo(31, l1, 3);
        khoaTonL1();
        ton1.setSoLuongDaDat(BigDecimal.valueOf(3));
        when(soTonKe.chuaCoKe(1, 1, BigDecimal.TEN)).thenReturn(1);
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 1)).thenReturn(List.<Object[]>of(new Object[]{31, BigDecimal.valueOf(3)}));
        when(canhBaoRepository.datSoChoHoanKe(31, BigDecimal.ONE)).thenReturn(1);

        int nha = hoanKe.dongPhanLech(cb, 5);

        assertEquals(2, nha);
        verify(canhBaoRepository).datSoChoHoanKe(31, BigDecimal.ONE);
        verify(canhBaoRepository, never()).danhDauDaCatKe(anyInt(), any(), any());
        assertEquals(0, BigDecimal.ONE.compareTo(ton1.getSoLuongDaDat()));
    }

    /** Lô hết hàng chưa có kệ: lệch cả lệnh — đóng lệnh, nhả hết. */
    @Test
    void dongPhanLech_lechCaLenh_dongLenh() {
        CanhBao cb = lenhCo(31, l1, 2);
        khoaTonL1();
        ton1.setSoLuongDaDat(BigDecimal.valueOf(2));
        when(soTonKe.chuaCoKe(1, 1, BigDecimal.TEN)).thenReturn(0);
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 1)).thenReturn(List.<Object[]>of(new Object[]{31, BigDecimal.valueOf(2)}));
        when(canhBaoRepository.danhDauDaCatKe(eq(31), any(), eq(5))).thenReturn(1);

        assertEquals(2, hoanKe.dongPhanLech(cb, 5));
        assertEquals(0, BigDecimal.ZERO.compareTo(ton1.getSoLuongDaDat()));
    }

    /**
     * Lô có hai lệnh chờ A = 2 (cũ) và B = 3, chỉ còn 2 chưa có kệ: lệch 3, chia cũ trước → A 2, B 1. Bấm B trước vẫn chỉ
     * nhả 1 ở B (đúng số màn hiện), không nhả 3.
     */
    @Test
    void dongPhanLech_haiLenh_chiaCuTruoc_bamLenhSauTruoc() {
        assertEquals(Map.of(30, 2, 31, 1), HoanKeService.chiaLech(List.of(new int[]{30, 2}, new int[]{31, 3}), 2));
        CanhBao b = lenhCo(31, l1, 3);
        khoaTonL1();
        ton1.setSoLuongDaDat(BigDecimal.valueOf(5));
        when(soTonKe.chuaCoKe(1, 1, BigDecimal.TEN)).thenReturn(2);
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 1)).thenReturn(List.of(
                new Object[]{30, BigDecimal.valueOf(2)}, new Object[]{31, BigDecimal.valueOf(3)}));
        when(canhBaoRepository.datSoChoHoanKe(31, BigDecimal.valueOf(2))).thenReturn(1);

        assertEquals(1, hoanKe.dongPhanLech(b, 5));
        verify(canhBaoRepository).datSoChoHoanKe(31, BigDecimal.valueOf(2));
        assertEquals(0, BigDecimal.valueOf(4).compareTo(ton1.getSoLuongDaDat()));
    }

    /**
     * Số còn chờ của lệnh lấy ở dòng vừa khóa, không lấy ở bản đọc lúc mở: bản cũ ghi 3 nhưng Xếp kệ vừa bớt lệnh còn 1,
     * lô hết hàng chưa có kệ → nhả 1, đóng lệnh (không ghi đè số cũ).
     */
    @Test
    void dongPhanLech_dungSoMoiNhatCuaLenh() {
        CanhBao cu = lenhCo(31, l1, 3);
        khoaTonL1();
        ton1.setSoLuongDaDat(BigDecimal.ONE);
        when(soTonKe.chuaCoKe(1, 1, BigDecimal.TEN)).thenReturn(0);
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 1)).thenReturn(List.<Object[]>of(new Object[]{31, BigDecimal.ONE}));
        when(canhBaoRepository.danhDauDaCatKe(eq(31), any(), eq(5))).thenReturn(1);

        assertEquals(1, hoanKe.dongPhanLech(cu, 5));
        verify(canhBaoRepository, never()).datSoChoHoanKe(anyInt(), any());
        assertEquals(0, BigDecimal.ZERO.compareTo(ton1.getSoLuongDaDat()));
    }

    /** Lệnh vừa được đóng ở nơi khác (không còn trong các lệnh chờ đã khóa): báo đã xác nhận, không ghi gì. */
    @Test
    void dongPhanLech_lenhDaDong_tuChoi() {
        CanhBao cb = lenhCo(31, l1, 2);
        khoaTonL1();
        when(soTonKe.chuaCoKe(1, 1, BigDecimal.TEN)).thenReturn(0);
        when(canhBaoRepository.khoaChoHoanKeCuaLo(1, 1)).thenReturn(List.of());

        assertThrows(CommonException.class, () -> hoanKe.dongPhanLech(cb, 5));
        verify(canhBaoRepository, never()).danhDauDaCatKe(anyInt(), any(), any());
        verify(tonKhoTheoLoRepository, never()).save(any());
    }

    private CanhBao lenhCo(int id, LoHang lo, int soLuong) {
        return CanhBao.builder().id(id).loaiCanhBao("HOAN_KE_CHO_CAT").kho(kho).loHang(lo).bienTheSanPham(bienThe)
                .soLuongHienTai(BigDecimal.valueOf(soLuong)).build();
    }

    private void khoaTonL1() {
        when(tonKhoTheoLoRepository.findIdsByKhoAndLots(eq(1), any())).thenReturn(List.of(71));
        when(tonKhoTheoLoRepository.lockLotsForUpdateByIds(List.of(71))).thenReturn(List.of(ton1));
    }
}
