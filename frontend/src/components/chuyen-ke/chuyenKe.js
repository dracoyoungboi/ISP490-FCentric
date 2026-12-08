// Lõi tính của màn Chuyển kệ nội bộ (UC-7.4): hàm thuần, không phụ thuộc React (chạy được bằng node --test).

/** Mã quét / gõ để so khớp: bỏ khoảng trắng hai đầu, không phân biệt hoa thường. */
const chuanMa = (x) => String(x ?? "").trim().toLowerCase();

/** Kệ có giới hạn sức chứa không (null / 0 = không giới hạn). */
export const coGioiHan = (ke) => ke?.sucChua != null && ke.sucChua > 0;

/**
 * Số đã chiếm kệ: đang chứa + hàng chờ nhập (`choNhap`: số đạt của lô đã khóa vào kệ ở phiếu nhập chưa nhập kho, đã giữ
 * chỗ từ lúc khóa lô). Máy chủ bản cũ chưa trả `choNhap` thì coi là 0.
 */
export const daChiemCua = (ke) => Math.max(0, ke?.dangChua ?? 0) + Math.max(0, ke?.choNhap ?? 0);

/** Số còn chỗ của kệ (đã trừ hàng chờ nhập): Infinity khi kệ không giới hạn sức chứa (BR-BIN-05). */
export const conTrongCua = (ke) => (coGioiHan(ke) ? Math.max(0, ke.conTrong ?? ke.sucChua - daChiemCua(ke)) : Infinity);

/** Phần trăm sức chứa quản lý kho được cất vượt ở một kệ (cùng số với máy chủ). */
export const PHAN_TRAM_VUOT = 10;

/** Số được vượt của kệ có sức chứa `sucChua`: 10%, làm tròn lên (kệ 40 → 4, kệ 1 → 1). */
export const tranVuot = (sucChua) => (sucChua > 0 ? Math.ceil((sucChua * PHAN_TRAM_VUOT) / 100) : 0);

/** Số cất được tối đa khi quản lý kho cho vượt: sức chứa + 10% − đã chiếm (Infinity khi không giới hạn). */
export const toiDaVuotCua = (ke) => (coGioiHan(ke) ? Math.max(0, ke.sucChua + tranVuot(ke.sucChua) - daChiemCua(ke)) : Infinity);

/** Số nguyên không âm từ ô nhập; rỗng / sai thì 0. */
export function soNguyen(giaTri) {
  const n = Math.floor(Number(String(giaTri ?? "").replace(/[.\s]/g, "")));
  return Number.isFinite(n) && n > 0 ? n : 0;
}

/** Giỏ hàng chọn chuyển: `{ [loHangId]: soLuong }` → mảng dòng đã chọn (theo thứ tự trên kệ), bỏ dòng 0. */
export function dongDaChon(dsDong, chon) {
  return (dsDong ?? [])
    .map((d) => ({ ...d, soLuong: Math.min(soNguyen(chon?.[d.loHangId]), d.khaDung ?? 0) }))
    .filter((d) => d.soLuong > 0);
}

export const tongSoLuong = (ds) => (ds ?? []).reduce((s, d) => s + (d.soLuong ?? 0), 0);

// ── Kệ đích chốt số theo lô ──
// Mỗi kệ đích `{ ke, vuot?, lo: { [loHangId]: soLuong } }` giữ đúng số của từng lô đã chốt lúc thêm kệ. Đổi số lượng ở
// bảng lô không chia lại các kệ đã chọn: phần tăng thêm nằm ở "chưa có kệ", phần đã xếp kệ không bớt được.

/** Số kệ `d` nhận (tổng các lô đã chốt). */
export const nhanCua = (d) => Object.values(d?.lo ?? {}).reduce((s, x) => s + (x > 0 ? x : 0), 0);

/** Số đã xếp kệ của từng lô: `{ [loHangId]: so }`. */
export function daXepTheoLo(dsDich) {
  const kq = {};
  for (const d of dsDich ?? []) for (const [id, x] of Object.entries(d.lo ?? {})) if (x > 0) kq[id] = (kq[id] ?? 0) + x;
  return kq;
}

