// Logic thuần gợi ý ngày giao theo thời gian giao hàng (Lead Time) và tính bù số lượng khi đặt ngày giao xa.
// Không dùng alias "@/..." để chạy trực tiếp bằng `node --test`.

const DINH_DANG_NGAY_VN = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Ho_Chi_Minh",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

const MOC_CO_DINH = [7, 14, 30];

function parseIsoUtc(iso) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso ?? "").trim());
  if (!m) return null;
  const y = Number(m[1]);
  const mo = Number(m[2]) - 1;
  const d = Number(m[3]);
  const utc = new Date(Date.UTC(y, mo, d));
  if (utc.getUTCFullYear() !== y || utc.getUTCMonth() !== mo || utc.getUTCDate() !== d) {
    return null;
  }
  return utc;
}

function formatUtcIso(utc) {
  const y = utc.getUTCFullYear();
  const m = String(utc.getUTCMonth() + 1).padStart(2, "0");
  const d = String(utc.getUTCDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

/** Ngày hôm nay theo múi giờ Việt Nam (yyyy-MM-dd). */
export function homNayVnIso(bayGio = new Date()) {
  return DINH_DANG_NGAY_VN.format(bayGio);
}

/** Cộng thêm `soNgay` ngày lịch vào chuỗi `yyyy-MM-dd` (an toàn qua mọi múi giờ). */
export function congNgayIso(iso, soNgay) {
  const goc = parseIsoUtc(iso);
  if (!goc) return "";
  const kq = new Date(goc.getTime() + Math.trunc(Number(soNgay || 0)) * 86400000);
  return formatUtcIso(kq);
}

/** Số ngày chênh lệch (`denIso - tuIso`); ngày sai định dạng trả null. */
export function soNgayGiua(tuIso, denIso) {
  const a = parseIsoUtc(tuIso);
  const b = parseIsoUtc(denIso);
  if (!a || !b) return null;
  return Math.round((b.getTime() - a.getTime()) / 86400000);
}

function layMacDinhLeadTime(cauHinhDss) {
  const avg = Math.max(
    1,
    Number(cauHinhDss?.defaultLeadTimeAvg ?? cauHinhDss?.leadTimeMacDinhAvg ?? 5),
  );
  const max = Math.max(
    avg,
    Number(cauHinhDss?.defaultLeadTimeMax ?? cauHinhDss?.leadTimeMacDinhMax ?? 7),
  );
  return { avg, max };
}

function layIdBienThe(it) {
  return it?.bienTheSanPhamId ?? it?.bienTheId ?? it?.id ?? null;
}

function laKhoaNgungNhap(it) {
  const preset = it?.appliedPreset ?? it?.kichBanApDung;
  return Boolean(it?.prCreationLocked ?? it?.khoaTaoYeuCau) || preset === "PRESET_04_PHASE_OUT";
}

function layLeadTimeItem(it, macDinh) {
  const lAvg = Math.max(1, Number(it?.leadTimeAvg || macDinh.avg));
  const lMax = Math.max(lAvg, Number(it?.leadTimeMax || macDinh.max));
  return { lAvg, lMax };
}

function layBanTrungBinh(it) {
  return Math.max(0, Number(it?.avgDailyDemand ?? it?.banTrungBinhNgay ?? 0));
}

function layDoi(it) {
  const raw = it?.daysOfInventory ?? it?.soNgayTonKho;
  if (raw == null || raw === "") return null;
  const v = Number(raw);
  return Number.isFinite(v) ? v : null;
}

function layKichBan(it, cauHinhDss) {
  if (it?.appliedPreset || it?.kichBanApDung) {
    return it.appliedPreset || it.kichBanApDung;
  }
  if (cauHinhDss?.mode === "GLOBAL_PRESET" && cauHinhDss?.globalPresetCode) {
    return cauHinhDss.globalPresetCode;
  }
  if (cauHinhDss?.cheDo === "GLOBAL_PRESET" && cauHinhDss?.kichBanChung) {
    return cauHinhDss.kichBanChung;
  }
  return "PRESET_01_STANDARD";
}

/**
 * Tính các mốc gợi ý ngày giao cho cả nhóm mặt hàng theo thời gian giao hàng của nhà cung cấp:
 * - Ngày mặc định: thời gian giao bình quân lớn nhất trong nhóm các mã đang nhập (bỏ qua mã khóa ngừng nhập nếu còn mã khác).
 * - Ngày dự phòng: thời gian giao tối đa lớn nhất trong nhóm.
 * - Bộ nút chọn nhanh không trùng ngày: Theo thời gian giao, Dự phòng giao trễ (nếu > mốc giao bình quân), +7 / +14 / +30 ngày.
 */
export function tinhMocLeadTimeNhom(items, cauHinhDss, homNayIso = homNayVnIso()) {
  const ds = Array.isArray(items) ? items.filter(Boolean) : [];
  const macDinh = layMacDinhLeadTime(cauHinhDss);

  if (ds.length === 0) {
    const ngayMacDinh = congNgayIso(homNayIso, macDinh.avg);
    const ngayDuPhong = congNgayIso(homNayIso, macDinh.max);
    return {
      leadTimeAvgMax: macDinh.avg,
      leadTimeMax: macDinh.max,
      ngayMacDinh,
      ngayDuPhong,
      nutChonNhanh: MOC_CO_DINH.map((soNgay) => ({
        loai: "coDinh",
        soNgay,
        iso: congNgayIso(homNayIso, soNgay),
      })),
      coLichSu: false,
    };
  }

  const hoatDong = ds.filter((it) => !laKhoaNgungNhap(it));
  const nguon = hoatDong.length > 0 ? hoatDong : ds;

  let avgMax = 0;
  let maxMax = 0;
  for (const it of nguon) {
    const { lAvg, lMax } = layLeadTimeItem(it, macDinh);
    if (lAvg > avgMax) avgMax = lAvg;
    if (lMax > maxMax) maxMax = lMax;
  }

  // Có ít nhất một mã đã có thời gian giao từ các lần nhập: máy chủ điền leadTimeAvg bằng số mặc định khi chưa nhập lần
  // nào, nên xét số lần nhập (Gợi ý nhập hàng: leadTimeSampleCount) hoặc cờ đã từng nhập (màn Tạo yêu cầu: daTungNhap)
  const coLichSu = nguon.some((it) => Number(it?.leadTimeSampleCount) > 0 || it?.daTungNhap === true);
  const leadTimeAvgMax = Math.max(1, Math.ceil(avgMax || macDinh.avg));
  const leadTimeMax = Math.max(leadTimeAvgMax, Math.ceil(maxMax || macDinh.max));
  const ngayMacDinh = congNgayIso(homNayIso, leadTimeAvgMax);
  const ngayDuPhong = congNgayIso(homNayIso, leadTimeMax);

  const daCo = new Set();
  const nutChonNhanh = [];

  const themMoc = (loai, soNgay) => {
    const n = Math.max(1, Math.trunc(soNgay));
    if (daCo.has(n)) return;
    daCo.add(n);
    nutChonNhanh.push({ loai, soNgay: n, iso: congNgayIso(homNayIso, n) });
  };

  themMoc("leadTime", leadTimeAvgMax);
  if (leadTimeMax > leadTimeAvgMax) {
    themMoc("duPhong", leadTimeMax);
  }
  for (const coDinh of MOC_CO_DINH) {
    themMoc("coDinh", coDinh);
  }

  return {
    leadTimeAvgMax,
    leadTimeMax,
    ngayMacDinh,
    ngayDuPhong,
    nutChonNhanh,
    coLichSu,
  };
}

/**
 * Đánh giá độ lệch giữa `ngayGiaoIso` người dùng chọn và thời gian giao hàng (Lead Time) cho từng dòng hàng (5 trường hợp):
 * 1. Chọn đúng thời gian giao chuẩn (`soNgayCho == lChuan`): không bù (`soLuongThem = 0`).
 * 2. Chọn ngày giao xa hơn (`soNgayCho > lChuan`): gợi ý nhập thêm `ceil(D_eff * (soNgayCho - lChuan))`.
 * 3. Chọn ngày giao sớm hơn (`soNgayCho < lAvg`): cảnh báo cần xác nhận gấp với nhà cung cấp (`giaoSom = true`).
 * 4. Tồn khả dụng tại kho hết trước ngày giao (`soNgayCho > DOI`): cảnh báo nguy cơ thiếu hàng (`nguyCoDutHang = true`).
 * 5. Mã chưa có sức bán (`dAvg <= 0.0001`) hoặc đang Ngừng nhập (`PRESET_04_PHASE_OUT`): `soLuongThem = 0`.
 */
export function tinhDieuChinhTheoNgayGiao(items, ngayGiaoIso, cauHinhDss, homNayIso = homNayVnIso()) {
  const ds = Array.isArray(items) ? items.filter(Boolean) : [];
  const soNgayCho = ngayGiaoIso ? soNgayGiua(homNayIso, ngayGiaoIso) : null;
  const macDinh = layMacDinhLeadTime(cauHinhDss);
  const gPeak = Number(cauHinhDss?.peakGrowthPercentG ?? cauHinhDss?.tangTruongCaoDiemG ?? 30);

  if (soNgayCho == null || soNgayCho < 0 || ds.length === 0) {
    return {
      soNgayCho,
      tongThem: 0,
      soMaCanBu: 0,
      soMaGiaoSom: 0,
      soMaNguyCoDutHang: 0,
      soNgayThieuLonNhat: 0,
      chiTiet: [],
      chiTietTheoId: new Map(),
    };
  }

  const chiTiet = [];
  const chiTietTheoId = new Map();
  let tongThem = 0;
  let soMaCanBu = 0;
  let soMaGiaoSom = 0;
  let soMaNguyCoDutHang = 0;
  let soNgayThieuLonNhat = 0;

  for (const it of ds) {
    const id = layIdBienThe(it);
    const { lAvg, lMax } = layLeadTimeItem(it, macDinh);
    const kichBan = layKichBan(it, cauHinhDss);
    const laNgungNhap = laKhoaNgungNhap(it);
    const dAvg = layBanTrungBinh(it);
    const doi = layDoi(it);

    const isPeak = kichBan === "PRESET_02_PEAK";
    const lChuan = isPeak ? lMax : lAvg;
    const dEff = isPeak ? dAvg * Math.max(0, 1 + gPeak / 100) : dAvg;

    let soLuongThem = 0;
    let soNgayTre = 0;
    if (!laNgungNhap && dEff > 0.0001 && soNgayCho > lChuan + 1e-9) {
      soNgayTre = Math.round((soNgayCho - lChuan) * 10) / 10;
      soLuongThem = Math.ceil(dEff * (soNgayCho - lChuan) - 1e-9);
      if (soLuongThem < 0) soLuongThem = 0;
    }

    const giaoSom = !laNgungNhap && dAvg > 0.0001 && soNgayCho < lAvg - 1e-9;
    const nguyCoDutHang = !laNgungNhap && dAvg > 0.0001 && doi != null && soNgayCho > doi + 1e-9;
    const soNgayThieuHang = nguyCoDutHang ? Math.max(1, Math.ceil(soNgayCho - doi)) : 0;

    if (soLuongThem > 0) {
      tongThem += soLuongThem;
      soMaCanBu += 1;
    }
    if (giaoSom) {
      soMaGiaoSom += 1;
    }
    if (nguyCoDutHang) {
      soMaNguyCoDutHang += 1;
      if (soNgayThieuHang > soNgayThieuLonNhat) {
        soNgayThieuLonNhat = soNgayThieuHang;
      }
    }

    const muc = {
      id,
      lAvg,
      lMax,
      lChuan,
      dEff,
      soNgayCho,
      soNgayTre,
      soLuongThem,
      giaoSom,
      nguyCoDutHang,
      soNgayThieuHang,
    };
    chiTiet.push(muc);
    if (id != null) {
      chiTietTheoId.set(String(id), muc);
    }
  }

  return {
    soNgayCho,
    tongThem,
    soMaCanBu,
    soMaGiaoSom,
    soMaNguyCoDutHang,
    soNgayThieuLonNhat,
    chiTiet,
    chiTietTheoId,
  };
}
