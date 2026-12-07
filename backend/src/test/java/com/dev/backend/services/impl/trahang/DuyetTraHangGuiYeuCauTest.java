package com.dev.backend.services.impl.trahang;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.dto.trahang.TraHangDto;
import com.dev.backend.entities.ChiTietDonBanHang;
import com.dev.backend.entities.DonBanHang;
import com.dev.backend.entities.YeuCauDuyetTraHang;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.repository.YeuCauDuyetTraHangRepository;
import com.dev.backend.services.email.EmailNghiepVuService;
import com.dev.backend.services.impl.entities.PosCatalogService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Xin mã duyệt trả hàng quá hạn: đơn đã trả hết hoặc thu ngân còn duyệt chưa dùng thì không tạo yêu cầu, không gửi
 * thư cho quản lý (trước đây mở lại đơn đã trả là hộp xin duyệt bật lại và thư cứ gửi về).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DuyetTraHangGuiYeuCauTest {

    private static final int THU_NGAN = 7;
    private static final int KHO = 3;
    private static final int DON = 100;

    @Mock
    private EntityManager em;
    @Mock
    private TransactionTemplate transactionTemplate;
    @Mock
    private PosCatalogService posCatalogService;
    @Mock
    private TraHangTaiQuayService doc;
    @Mock
    private YeuCauDuyetTraHangRepository yeuCauRepository;
    @Mock
    private EmailNghiepVuService emailNghiepVuService;
    @InjectMocks
    private DuyetTraHangService service;

    private DonBanHang don;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.setUser(NguoiDungAuthInfo.builder().id(THU_NGAN).build());
        when(transactionTemplate.execute(any())).thenAnswer(inv -> ((TransactionCallback<?>) inv.getArgument(0)).doInTransaction(null));
        ChiTietDonBanHang ct = new ChiTietDonBanHang();
        ct.setId(11);
        ct.setSoLuongDat(new BigDecimal("2"));
        don = new DonBanHang();
        don.setId(DON);
        don.setNgayGiaoHang(Instant.now().minus(Duration.ofDays(9)));
        don.setChiTietDonBanHangs(List.of(ct));
        when(em.find(DonBanHang.class, DON)).thenReturn(don);
        when(yeuCauRepository.findByDonBanHangIdAndTrangThaiIn(eq(DON), anyList())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clear();
    }

    private CommonException guiVaBatLoi() {
        return assertThrows(CommonException.class,
                () -> service.guiYeuCau(new TraHangDto.YeuCauDuyetRequest(DON, KHO, "Khách VIP")));
    }

    @Test
    void donDaTraHetKhongGuiThu() {
        when(doc.daTraTheoDong(DON)).thenReturn(Map.of(11, new BigDecimal("2")));

        CommonException loi = guiVaBatLoi();

        assertEquals(HttpStatus.CONFLICT, loi.getStatus());
        verify(yeuCauRepository, never()).save(any());
        verifyNoInteractions(emailNghiepVuService);
    }

    @Test
    void conDuyetChuaDungKhongXinMaMoi() {
        when(doc.daTraTheoDong(DON)).thenReturn(Map.of(11, new BigDecimal("1")));
        YeuCauDuyetTraHang daDuyet = YeuCauDuyetTraHang.builder().id(5).donBanHangId(DON).khoId(KHO)
                .nguoiYeuCauId(THU_NGAN).trangThai(YeuCauDuyetTraHang.DA_DUYET)
                .duyetLuc(Instant.now().minus(Duration.ofMinutes(5))).build();
        when(yeuCauRepository.findByDonBanHangIdAndTrangThaiIn(eq(DON), eq(List.of(YeuCauDuyetTraHang.DA_DUYET))))
                .thenReturn(List.of(daDuyet));

        CommonException loi = guiVaBatLoi();

        assertEquals(HttpStatus.CONFLICT, loi.getStatus());
        verify(yeuCauRepository, never()).save(any());
        verifyNoInteractions(emailNghiepVuService);
    }
}