/** Kệ đích kèm số nhận (`nhan`), theo thứ tự cất. */
export const phanTheoKe = (dsDich) => (dsDich ?? []).map((d) => ({ ...d, nhan: nhanCua(d) }));

/** Phần chưa có kệ của từng lô đã chọn (theo thứ tự trên kệ nguồn, lô nhập trước trước): `[{ ...dong, con }]`, bỏ lô đủ kệ. */
export function chuaCoKe(dsChon, dsDich) {
  const xep = daXepTheoLo(dsDich);
  return (dsChon ?? []).map((d) => ({ ...d, con: Math.max(0, d.soLuong - (xep[d.loHangId] ?? 0)) })).filter((d) => d.con > 0);
}

/** Lấy `n` sản phẩm từ phần chưa có kệ, lô nhập trước lấy trước: `{ [loHangId]: so }`. */
export function layChuaCoKe(dsChon, dsDich, n) {
  let can = Math.max(0, n);
  const lo = {};
  for (const d of chuaCoKe(dsChon, dsDich)) {
    if (can <= 0) break;
    const x = Math.min(can, d.con);
    lo[d.loHangId] = x;
    can -= x;
  }
  return lo;
}

/** Thêm `n` sản phẩm chưa có kệ vào kệ `ke` (kệ đã có trong danh sách thì cộng thêm vào kệ đó). Trả danh sách mới. */
export function themVaoKe(dsChon, dsDich, ke, n, vuot = false) {
  const lo = layChuaCoKe(dsChon, dsDich, n);
  if (!nhanCua({ lo })) return dsDich ?? [];
  const cu = (dsDich ?? []).find((d) => d.ke.id === ke.id);
  if (!cu) return [...(dsDich ?? []), { ke, ...(vuot ? { vuot: true } : {}), lo }];
  return dsDich.map((d) => {
    if (d !== cu) return d;
    const gop = { ...d.lo };
    for (const [id, x] of Object.entries(lo)) gop[id] = (gop[id] ?? 0) + x;
    return { ...d, ke, lo: gop };
  });
}

/** Kệ `d` còn nhận thêm được bao nhiêu mà không vượt sức chứa (kệ đã cất vượt: 0, muốn thêm phải hỏi lại). */
export const conNhanThemCua = (d) => Math.max(0, conTrongCua(d.ke) - nhanCua(d));

/** Bớt `bot` sản phẩm khỏi các lô của một kệ, lô xếp sau bớt trước. */
function botLo(lo, bot) {
  const kq = { ...lo };
  let con = bot;
  for (const id of Object.keys(kq).reverse()) {
    if (con <= 0) break;
    const x = Math.min(con, kq[id]);
    kq[id] -= x;
    con -= x;
    if (kq[id] <= 0) delete kq[id];
  }
  return kq;
}

/**
 * Cắt các kệ đích cho khớp số đang chọn (số chọn bị kẹp lại sau khi tải lại kệ nguồn, mở lại lượt dở): lô nào đã xếp kệ
 * nhiều hơn số đang chọn thì bớt ở kệ thêm sau cùng trước; kệ hết hàng thì bỏ.
 */
export function catTheoChon(dsDich, dsChon) {
  const chon = Object.fromEntries((dsChon ?? []).map((d) => [d.loHangId, d.soLuong]));
  const du = {};
  for (const [id, x] of Object.entries(daXepTheoLo(dsDich))) if (x > (chon[id] ?? 0)) du[id] = x - (chon[id] ?? 0);
  if (!Object.keys(du).length) return dsDich ?? [];
  const kq = [...(dsDich ?? [])];
  for (let i = kq.length - 1; i >= 0; i -= 1) {
    const lo = { ...kq[i].lo };
    for (const id of Object.keys(lo)) {
      if (!du[id]) continue;
      const x = Math.min(du[id], lo[id]);
      lo[id] -= x;
      du[id] -= x;
      if (lo[id] <= 0) delete lo[id];
    }
    kq[i] = { ...kq[i], lo };
  }
  return kq.filter((d) => nhanCua(d) > 0);
}

