import { createElement, useState } from "react";
import { Ellipsis } from "lucide-react";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { t } from "@/i18n";
import { cn } from "@/lib/utils";

/**
 * Cột "Thao tác" chuẩn của trang danh sách: các ô vuông 32px viền xám, icon xám,
 * rê chuột đổi màu xanh (nút xóa đổi màu đỏ). Ô tiêu đề cột ghi "Thao tác", căn giữa.
 *
 * Luật chung (như Shopify, GitHub, KiotViet): bấm dòng hoặc bấm tên để mở chi tiết, không đặt nút Xem.
 * Trên dòng chỉ một việc chính (thường là Sửa) và nút ⋯ chứa các việc còn lại; xóa đứng cuối menu, chữ đỏ.
 * Màn nào có ô nào thì ô đó luôn có mặt ở mọi dòng (dòng không có việc thì dùng RowActionSlot).
 * Người dùng không có việc nào ngoài xem thì bỏ hẳn cột.
 *
 * <RowActions>
 *   <RowActionButton icon={SquarePen} label="Chỉnh sửa" onClick={...} />
 *   <RowActionMenu label="Thao tác khác với …" items={[...]} />
 * </RowActions>
 *
 * Bấm nút không làm bấm theo cả dòng (dòng có onClick mở chi tiết), kể cả khi nút đang khóa
 * (nút khóa vẫn nhận chuột để chặn cú bấm và hiện chú thích `label`).
 */
export function RowActions({ children, className }) {
  return (
    <div className={cn("flex items-center justify-center gap-1.5", className)}>
      {children}
    </div>
  );
}

const BASE =
  "inline-flex size-8 shrink-0 items-center justify-center rounded-md border border-bo-border text-bo-muted transition-colors disabled:cursor-not-allowed disabled:opacity-50";
const TONE = {
  default: "hover:border-bo-primary hover:text-bo-primary",
  danger: "hover:border-bo-danger hover:text-bo-danger",
  /** Việc đang chờ (ví dụ "Lưu giá" khi có thay đổi chưa lưu): luôn tô xanh lá để dễ thấy. */
  success: "border-bo-success text-bo-success hover:bg-bo-success-soft",
};

/** label: hiện khi rê chuột và đọc cho trình đọc màn hình (bắt buộc vì nút chỉ có icon). */
export function RowActionButton({
  icon,
  label,
  onClick,
  tone = "default",
  disabled = false,
  className,
}) {
  return (
    <button
      type="button"
      title={label}
      aria-label={label}
      disabled={disabled}
      onClick={(event) => {
        event.stopPropagation();
        onClick?.(event);
      }}
      className={cn(BASE, TONE[tone] ?? TONE.default, className)}
    >
      {createElement(icon, { className: "size-4", "aria-hidden": true })}
    </button>
  );
}

/**
 * Ô trống giữ chỗ một nút: dòng không có việc đó thì các nút còn lại vẫn đứng đúng chỗ như ở dòng khác.
 */
export function RowActionSlot() {
  return <span className="size-8 shrink-0" aria-hidden="true" />;
}

const NUT_MENU = cn(
  BASE,
  TONE.default,
  "focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30 data-[state=open]:border-bo-primary data-[state=open]:text-bo-primary"
);
// Mục bị chặn: giữ chữ giải thích (lý do) đủ đậm để đọc, chỉ làm mờ tên mục. Máy tính bảng: mục cao ~44px cho dễ chạm.
const MUC_MENU =
  "cursor-pointer items-start gap-2 rounded-md px-2.5 py-2 text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900 data-[disabled]:opacity-100 cam-ung:max-lg:py-3";

/**
 * Bấm ra ngoài để đóng menu thì cú bấm đó chỉ đóng menu, không bấm theo dòng bên dưới (mở chi tiết) hay nút khác.
 * Menu không chặn chuột (modal={false}) để bấm sang ⋯ của dòng khác là mở ngay: nút ⋯ mở bằng pointerdown nên
 * nuốt cú click theo sau không ảnh hưởng.
 * Một cờ chung (không cộng dồn bộ nghe), mỗi lần chỉ nuốt đúng một click; hết hạn sau 600 ms (nhấn giữ rồi kéo ra
 * ngoài không thành click) để cú bấm sau vẫn chạy.
 */
