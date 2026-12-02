import NutGiaiThich from "@/components/shared/NutGiaiThich";
import { t } from "@/i18n";

/*
 * Nội dung các chữ "i" của màn Báo cáo doanh thu (doanh thu gồm thuế GTGT, chốt 02/12/2026). Máy chủ không trả số thuế
 * của kỳ nên hộp không ghi con số thuế cụ thể, chỉ chỉ sang màn Xuất dữ liệu kế toán cho số chưa thuế.
 */

const DS = "mt-1.5 list-disc space-y-1 pl-[18px]";
const PHU = "mt-2 text-bo-muted";

/**
 * Chữ "i" đặt trong một vùng bấm được khác (ô chỉ số là tab): chặn sự kiện bấm / phím nổi lên để bấm "i" hay bấm trong
 * hộp (hộp nằm ở portal nhưng sự kiện React vẫn nổi theo cây component) không đổi chỉ số đang xem.
 */
function ChanNoi({ children }) {
  const chan = (e) => e.stopPropagation();
  return <span className="inline-flex shrink-0" onClick={chan} onKeyDown={chan}>{children}</span>;
}

/** Chữ kèm nút "i" ngay sau, đặt trong ô `scope` của thẻ (ô đó cắt chữ tràn): chừa lề để viền nhấn phím không bị cắt. */
export function KemGiaiThich({ chu, children }) {
  return (
    <span className="inline-flex items-center gap-0.5 p-0.5 align-middle">
      {chu}
      {children}
    </span>
  );
}

const AMIS = () => <p className={PHU}>{t("Sổ kế toán trên AMIS ghi doanh thu chưa thuế; số chưa thuế xem ở màn Xuất dữ liệu kế toán.")}</p>;

export function GiaiThichChiSo({ ma, coGiaVon }) {
  if (ma === "doanhThu") {
    return (
      <ChanNoi>
        <NutGiaiThich label={t("Doanh thu tính thế nào")} tieuDe={t("Doanh thu tính thế nào")}>
          <p>{t("Tiền khách trả cho đơn, gồm thuế GTGT và phí giao, đã trừ giảm giá.")}</p>
          <ul className={DS}>
            <li>{t("Tính vào ngày đơn xuất đủ hàng, không theo ngày tạo đơn hay ngày thu tiền.")}</li>
            <li>{t("Đơn sàn (Shopee, Lazada, TikTok Shop) tính số tiền sàn trả về, đã trừ phí sàn.")}</li>
            <li>{t("Hàng khách trả tại quầy trừ đủ số tiền hoàn vào ngày trả; đơn sàn bị hoàn trừ cả đơn vào ngày hoàn.")}</li>
            {coGiaVon ? <li>{t("Vì sao gồm thuế: giá vốn là giá mua đã gồm thuế, nên doanh thu cũng gồm thuế thì lãi gộp mới đúng.")}</li> : null}
          </ul>
          {coGiaVon ? <AMIS /> : null}
        </NutGiaiThich>
      </ChanNoi>
    );
  }
  if (ma === "loiNhuan") {
    return (
      <ChanNoi>
        <NutGiaiThich label={t("Lợi nhuận gộp tính thế nào")} tieuDe={t("Lợi nhuận gộp")}>
          <p>{t("Lợi nhuận gộp = doanh thu − giá vốn, cả hai đều gồm thuế GTGT. Biên lãi = lợi nhuận gộp ÷ doanh thu.")}</p>
          <ul className={DS}>
            <li>{t("Chưa trừ chi phí bán hàng: phí sàn đã nằm trong doanh thu đơn sàn, còn tiền giao hàng, lương, mặt bằng thì chưa trừ.")}</li>
            <li>{t("Hàng trả đạt nhập lại kho được cộng lại giá vốn; hàng lỗi vẫn tính giá vốn vì là hàng mất.")}</li>
          </ul>
        </NutGiaiThich>
      </ChanNoi>
    );
  }
  if (ma === "giaVon") {
    return (
      <ChanNoi>
        <NutGiaiThich label={t("Giá vốn tính thế nào")} tieuDe={t("Giá vốn")}>
          <p>{t("Giá mua của đúng lô hàng đã xuất cho từng đơn (theo phiếu xuất kho), gồm thuế GTGT như trên hóa đơn mua.")}</p>
          <ul className={DS}>
            <li>{t("Hàng khách trả đạt nhập lại kho: trừ lại giá vốn vào ngày trả.")}</li>
            <li>{t("Hàng trả lỗi: vẫn tính giá vốn.")}</li>
            <li>{t("Đơn sàn bị hoàn: trừ lại toàn bộ giá vốn vào ngày hoàn.")}</li>
          </ul>
          <p className={PHU}>{t("Khi xuất sang AMIS, giá vốn được tách thuế riêng.")}</p>
        </NutGiaiThich>
      </ChanNoi>
    );
  }
  if (ma === "soDon") {
    return (
      <ChanNoi>
        <NutGiaiThich label={t("Đơn đã giao đếm thế nào")} tieuDe={t("Đơn đã giao")}>
          <p>{t("Số đơn bán đã xuất đủ hàng trong kỳ, trừ đơn bị hoàn và đơn khách đã trả hết. Đơn khách chỉ trả một phần vẫn được đếm.")}</p>
          <p className={PHU}>{t("TB / đơn = doanh thu (gồm thuế) ÷ số đơn đã giao.")}</p>
        </NutGiaiThich>
      </ChanNoi>
    );
  }
  return null;
}

