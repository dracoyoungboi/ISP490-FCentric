// Nhãn của màn Gợi ý nhập hàng (/purchase-requests/dss). Khai báo tiếng Việt, dịch lúc hiện bằng t().

/** Tên kịch bản theo mã kịch bản của máy chủ. */
export const TEN_KICH_BAN = {
  PRESET_01_STANDARD: "Bình thường",
  PRESET_02_PEAK: "Mùa sale",
  PRESET_03_LEAN: "Giữ ít hàng",
  PRESET_04_PHASE_OUT: "Ngừng nhập",
};

/** Tên tình trạng ở cột Tình trạng, theo mã của goiYNhap.js (TINH_TRANG). */
export const TEN_TINH_TRANG = {
  hetHang: "Hết hàng",
  thieuHang: "Thiếu hàng",
  sapHet: "Sắp hết hàng",
  dangVe: "Đang về",
  conHang: "Còn hàng",
  hetKhongBan: "Hết hàng",
  tonLau: "Tồn lâu",
  ngungNhap: "Ngừng nhập",
};

/** Ba tab của bảng. */
export const TAB_GOI_Y_NHAP = [
  { ma: "CAN_DAT", label: "Cần đặt" },
  { ma: "CHUA_CAN", label: "Chưa cần" },
  { ma: "XA", label: "Nên xả bớt" },
];

/** Hộp "Cách đọc màn này": ý nghĩa từng cột. `ngu`: context i18n khi tên cột trùng chữ có nghĩa khác ("Tình trạng" của hàng hóa). */
export const DOC_COT_GOI_Y_NHAP = [
  { cot: "Tình trạng", ngu: "ton_kho", y: "Mức gấp của mã, từ Hết hàng, Thiếu hàng, Sắp hết hàng tới Còn hàng, tính theo sức bán và thời gian giao, gộp mọi kho. Khác tình trạng ở Báo cáo tồn kho, vốn so với tồn tối thiểu của từng kho. Dòng dưới là hàng trong kho còn đủ bán bao lâu, chưa tính hàng đang về." },
  { cot: "Hạn đặt", y: "Ngày muộn nhất nên đặt để hàng về kịp trước khi kho hết." },
  { cot: "Tồn thực tế", y: "Hàng đang nằm trong các kho." },
  { cot: "Đang về", y: "Đơn mua đã chốt, nhà cung cấp chưa giao. Yêu cầu nhập chưa thành đơn mua chưa tính." },
  { cot: "Tồn khả dụng", y: "Tồn thực tế cộng đang về, trừ hàng giữ cho đơn chưa xuất." },
  { cot: "Bán/ngày", y: "Trung bình mỗi ngày trong số ngày tính sức bán, mọi kênh." },
  { cot: "Số đặt", y: "Số hệ thống gợi ý, sửa được trước khi tạo yêu cầu nhập." },
];

/** Năm lựa chọn kịch bản ở hộp Cách tính (mode + kịch bản chung của máy chủ). */
export const LUA_CHON_KICH_BAN = [
  { mode: "BY_ABC_CLASS", preset: null, ten: "Tự chọn theo mức bán", moTa: "Khuyên dùng. Mỗi mã tự lấy kịch bản theo mức bán." },
  { mode: "GLOBAL_PRESET", preset: "PRESET_02_PEAK", ten: "Mùa sale", moTa: "Tích thêm hàng đón khuyến mãi, lễ Tết.", mau: "#ea580c" },
  { mode: "GLOBAL_PRESET", preset: "PRESET_01_STANDARD", ten: "Bình thường", moTa: "Hàng bán đều quanh năm.", mau: "#0284c7" },
  { mode: "GLOBAL_PRESET", preset: "PRESET_03_LEAN", ten: "Giữ ít hàng", moTa: "Tồn mỏng cho đỡ đọng vốn.", mau: "#059669" },
  { mode: "GLOBAL_PRESET", preset: "PRESET_04_PHASE_OUT", ten: "Ngừng nhập", moTa: "Không nhập thêm, bán nốt hàng đang có.", mau: "#64748b" },
];

