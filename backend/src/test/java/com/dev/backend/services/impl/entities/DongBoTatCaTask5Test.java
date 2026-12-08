package com.dev.backend.services.impl.entities;

import com.dev.backend.dto.request.DayTonKenhRequest;
import com.dev.backend.dto.response.customize.DayTonResultDto;
import com.dev.backend.dto.response.customize.DongBoTatCaDto;
import com.dev.backend.entities.KenhBanHang;
import com.dev.backend.repository.*;
import com.dev.backend.services.KenhBanHangDongBoService;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.MinioService;
import com.dev.backend.services.lazada.LazadaClient;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.workers.OmnichannelOrderSyncJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử đơn vị cho TASK 5: đồng bộ tất cả không chặn song song đa sàn, bỏ qua kênh tạm ngưng tự động,
 * idempotent khi đang chạy, và cô lập lỗi giữa các sàn trong dongBoTatCa().
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DongBoTatCaTask5Test {

    @Mock private KenhBanHangRepository kenhBanHangRepository;
    @Mock private TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository;
    @Mock private BienTheSanPhamRepository bienTheSanPhamRepository;
    @Mock private TonKhoTheoLoRepository tonKhoTheoLoRepository;
    @Mock private KenhBanHangService kenhBanHangService;
    @Mock private LichSuThayDoiService lichSuThayDoiService;
    @Mock private NguoiDungRepository nguoiDungRepository;
    @Mock private AnhQuanAoRepository anhQuanAoRepository;
    @Mock private AnhBienTheRepository anhBienTheRepository;
    @Mock private MinioService minioService;
    @Mock private KhoRepository khoRepository;
    @Mock private TonKhoTongHopRepository tonKhoTongHopRepository;
    @Mock private OmnichannelOrderSyncJob omnichannelOrderSyncJob;
    @Mock private DieuHanhHeThongService dieuHanhHeThongService;
    @Mock private LazadaClient lazadaClient;

    private KenhBanHangDongBoServiceImpl syncService;

    @BeforeEach
    void setUp() {
        syncService = spy(new KenhBanHangDongBoServiceImpl(
                kenhBanHangRepository,
                trangThaiDongBoSanPhamRepository,
                bienTheSanPhamRepository,
                tonKhoTheoLoRepository,
                kenhBanHangService,
                lichSuThayDoiService,
                nguoiDungRepository,
                anhQuanAoRepository,
                anhBienTheRepository,
                minioService,
                khoRepository,
                tonKhoTongHopRepository,
                omnichannelOrderSyncJob,
                dieuHanhHeThongService,
                lazadaClient
        ));
    }

    @Test
    void batDauTatCa_chaySongSongVaBoQuaKenhTamNgung_idempotentKhiDangChay() throws Exception {
        KenhBanHangDongBoService mockedService = mock(KenhBanHangDongBoService.class);
        when(mockedService.layDanhSachMaKenhSanSangDongBo()).thenReturn(List.of("SHOPIFY", "LAZADA"));
        when(mockedService.layDanhSachMaKenhTamNgung()).thenReturn(List.of("TIKTOK"));
        when(mockedService.coKenh(anyString())).thenReturn(true);

        CountDownLatch dangChay = new CountDownLatch(2);
        CountDownLatch giaiPhong = new CountDownLatch(1);
        when(mockedService.dayTonTheoQuyTacDaLuu(anyString(), any())).thenAnswer(inv -> {
            dangChay.countDown();
            giaiPhong.await(5, TimeUnit.SECONDS);
            return DayTonResultDto.builder().soDong(1).build();
        });

        ExecutorService pool = Executors.newFixedThreadPool(4);
        DongBoNgayService dongBoNgay = new DongBoNgayService(mockedService, pool, Clock.systemUTC(), Runnable::run);
        try {
            DongBoTatCaDto dot1 = dongBoNgay.batDauTatCa();
            assertTrue(dot1.isDangChay());
            assertEquals(2, dot1.getTongKenh());
            assertEquals(2, dot1.getKenhDangChay());
            assertEquals(List.of("TIKTOK"), dot1.getKenhBoQuaTamNgung());
            assertTrue(dot1.getPhienTheoKenh().containsKey("SHOPIFY"));
            assertTrue(dot1.getPhienTheoKenh().containsKey("LAZADA"));
            assertTrue(dangChay.await(5, TimeUnit.SECONDS), "Hai kênh phải chạy song song thật sự");

            // Gọi lần 2 khi đang chạy -> trả nguyên maPhien cũ (idempotent)
            DongBoTatCaDto dot2 = dongBoNgay.batDauTatCa();
            assertEquals(dot1.getPhienTheoKenh().get("SHOPIFY").getMaPhien(),
                    dot2.getPhienTheoKenh().get("SHOPIFY").getMaPhien());

            giaiPhong.countDown();
            // Đợi luồng kết thúc sạch
            long deadline = System.currentTimeMillis() + 5000;
            while (dongBoNgay.hienTaiTatCa().isDangChay() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            DongBoTatCaDto sauKhiXong = dongBoNgay.hienTaiTatCa();
            assertFalse(sauKhiXong.isDangChay());
            assertEquals(2, sauKhiXong.getKenhXong());
        } finally {
            giaiPhong.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void dongBoTatCaService_khongDungTransactionalVaCoLapLoiTungSan() throws NoSuchMethodException {
        Method m = KenhBanHangDongBoServiceImpl.class.getMethod("dongBoTatCa");
        assertNull(m.getAnnotation(Transactional.class),
                "dongBoTatCa không được giữ @Transactional để tránh treo giao dịch và rollback chéo");

        KenhBanHang shopify = KenhBanHang.builder().id(2).maKenh("SHOPIFY").apiKey("tok").trangThai(1).tamNgungTuDong(false).build();
        KenhBanHang lazada = KenhBanHang.builder().id(3).maKenh("LAZADA").apiKey("tok").trangThai(1).tamNgungTuDong(false).build();
        KenhBanHang tiktokPaused = KenhBanHang.builder().id(5).maKenh("TIKTOK").apiKey("tok").trangThai(1).tamNgungTuDong(true).build();
        when(kenhBanHangRepository.findByTrangThai(1)).thenReturn(List.of(shopify, lazada, tiktokPaused));

        assertEquals(List.of("SHOPIFY", "LAZADA"), syncService.layDanhSachMaKenhSanSangDongBo());
        assertEquals(List.of("TIKTOK"), syncService.layDanhSachMaKenhTamNgung());

        doThrow(new RuntimeException("Shopify timeout")).when(syncService).dayTonKhoLenKenh(eq("SHOPIFY"), any(DayTonKenhRequest.class));
        doReturn(DayTonResultDto.builder().soDong(4).build()).when(syncService).dayTonKhoLenKenh(eq("LAZADA"), any(DayTonKenhRequest.class));

        DayTonResultDto kq = syncService.dongBoTatCa();
        assertEquals(4, kq.getSoDong());
        assertNotNull(kq.getLoiKenh());
        assertTrue(kq.getLoiKenh().contains("SHOPIFY"));
        verify(omnichannelOrderSyncJob).syncLazadaOrders(lazada);
        verify(omnichannelOrderSyncJob, never()).syncTikTokOrders(any());
    }
}