/** Dòng gửi máy chủ từ các kệ đích: `[{ loHangId, keDichId, soLuong }]` theo thứ tự cất. */
export function dongGuiTuKe(dsDich) {
  const kq = [];
  for (const d of dsDich ?? []) for (const [id, x] of Object.entries(d.lo ?? {})) if (x > 0) kq.push({ loHangId: Number(id), keDichId: d.ke.id, soLuong: x });
  return kq;
}

/** So khớp mã quét với một dòng trên kệ: mã vạch biến thể, mã SKU hoặc mã lô (không phân biệt hoa thường). */
export function khopMa(dong, ma) {
  const m = chuanMa(ma);
  if (!m) return false;
  return [dong.maVach, dong.maSku, dong.maLo].some((x) => x != null && chuanMa(x) === m);
}

/**
 * Dòng nhận lần quét sản phẩm / lô: trong các dòng khớp mã, dòng còn có thể cộng thêm (chưa chọn hết khả dụng) đầu
 * tiên theo FIFO (danh sách đã xếp lô cũ trước). Không còn dòng nào cộng được thì trả dòng khớp đầu tiên (để báo).
 */
export function dongTheoMaQuet(dsDong, chon, ma) {
  const khop = (dsDong ?? []).filter((d) => khopMa(d, ma));
  return khop.find((d) => soNguyen(chon?.[d.loHangId]) < (d.khaDung ?? 0)) ?? khop[0] ?? null;
}

/**
 * Lý do kệ không dùng được ở vai trò `vaiTro` ("nguon" | "dich"); null = dùng được. Kệ nguồn chỉ bị chặn khi đang kiểm kê
 * (như máy chủ): kệ bảo trì / trạng thái khác vẫn chuyển hàng đi được để giải phóng kệ.
 */
export function lyDoKhongDung(ke, vaiTro) {
  if (!ke?.khoa) return null;
  if (vaiTro === "nguon" && ke.khoa !== "KIEM_KE") return null;
  return ke.khoa;
}

/** Ghi chú tối đa của phiếu chuyển kệ (cột phieu_chuyen_ke.ghi_chu VARCHAR(255)). */
export const TOI_DA_GHI_CHU = 255;

/**
 * Lý do chọn nhanh (BA 6.1 "Ghi chú": dồn kệ, đón hàng mới, bảo trì; mục 1.1: đảo vị trí theo sức mua). Giá trị lưu
 * vào ghi chú của phiếu nên giữ tiếng Việt; màn dịch lúc hiện ra.
 */
// i18n-giu-nguyen: giá trị lưu vào ghi chú phiếu
export const LY_DO_CHUYEN_KE = ["Dồn kệ", "Đón hàng mới", "Bảo trì kệ", "Đảo vị trí bán chạy", "Cất vượt sức chứa"];

/** Ghi chú gửi máy chủ: "Lý do · ghi chú thêm", cắt về {@link TOI_DA_GHI_CHU}; rỗng thì null. */
export function ghepGhiChu(lyDo, ghiChu) {
  const s = [lyDo, String(ghiChu ?? "").trim()].filter(Boolean).join(" · ");
  return s ? s.slice(0, TOI_DA_GHI_CHU) : null;
}

// ───────────────────────── Sơ đồ kệ (màn mở đầu và bước Kệ đích) ─────────────────────────

/** So sánh dãy / hàng / tầng / mã theo thứ tự tự nhiên ("2" trước "10"). */
const tuNhien = (a, b) => String(a ?? "").localeCompare(String(b ?? ""), "vi", { numeric: true });
const coGiaTri = (x) => x != null && String(x).trim() !== "";

/**
 * Xếp kệ của kho lên sơ đồ: khu (theo tên, kệ chưa gán khu xếp cuối) → dãy → lưới hàng × tầng, tầng cao ở trên (tầng
 * 1 sát sàn, như trang Vị trí kho). Kệ thiếu dãy, hàng hoặc tầng (đặt tên riêng) và kệ trùng ô vào nhóm `khac` của khu,
 * xếp theo mã. Trả `[{ khu, soKe, dsDay: [{ day, hang: [...], tang: [...], o: Map("hang|tang" → kệ) }], khac: [kệ] }]`.
 */