/** Chế độ "Tự chọn theo mức bán": nhóm mức bán (ABC) lấy kịch bản nào. */
export const ANH_XA_MUC_BAN = [
  { preset: "PRESET_02_PEAK", label: "Bán chạy: Mùa sale" },
  { preset: "PRESET_01_STANDARD", label: "Bán đều: Bình thường" },
  { preset: "PRESET_03_LEAN", label: "Bán ít: Giữ ít hàng" },
];

/** Mức độ phục vụ (hệ số Z của kịch bản Bình thường). */
export const MUC_PHUC_VU = [
  { z: 1.28, ten: "Thấp", pt: "90%", phu: "Ít tồn, dễ hết hàng hơn." },
  { z: 1.65, ten: "Vừa", pt: "95%", phu: "Cân bằng, hợp đa số." },
  { z: 1.96, ten: "Cao", pt: "97,5%", phu: "Hiếm hết hàng." },
  { z: 2.33, ten: "Rất cao", pt: "99%", phu: "Gần như không hết, tồn nhiều hơn." },
];

/** Các ô số ngày ở hộp Cách tính; biên khớp máy chủ (DieuHanhHeThongServiceImpl). */
export const O_SO_NGAY_CACH_TINH = [
  { khoa: "observationDaysN", nhan: "Tính sức bán theo", donVi: "ngày qua", moTa: "Ngắn thì theo kịp xu hướng.", min: 7, max: 90 },
  { khoa: "cycleDaysT", nhan: "Mỗi lần đặt đủ bán", donVi: "ngày", moTa: "Bình thường và Giữ ít hàng.", min: 1, max: 120 },
  { khoa: "peakCampaignDays", nhan: "Mùa sale đặt đủ bán", donVi: "ngày", moTa: "Độ dài đợt sale.", min: 1, max: 120 },
  { khoa: "peakGrowthPercentG", nhan: "Mùa sale bán tăng", donVi: "%", moTa: "So với ngày thường.", min: -80, max: 300 },
  { khoa: "leanBufferDaysB", nhan: "Giữ ít hàng: tồn an toàn", donVi: "ngày bán", moTa: "Hàng bán chậm giữ chừng này.", min: 1, max: 90 },
  { khoa: "phaseOutRemainingDays", nhan: "Ngừng nhập: bán hết trong", donVi: "ngày", moTa: "Vượt quá là hàng dư cần xả.", min: 1, max: 90 },
];

/** Công thức theo kịch bản: tên và nhóm hàng hợp. */
export const KICH_BAN_CONG_THUC = {
  PRESET_01_STANDARD: { ten: "Bình thường", phu: "Hàng bán đều" },
  PRESET_02_PEAK: { ten: "Mùa sale", phu: "Hàng bán chạy" },
  PRESET_03_LEAN: { ten: "Giữ ít hàng", phu: "Hàng bán ít" },
  PRESET_04_PHASE_OUT: { ten: "Ngừng nhập", phu: "Không nhập thêm" },
};

/** Nghĩa của từng ký hiệu trong công thức. */
export const NGHIA_KY_HIEU = {
  D: "bán mỗi ngày",
  Dmax: "ngày bán cao nhất",
  sigma: "độ dao động số bán",
  L: "thời gian giao hàng",
  Lmax: "giao hàng chậm nhất",
  T: "số ngày mỗi lần đặt",
  Z: "theo mức độ phục vụ",
  g: "mức tăng mùa sale",
  B: "số ngày tồn an toàn",
  N: "số ngày bán hết",
  SS: "tồn an toàn",
  ROP: "điểm đặt hàng lại",
  TKD: "tồn khả dụng",
  DOI: "số ngày còn bán được",
  Q: "số nên đặt",
};

/** Thứ trong tuần ở lịch chọn ngày giao, thứ Hai đứng đầu. */
export const THU_TRONG_TUAN = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"];
