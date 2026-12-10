package com.dev.backend.exception.customize;

import com.dev.backend.i18n.ThongDiep;
import org.springframework.http.HttpStatus;

/**
 * Yêu cầu nhập không còn kịp hạn giao lúc duyệt hoặc lúc gửi yêu cầu báo giá. Hệ thống đã chuyển yêu cầu sang Từ chối
 * ngay trong lượt đó; các hàm ném lỗi này khai báo {@code noRollbackFor} để việc tự từ chối vẫn được lưu, còn người
 * bấm nhận 409 {@link MaLoi#YEU_CAU_KHONG_CON_KIP} kèm câu báo.
 */
public class YeuCauKhongConKipException extends LoiCoMaException {

    public YeuCauKhongConKipException(ThongDiep thongDiep) {
        super(HttpStatus.CONFLICT, MaLoi.YEU_CAU_KHONG_CON_KIP, thongDiep);
    }
}