export function xepSoDoKe(ds) {
  const theoKhu = new Map();
  for (const k of ds ?? []) {
    const khu = k?.khuVuc || "";
    if (!theoKhu.has(khu)) theoKhu.set(khu, []);
    theoKhu.get(khu).push(k);
  }
  return [...theoKhu.entries()]
    .sort(([a], [b]) => Number(!a) - Number(!b) || tuNhien(a, b))
    .map(([khu, dsKhu]) => {
      const theoDay = new Map();
      const khac = [];
      for (const k of dsKhu) {
        if (!coGiaTri(k.dayKe) || !coGiaTri(k.hangKe) || !coGiaTri(k.tangKe)) {
          khac.push(k);
          continue;
        }
        const day = String(k.dayKe).trim();
        if (!theoDay.has(day)) theoDay.set(day, new Map());
        const o = theoDay.get(day);
        const khoa = `${String(k.hangKe).trim()}|${String(k.tangKe).trim()}`;
        if (o.has(khoa)) khac.push(k);
        else o.set(khoa, k);
      }
      const dsDay = [...theoDay.entries()]
        .sort(([a], [b]) => tuNhien(a, b))
        .map(([day, o]) => {
          const cap = [...o.keys()].map((x) => x.split("|"));
          return {
            day,
            hang: [...new Set(cap.map((x) => x[0]))].sort(tuNhien),
            tang: [...new Set(cap.map((x) => x[1]))].sort((a, b) => tuNhien(b, a)),
            o,
          };
        });
      return { khu, soKe: dsKhu.length, dsDay, khac: khac.sort((a, b) => tuNhien(a.maViTri, b.maViTri)) };
    });
}

/**
 * Các khu của kho để lọc sơ đồ: `[{ khu, soKe, soViec }]` theo tên (khu "" = kệ chưa gán khu, xếp cuối); `soViec` = số
 * kệ cần xử lý trong khu (bảo trì còn hàng, vượt sức chứa).
 */
export function tomTatKhu(ds) {
  const m = new Map();
  for (const k of ds ?? []) {
    const khu = k?.khuVuc || "";
    if (!m.has(khu)) m.set(khu, { khu, soKe: 0, soViec: 0 });
    const x = m.get(khu);
    x.soKe += 1;
    const l = loaiKeNguon(k);
    if (l === "bao-tri" || l === "vuot") x.soViec += 1;
  }
  return [...m.values()].sort((a, b) => Number(!a.khu) - Number(!b.khu) || tuNhien(a.khu, b.khu));
}

/** Số lấy được của kệ: đang chứa trừ phần giữ cho phiếu nhặt (`choNhat`, máy chủ chưa trả thì coi là 0). */
export const layDuocCua = (ke) => Math.max(0, (ke?.dangChua ?? 0) - (ke?.choNhat ?? 0));

/** Kệ đang chứa quá sức chứa (quản lý kho đã cho cất vượt). */
export const vuotSucChua = (ke) => coGioiHan(ke) && (ke.dangChua ?? 0) > ke.sucChua;

/**
 * Loại kệ ở bước Kệ nguồn (chọn kệ để lấy hàng): "khoa" (đang kiểm kê) · "trong" · "giu-het" (toàn bộ đang giữ cho
 * phiếu nhặt) · "bao-tri" · "vuot" · "co-hang". Ba loại đầu không chọn được.
 */
export function loaiKeNguon(ke) {
  if (lyDoKhoaGoiY(ke, "nguon") === "KIEM_KE") return "khoa";
  if ((ke?.dangChua ?? 0) <= 0) return "trong";
  if (layDuocCua(ke) <= 0) return "giu-het";
  if (ke.khoa === "BAO_TRI" || ke.trangThai === "BAO_TRI") return "bao-tri";
  if (vuotSucChua(ke)) return "vuot";
  return "co-hang";
}

export const KE_NGUON_KHONG_CHON = new Set(["khoa", "trong", "giu-het"]);