let nuotClickDen = 0;
if (typeof document !== "undefined") {
  document.addEventListener(
    "click",
    (event) => {
      if (Date.now() > nuotClickDen) return;
      nuotClickDen = 0;
      event.stopPropagation();
      event.preventDefault();
    },
    { capture: true }
  );
}
function nuotCuBamKeTiep() {
  nuotClickDen = Date.now() + 600;
}

/**
 * Nút ⋯ cuối cột Thao tác: các việc ngoài việc chính của dòng, mỗi mục có chữ và một dòng giải thích.
 * Việc xóa đặt cuối, `tone: "danger"` (chữ đỏ). Mục bị chặn để `disabled` và ghi lý do vào `description`.
 *
 * <RowActionMenu
 *   label={t("Thao tác khác với {{ten}}", { ten })}
 *   items={[
 *     { icon: Eye, label: t("Xem chi tiết"), onSelect: ... },
 *     "separator",
 *     { icon: CirclePause, label: t("Ngừng hoạt động"), description: ..., onSelect: ... },
 *   ]}
 * />
 *
 * Bấm nút hay mục menu không làm bấm theo cả dòng (menu nằm trong cổng nhưng sự kiện React vẫn nổi lên dòng).
 */
export function RowActionMenu({ label, items, className }) {
  const muc = items.filter(Boolean);
  // Menu vừa đóng còn nằm trong trang tới khi hiệu ứng đóng chạy xong (tab chạy nền có thể không chạy hiệu ứng) và vẫn
  // nhận "bấm ra ngoài": chỉ nuốt cú bấm khi menu này đang mở thật.
  const [mo, setMo] = useState(false);
  return (
    <span className="inline-flex" onClick={(event) => event.stopPropagation()}>
      <DropdownMenu modal={false} open={mo} onOpenChange={setMo}>
        <DropdownMenuTrigger asChild>
          <button type="button" title={t("Thao tác khác")} aria-label={label} className={cn(NUT_MENU, className)}>
            <Ellipsis className="size-4" aria-hidden="true" />
          </button>
        </DropdownMenuTrigger>
        <DropdownMenuContent
          align="end"
          onPointerDownOutside={() => {
            if (mo) nuotCuBamKeTiep();
          }}
          className="z-50 w-[288px] rounded-lg border border-bo-border bg-bo-surface p-1 shadow-lg"
        >
          {muc.map((item, i) =>
            item === "separator" ? (
              <DropdownMenuSeparator key={`vach-${i}`} className="my-1 bg-bo-border" />
            ) : (
              <DropdownMenuItem
                key={item.key ?? item.label}
                disabled={item.disabled}
                onSelect={() => item.onSelect?.()}
                className={cn(MUC_MENU, item.tone === "danger" && "focus:bg-bo-danger-soft")}
              >
                {createElement(item.icon, {
                  className: cn(
                    "mt-0.5 size-4 shrink-0",
                    item.disabled ? "text-slate-300" : item.tone === "danger" ? "text-bo-danger" : "text-slate-400"
                  ),
                  "aria-hidden": true,
                })}
                <span className="flex min-w-0 flex-col gap-0.5">
                  <span
                    className={cn(
                      "font-medium",
                      item.disabled ? "text-slate-400" : item.tone === "danger" ? "text-bo-danger" : "text-bo-foreground"
                    )}
                  >
                    {item.label}
                  </span>
                  {item.description ? (
                    <span className="text-xs leading-4 text-bo-muted">{item.description}</span>
                  ) : null}
                </span>
              </DropdownMenuItem>
            )
          )}
        </DropdownMenuContent>
      </DropdownMenu>
    </span>
  );
}

export default RowActions;
