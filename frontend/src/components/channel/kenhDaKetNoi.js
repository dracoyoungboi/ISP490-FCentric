import { useSyncExternalStore } from "react";
import { kenhBanHangService } from "@/services/kenhBanHangService";
import { daKetNoi, sucKhoeKenh } from "@/components/channel/ketNoiKenh";

/**
 * Các sàn đã kết nối (mã kênh) cho menu bên trái: BackofficeLayout tải một lần khi vào khung quản trị,
 * các trang tải lại sau khi kết nối hoặc ngắt kết nối (KH mục B.1). Nhớ danh sách lần trước trong trình duyệt
 * để menu không nháy mất mục sàn trong lúc chờ máy chủ.
 */
const KHOA_NHO = "fc:kenh-da-ket-noi";

function docNho() {
  try {
    const ds = JSON.parse(window.localStorage.getItem(KHOA_NHO) ?? "[]");
    return Array.isArray(ds) ? ds.filter((ma) => typeof ma === "string") : [];
  } catch {
    return [];
  }
}

function ghiNho(ds) {
  try {
    window.localStorage.setItem(KHOA_NHO, JSON.stringify(ds));
  } catch {
    // Trình duyệt chặn lưu: lần sau menu chờ máy chủ trả lời mới hiện mục sàn
  }
}

let maDaKetNoi = typeof window === "undefined" ? [] : docNho();
let sucKhoeTheoKenh = {};
const nguoiNghe = new Set();
let lanTai = 0;

function datTrangThaiKenh(ds, banDoSucKhoe) {
  const dsKhac = ds.length !== maDaKetNoi.length || ds.some((ma, i) => ma !== maDaKetNoi[i]);
  const skCuKeys = Object.keys(sucKhoeTheoKenh);
  const skMoiKeys = Object.keys(banDoSucKhoe);
  const skKhac =
    skCuKeys.length !== skMoiKeys.length ||
    skMoiKeys.some((k) => {
      const a = sucKhoeTheoKenh[k];
      const b = banDoSucKhoe[k];
      return !a || a.trangThaiSucKhoe !== b.trangThaiSucKhoe || a.tamNgungTuDong !== b.tamNgungTuDong || a.lyDoLoiKenh !== b.lyDoLoiKenh;
    });
  if (!dsKhac && !skKhac) return;
  if (dsKhac) {
    maDaKetNoi = ds;
    ghiNho(ds);
  }
  if (skKhac) {
    sucKhoeTheoKenh = banDoSucKhoe;
  }
  nguoiNghe.forEach((nghe) => nghe());
}

/** Tải lại danh sách sàn đã kết nối và sức khỏe gian hàng; lỗi thì giữ danh sách cũ. */
export async function taiLaiKenhDaKetNoi() {
  const lan = ++lanTai;
  try {
    const ds = await kenhBanHangService.getDanhSachKetNoi();
    if (lan !== lanTai) return;
    // GET gốc trả cả kênh trạng thái "loi" / "tam_dung": giữ gian hàng mở được trang để người dùng xử lý sự cố
    const daMo = ds.filter((k) => daKetNoi(k));
    const banDoSucKhoe = {};
    for (const k of daMo) {
      const ma = String(k?.maKenh ?? "").toUpperCase();
      if (ma) banDoSucKhoe[ma] = sucKhoeKenh(k);
    }
    datTrangThaiKenh(
      [...new Set(daMo.map((k) => String(k?.maKenh ?? "").toUpperCase()).filter(Boolean))].sort(),
      banDoSucKhoe,
    );
  } catch {
    // Giữ danh sách cũ
  }
}

function dangKy(nghe) {
  nguoiNghe.add(nghe);
  return () => nguoiNghe.delete(nghe);
}

/** Mảng mã kênh đã kết nối ("LAZADA", "SHOPIFY"…), đổi khi tải lại xong. */
export function useKenhDaKetNoi() {
  return useSyncExternalStore(dangKy, () => maDaKetNoi, () => maDaKetNoi);
}

/** Bản đồ sức khỏe kênh theo mã kênh { SHOPIFY: { coSuCo, trangThaiSucKhoe, tamNgungTuDong, lyDoLoiKenh } }. */
export function useSucKhoeKenh() {
  return useSyncExternalStore(dangKy, () => sucKhoeTheoKenh, () => sucKhoeTheoKenh);
}