/** Bộ lọc của sơ đồ ở bước Kệ nguồn: "tat-ca" · "co-hang" (lấy được hàng) · "bao-tri" · "vuot". */
export function khopLocNguon(ke, loc) {
  const l = loaiKeNguon(ke);
  if (loc === "co-hang") return !KE_NGUON_KHONG_CHON.has(l);
  if (loc === "bao-tri" || loc === "vuot") return l === loc;
  return true;
}

/**
 * Kệ cần xử lý ở màn mở đầu: kệ bảo trì còn hàng lấy được (chuyển đi để sửa kệ) và kệ vượt sức chứa (chuyển bớt phần
 * dư). Bỏ kệ đang kiểm kê. Trả `[{ loai: "bao-tri" | "vuot", ke, so }]`, `so` = số lấy được / số dư.
 */
export function keCanXuLy(ds) {
  const kq = [];
  for (const k of ds ?? []) {
    const l = loaiKeNguon(k);
    if (l === "bao-tri") kq.push({ loai: "bao-tri", ke: k, so: layDuocCua(k) });
    else if (l === "vuot") kq.push({ loai: "vuot", ke: k, so: k.dangChua - k.sucChua });
  }
  return kq.sort((a, b) => Number(a.loai !== "bao-tri") - Number(b.loai !== "bao-tri") || tuNhien(a.ke.maViTri, b.ke.maViTri));
}

/**
 * Loại kệ ở bước Kệ đích khi còn `can` sản phẩm chưa có chỗ: "nguon" · "khoa" (đang kiểm kê) · "khong-nhan" (bảo trì,
 * trạng thái khác) · "day" (hết chỗ: quản lý kho cất vượt được tới 10% sức chứa) · "du" · "thieu" (ít chỗ hơn, hỏi tách
 * cất). Chỗ trống đã trừ hàng chờ nhập.
 */
export function loaiKeDich(ke, { keNguonId, can = 0 } = {}) {
  if (ke?.id === keNguonId) return "nguon";
  const khoa = lyDoKhoaGoiY({ ...ke, sucChua: null }, "dich");
  if (khoa === "KIEM_KE") return "khoa";
  if (khoa) return "khong-nhan";
  if (!coGioiHan(ke)) return "du";
  const con = conTrongCua(ke);
  return con <= 0 ? "day" : con >= can ? "du" : "thieu";
}

/**
 * Sau khi máy chủ từ chối vì số trên kệ đã đổi: cập nhật các kệ đích đã chọn theo danh sách kệ vừa tải (`dsKeMoi`,
 * dạng ds-ke). Bỏ kệ đã bị khóa, kệ không còn chỗ (kệ quản lý kho cho cất vượt: không còn chỗ kể cả phần 10% được
 * vượt); kệ còn lại giữ nguyên thứ tự. Kệ giờ chứa ít hơn số đã chốt thì bớt phần dư (về lại "chưa có kệ") và đánh dấu
 * `vuaDoi`. Kệ không có trong danh sách mới giữ nguyên. Trả `{ dsDich, bo: [mã kệ] }`.
 */
export function capNhatKeDich(dsDich, dsKeMoi) {
  const moi = new Map((dsKeMoi ?? []).map((k) => [k.id, k]));
  const bo = [];
  const giu = [];
  for (const d of dsDich ?? []) {
    const k = moi.get(d.ke?.id);
    if (!k) {
      giu.push(d);
      continue;
    }
    const ke = { ...d.ke, trangThai: k.trangThai, khoa: k.khoa ?? null, sucChua: k.sucChua, dangChua: k.dangChua, choNhap: k.choNhap ?? 0, conTrong: null };
    ke.conTrong = k.sucChua ? conTrongCua(ke) : null;
    const khoa = lyDoKhoaGoiY({ ...ke, sucChua: null }, "dich");
    if (khoa || (d.vuot ? toiDaVuotCua(ke) <= 0 : conTrongCua(ke) <= 0)) {
      bo.push(ke.maViTri);
      continue;
    }
    const sucNhan = d.vuot ? Math.max(conTrongCua(ke), toiDaVuotCua(ke)) : conTrongCua(ke);
    const du = nhanCua(d) - sucNhan;
    giu.push({ ...d, ke, lo: du > 0 ? botLo(d.lo, du) : d.lo, vuaDoi: du > 0 });
  }
  return { dsDich: giu, bo };
}

