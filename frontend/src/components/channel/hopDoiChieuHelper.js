/**
 * Các hàm thuần khởi tạo và đóng gói dữ liệu cho hộp đối chiếu hai bước khi tải sản phẩm từ sàn.
 */

const MAU_MAC_DINH = "Mặc định"; // i18n-giu-nguyen: giá trị mặc định gửi về máy chủ để tạo thuộc tính gốc
const SIZE_MAC_DINH = "Freesize";
const CHAT_LIEU_MAC_DINH = "Khác"; // i18n-giu-nguyen: giá trị mặc định gửi về máy chủ để tạo thuộc tính gốc

/** Tạo danh sách sản phẩm mới có thể tích chọn và chỉnh tên màu sắc / kích cỡ / chất liệu. */
export function taoTrangThaiNhapTuSan(sanPhamMoiTrenSan = []) {
  if (!Array.isArray(sanPhamMoiTrenSan)) return [];
  return sanPhamMoiTrenSan.map((sp, idx) => ({
    key: String(sp.maSanPhamChaSan || `sp-${idx}`),
    chon: true,
    maSanPhamChaSan: sp.maSanPhamChaSan ?? null,
    tenSanPham: sp.tenSanPham ?? "",
    moTa: sp.moTa ?? null,
    anhDaiDien: sp.anhDaiDien ?? null,
    trangThaiSan: sp.trangThaiSan ?? null,
    bienThes: Array.isArray(sp.bienThes)
      ? sp.bienThes.map((bt, bIdx) => {
          const mauGoc = bt.mauSac || MAU_MAC_DINH;
          const sizeGoc = bt.kichCo || SIZE_MAC_DINH;
          const chatLieuGoc = bt.chatLieu || CHAT_LIEU_MAC_DINH;
          return {
            key: String(bt.maSanPhamKenh || `${idx}-${bIdx}`),
            maSanPhamKenh: bt.maSanPhamKenh ?? "",
            maSkuSan: bt.maSkuSan ?? "",
            tenBienThe: bt.tenBienThe ?? "",
            mauSacGoc: mauGoc,
            sizeGoc,
            chatLieuGoc,
            tenMauSac: mauGoc,
            tenSize: sizeGoc,
            tenChatLieu: chatLieuGoc,
            mauSacGoiYId: bt.mauSacGoiYId ?? null,
            kichCoGoiYId: bt.kichCoGoiYId ?? null,
            chatLieuGoiYId: bt.chatLieuGoiYId ?? null,
            taoMoiMauSac: Boolean(bt.taoMoiMauSac),
            taoMoiKichCo: Boolean(bt.taoMoiKichCo),
            taoMoiChatLieu: Boolean(bt.taoMoiChatLieu),
            giaBan: bt.giaBanSan ?? 0,
          };
        })
      : [],
  }));
}

/** Tạo danh sách sai lệch của các SKU đã liên kết với tick mặc định theo loại sai lệch. */
export function taoTrangThaiSaiLech(saiLechDaLienKet = []) {
  if (!Array.isArray(saiLechDaLienKet)) return [];
  return saiLechDaLienKet.map((muc) => ({
    ...muc,
    capNhatTen: Boolean(muc.lechTen),
    capNhatGia: Boolean(muc.lechGia),
  }));
}

/** Đóng gói payload gửi POST /nhap-tu-san cho các sản phẩm đang được tick chọn. */
export function dongGoiPayloadNhapTuSan(rows = []) {
  const sanPhams = (Array.isArray(rows) ? rows : [])
    .filter((r) => r.chon && Array.isArray(r.bienThes) && r.bienThes.length > 0)
    .map((r) => ({
      maSanPhamChaSan: r.maSanPhamChaSan || null,
      tenSanPham: String(r.tenSanPham || "").trim(),
      moTa: r.moTa || null,
      bienThes: r.bienThes.map((bt) => {
        const mauMoi = String(bt.tenMauSac || "").trim() || MAU_MAC_DINH;
        const sizeMoi = String(bt.tenSize || "").trim() || SIZE_MAC_DINH;
        const chatLieuMoi = String(bt.tenChatLieu || "").trim() || CHAT_LIEU_MAC_DINH;
        const giuMauGoiY = mauMoi === String(bt.mauSacGoc || "").trim();
        const giuSizeGoiY = sizeMoi === String(bt.sizeGoc || "").trim();
        const giuChatLieuGoiY = chatLieuMoi === String(bt.chatLieuGoc || "").trim();
        return {
          maSanPhamKenh: bt.maSanPhamKenh,
          maSkuSan: bt.maSkuSan || null,
          mauSacId: giuMauGoiY ? bt.mauSacGoiYId : null,
          tenMauSac: mauMoi,
          sizeId: giuSizeGoiY ? bt.kichCoGoiYId : null,
          tenSize: sizeMoi,
          chatLieuId: giuChatLieuGoiY ? bt.chatLieuGoiYId : null,
          tenChatLieu: chatLieuMoi,
          giaBan: bt.giaBan != null && bt.giaBan !== "" ? Number(bt.giaBan) : 0,
        };
      }),
    }))
    .filter((sp) => sp.tenSanPham.length > 0);
  return { sanPhams };
}

/** Đóng gói payload gửi POST /cap-nhat-tu-san cho các dòng có chọn cập nhật tên hoặc giá. */
export function dongGoiPayloadCapNhatTuSan(diffRows = []) {
  const mucs = (Array.isArray(diffRows) ? diffRows : [])
    .filter((r) => r.lienKetId != null && ((r.capNhatTen && r.lechTen) || (r.capNhatGia && r.lechGia)))
    .map((r) => ({
      lienKetId: r.lienKetId,
      capNhatTen: Boolean(r.capNhatTen && r.lechTen),
      tenMoi: r.capNhatTen && r.lechTen ? r.tenTrenSan : null,
      capNhatGia: Boolean(r.capNhatGia && r.lechGia),
      giaMoi: r.capNhatGia && r.lechGia ? r.giaTrenSan : null,
    }));
  return { mucs };
}