export function GiaiThichTienThu() {
  return (
    <NutGiaiThich label={t("Vì sao tiền thu khác doanh thu")} tieuDe={t("Vì sao tiền thu khác doanh thu")}>
      <p>{t("Đây là tiền thật sự vào quầy và vào tài khoản, tính theo ngày thu tiền. Cùng gồm thuế như doanh thu, nhưng vẫn khác số vì:")}</p>
      <ul className={DS}>
        <li>{t("Doanh thu tính theo ngày giao; tiền có thể thu trước hoặc sau ngày giao.")}</li>
        <li>{t("Hoàn tiền tính cho cửa hàng nhận trả; doanh thu trừ hàng trả vào cửa hàng đã bán.")}</li>
        <li>{t("Tiền đơn sàn và Shopify chưa về tay cửa hàng nên ghi riêng ở dòng cuối, không cộng vào Đã thu.")}</li>
      </ul>
    </NutGiaiThich>
  );
}

export function GiaiThichThuOnline() {
  return (
    <NutGiaiThich label={t("Thu qua kênh online là gì")} tieuDe={t("Thu qua kênh online")}>
      <p>{t("Tiền của đơn sàn và đơn cửa hàng Shopify đã giao trong kỳ, gồm thuế. Tiền này chưa về tài khoản cửa hàng ngay, cần đối soát với từng kênh.")}</p>
      <ul className={DS}>
        <li>{t("Sàn (Shopee, Lazada, TikTok Shop) giữ tiền khách trả rồi chuyển về sau khi trừ phí.")}</li>
        <li>{t("Shopify không phải sàn thu hộ: khách trả qua cổng thanh toán của cửa hàng hoặc trả khi nhận hàng.")}</li>
        <li>{t("Đơn đã bị hoàn không tính.")}</li>
      </ul>
    </NutGiaiThich>
  );
}

export function GiaiThichKenh() {
  return (
    <NutGiaiThich label={t("Cách tính theo kênh bán")} tieuDe={t("Theo kênh bán")}>
      <p>{t("Tổng các kênh bằng doanh thu cả kỳ ở đầu trang.")}</p>
      <ul className={DS}>
        <li>{t("Hàng khách mang tới quầy trả luôn trừ vào Bán tại quầy: quầy là nơi nhận trả và hoàn tiền. Trừ vào ngày trả, kể cả khi đơn bán ở kỳ trước.")}</li>
        <li>{t("Số đơn bị hoàn đếm theo kỳ bán: đơn bán trong kỳ này mà tới nay đã bị hoàn hoặc khách đã trả hết, kể cả khi hoàn ở kỳ sau.")}</li>
        <li>{t("Số đơn đã trừ các đơn bị hoàn, trả hết trong kỳ, nên khớp ô Đơn đã giao.")}</li>
      </ul>
    </NutGiaiThich>
  );
}

export function GiaiThichNhanVien() {
  return (
    <NutGiaiThich label={t("Người lập đơn là ai")} tieuDe={t("Theo nhân viên")}>
      <p>{t("Tính theo người lập đơn:")}</p>
      <ul className={DS}>
        <li>{t("Đơn tại quầy: thu ngân chốt đơn.")}</li>
        <li>{t("Đơn bán thường: người tạo đơn, không phải người duyệt hay người xuất kho.")}</li>
        <li>{t("Hàng khách trả trừ vào người đã bán đơn gốc, không phải người nhận trả.")}</li>
        <li>{t("Đơn sàn và Shopify tự đồng bộ về nên gom ở dòng Đơn sàn.")}</li>
      </ul>
    </NutGiaiThich>
  );
}

/** moiKy: "ngày" / "tháng" / "năm" (đã dịch); coTruoc: có nét cùng kỳ năm trước. */
export function GiaiThichBieuDo({ moiKy, coTruoc }) {
  return (
    <NutGiaiThich label={t("Đọc biểu đồ")} tieuDe={t("Đọc biểu đồ")}>
      <p>{t("Mỗi cột là số của một {{moiKy}}, tính theo ngày giao hàng. Kỳ có hàng trả, hàng hoàn nhiều hơn hàng bán thì số âm, cột nằm dưới mốc 0.", { moiKy })}</p>
      {coTruoc ? <p className="mt-1.5">{t("Nét đứt là cùng kỳ năm trước.")}</p> : null}
    </NutGiaiThich>
  );
}

export function GiaiThichBang({ coGiaVon, coThu }) {
  return (
    <NutGiaiThich label={t("Các cột của bảng")} tieuDe={t("Các cột của bảng")}>
      <ul className="list-disc space-y-1 pl-[18px]">
        <li>
          {coGiaVon
            ? t("Doanh thu, Giá vốn, Lợi nhuận gộp: gồm thuế GTGT, theo ngày giao (hàng trả theo ngày trả). Doanh thu gồm cả phí giao.")
            : t("Doanh thu: gồm thuế GTGT và phí giao, theo ngày giao (hàng trả theo ngày trả).")}
        </li>
        {coThu ? <li>{t("Tiền mặt, Chuyển khoản, Hoàn: theo ngày thu hoặc ngày hoàn tiền, nên có ngày có tiền thu mà không có doanh thu.")}</li> : null}
        <li>{t("Đơn: đơn xuất đủ trong kỳ trừ đơn bị hoàn, trả hết trong kỳ; có thể âm.")}</li>
      </ul>
      {coGiaVon ? <AMIS /> : null}
    </NutGiaiThich>
  );
}