/** Số còn lại của từng lô sau khi gửi `dongGui` (chuyển phần đã có chỗ): `{ [loHangId]: so }`, bỏ lô đã hết. */
export function conLaiTheoLo(dsChon, dongGui) {
  const da = {};
  for (const d of dongGui ?? []) da[d.loHangId] = (da[d.loHangId] ?? 0) + d.soLuong;
  const kq = {};
  for (const d of dsChon ?? []) {
    const con = d.soLuong - (da[d.loHangId] ?? 0);
    if (con > 0) kq[d.loHangId] = con;
  }
  return kq;
}

/** Gom dòng đã gửi theo kệ đích (giữ thứ tự cất): `[{ keDichId, dong: [...], tong }]`. */
export function gomTheoKeDich(dong) {
  const theoKe = new Map();
  for (const d of dong ?? []) {
    if (!theoKe.has(d.keDichId)) theoKe.set(d.keDichId, { keDichId: d.keDichId, dong: [], tong: 0 });
    const g = theoKe.get(d.keDichId);
    g.dong.push(d);
    g.tong += d.soLuong;
  }
  return [...theoKe.values()];
}

/** Danh sách kệ dùng gần đây (mới nhất trước, không trùng, tối đa `toiDa`). */
export function themKeGanDay(ds, ma, toiDa = 5) {
  const m = String(ma ?? "").trim();
  if (!m) return ds ?? [];
  return [m, ...(ds ?? []).filter((x) => x !== m)].slice(0, toiDa);
}

const SO_GOI_Y_GAN_DAY = 5;
const SO_GOI_Y_CO_HANG = 5;
const SO_GOI_Y_LOC = 30;

/**
 * Lý do một kệ không chọn được ở vai trò `vaiTro` trong danh sách gợi ý mã kệ (null = chọn được):
 * KIEM_KE (cả hai vai trò) · BAO_TRI / DAY / KHAC (kệ đích) · TRONG (kệ nguồn không có hàng).
 */
export function lyDoKhoaGoiY(ke, vaiTro) {
  const tt = ke?.trangThai;
  // `khoa` từ máy chủ tính cả khóa theo đợt kiểm kê đang mở (kệ chưa đổi trạng thái vẫn bị khóa)
  if (ke?.khoa === "KIEM_KE" || tt === "KHOA_KIEM_KE") return "KIEM_KE";
  if (vaiTro === "dich") {
    if (ke?.khoa === "BAO_TRI" || ke?.khoa === "KHAC") return ke.khoa;
    if (tt === "BAO_TRI") return "BAO_TRI";
    if (tt && tt !== "HOAT_DONG" && tt !== "DAY_HANG") return "KHAC";
    if (ke.sucChua && daChiemCua(ke) >= ke.sucChua) return "DAY";
    return null;
  }
  return (ke?.dangChua ?? 0) <= 0 ? "TRONG" : null;
}

/**
 * Danh sách gợi ý mã kệ cho ô quét (thay datalist của trình duyệt). `ds`: kệ của kho `{ id, maViTri, khuVuc, trangThai,
 * sucChua, dangChua }`; `q`: chữ đang gõ; `vaiTro`: "nguon" | "dich"; `keNguonId`: bỏ kệ nguồn khỏi gợi ý kệ đích;
 * `can`: số còn phải cất (chia nhóm đủ chỗ / thiếu chỗ); `ganDay`: mã kệ dùng gần đây (mới nhất trước).
 * Trả `{ nhom: [{ ma, ten, ds }], chonDuoc: [kệ theo thứ tự hiện], tong }`; mỗi kệ có thêm `khoa` (lyDoKhoaGoiY),
 * `conTrong` (null = không giới hạn), `thieu`, `ganDay`.
 * - Chưa gõ: kệ nguồn = dùng gần đây + kệ đang có hàng nhiều nhất; kệ đích = để trống (cột Kệ đích đã có gợi ý).
 * - `tatCa`: chưa gõ vẫn liệt kê như đang gõ (bảng chọn kệ trên điện thoại).
 * - Đang gõ: lọc theo mã (không phân biệt hoa thường), kệ nguồn gom theo khu; kệ đích chia 3 nhóm đủ chỗ / thiếu chỗ /
 *   không nhận hàng.
 */
export function locGoiYKe(ds, { q = "", vaiTro = "nguon", keNguonId = null, can = 0, ganDay = [], tatCa = false } = {}) {
  const tim = String(q ?? "").trim().toLowerCase();
  const thuTuGanDay = new Map((ganDay ?? []).map((m, i) => [String(m).toLowerCase(), i]));
  const moRong = (ds ?? [])
    .filter((k) => k && k.id !== keNguonId)
    .map((k) => {
      const conTrong = k.sucChua ? Math.max(0, k.sucChua - daChiemCua(k)) : null;
      const khoa = lyDoKhoaGoiY(k, vaiTro);
      return {
        ...k,
        khoa,
        conTrong,
        thieu: vaiTro === "dich" && !khoa && conTrong != null && can > 0 && conTrong < can,
        ganDay: thuTuGanDay.has(String(k.maViTri).toLowerCase()),
      };
    });
  const theoMa = (a, b) => String(a.maViTri).localeCompare(String(b.maViTri), "vi", { numeric: true });
  let nhom = [];
  if (!tim && !tatCa) {
    if (vaiTro === "dich") return { nhom: [], chonDuoc: [], tong: 0 };
    const gan = moRong
      .filter((k) => k.ganDay)
      .sort((a, b) => thuTuGanDay.get(String(a.maViTri).toLowerCase()) - thuTuGanDay.get(String(b.maViTri).toLowerCase()))
      .slice(0, SO_GOI_Y_GAN_DAY);
    const coHang = moRong
      .filter((k) => !k.ganDay && !k.khoa)
      .sort((a, b) => (b.dangChua ?? 0) - (a.dangChua ?? 0) || theoMa(a, b))
      .slice(0, SO_GOI_Y_CO_HANG);
    nhom = [
      { ma: "gan-day", ten: "GAN_DAY", ds: gan },
      { ma: "co-hang", ten: "CO_HANG", ds: coHang },
    ];
  } else {
    const khop = moRong.filter((k) => String(k.maViTri).toLowerCase().includes(tim));
    // Khớp từ đầu mã lên trước, rồi theo mã
    khop.sort((a, b) => Number(!String(a.maViTri).toLowerCase().startsWith(tim)) - Number(!String(b.maViTri).toLowerCase().startsWith(tim)) || theoMa(a, b));
    const gioiHan = khop.slice(0, SO_GOI_Y_LOC);
    if (vaiTro === "dich") {
      const du = gioiHan.filter((k) => !k.khoa && !k.thieu).sort((a, b) => (a.conTrong ?? Infinity) - (b.conTrong ?? Infinity) || theoMa(a, b));
      nhom = [
        { ma: "du-cho", ten: "DU_CHO", ds: du },
        { ma: "thieu-cho", ten: "THIEU_CHO", ds: gioiHan.filter((k) => !k.khoa && k.thieu) },
        { ma: "khong-nhan", ten: "KHONG_NHAN", ds: gioiHan.filter((k) => k.khoa) },
      ];
    } else {
      const theoKhu = new Map();
      for (const k of gioiHan) {
        const khu = k.khuVuc || "";
        if (!theoKhu.has(khu)) theoKhu.set(khu, []);
        theoKhu.get(khu).push(k);
      }
      nhom = [...theoKhu.entries()].map(([khu, d]) => ({ ma: `khu-${khu}`, ten: khu, khu: true, ds: d }));
    }
    const ketQua = nhom.filter((n) => n.ds.length);
    return { nhom: ketQua, chonDuoc: ketQua.flatMap((n) => n.ds).filter((k) => !k.khoa), tong: khop.length };
  }
  const ketQua = nhom.filter((n) => n.ds.length);
  return { nhom: ketQua, chonDuoc: ketQua.flatMap((n) => n.ds).filter((k) => !k.khoa), tong: ketQua.reduce((s, n) => s + n.ds.length, 0) };
}
