import { t } from "@/i18n";
import { cn } from "@/lib/utils";
import { KICH_BAN_CONG_THUC, NGHIA_KY_HIEU } from "@/constants/goiYNhapHang";

/**
 * Công thức dựng như toán học, không thêm thư viện: biến in nghiêng, tên viết tắt chữ đứng, phân số hai tầng,
 * ngoặc làm tròn lên ⌈ ⌉. Các dòng của một khối căn theo dấu bằng. Phép nhân luôn ghi rõ "×" (yêu cầu BA).
 */
function Bien({ children, chiSo }) {
  return (
    <span className="whitespace-nowrap">
      <i className="font-serif">{children}</i>
      {chiSo ? <sub className="text-[0.7em] not-italic">{chiSo}</sub> : null}
    </span>
  );
}

function Ten({ children }) {
  return <span className="font-serif">{children}</span>;
}

function Chu({ children }) {
  return <span className="font-sans text-[0.92em]">{children}</span>;
}

function Nhan() {
  return <span className="mx-1 font-serif">×</span>;
}

function Dau({ children }) {
  return <span className="mx-1 font-serif">{children}</span>;
}

function PhanSo({ tu, mau }) {
  return (
    <span className="mx-0.5 inline-flex flex-col items-center align-middle leading-tight">
      <span className="border-b border-current px-1 pb-px">{tu}</span>
      <span className="px-1 pt-px">{mau}</span>
    </span>
  );
}

function LamTronLen({ children }) {
  return (
    <span className="whitespace-nowrap">
      <span className="font-serif text-[1.15em]">⌈</span>
      {children}
      <span className="font-serif text-[1.15em]">⌉</span>
    </span>
  );
}

function Can({ children }) {
  return (
    <span className="whitespace-nowrap font-serif">
      √<span className="border-t border-current">{children}</span>
    </span>
  );
}

/** Khối các dòng [vế trái, vế phải], căn theo dấu bằng (vế trái rỗng: dòng tiếp của phép tính trên). */
function KhoiCongThuc({ dong, className }) {
  return (
    <div className={cn("rounded-lg border border-bo-border bg-white px-4 py-2.5 text-[15px] text-bo-heading", className)}>
      <div className="grid grid-cols-[auto_auto_1fr] items-center gap-x-1.5 gap-y-2">
        {dong.map(([trai, phai, dau = "="], i) => (
          <div key={i} className="contents">
            <span className="text-right">{trai}</span>
            <span className="font-serif">{dau}</span>
            <span className="min-w-0">{phai}</span>
          </div>
        ))}
      </div>
    </div>
  );
}

const D = <Bien>D</Bien>;
const L = <Bien>L</Bien>;
const T = <Bien>T</Bien>;
const SS = <Ten>SS</Ten>;
const ROP = <Ten>ROP</Ten>;
const TKD = <Ten>TKD</Ten>;
const Lmax = <Bien chiSo="max">L</Bien>;
const Dmax = <Bien chiSo="max">D</Bien>;
const Dp = <Bien>D′</Bien>;

function congThucDungChung() {
  return [
    [TKD, <>{t("Tồn thực tế")}<Dau>+</Dau>{t("Đang về")}<Dau>−</Dau>{t("Giữ cho đơn")}</>],
    [<Ten key="doi">DOI</Ten>, <PhanSo tu={<>{t("Tồn thực tế")}<Dau>−</Dau>{t("Giữ cho đơn")}</>} mau={D} />],
    [<Chu key="cd">{t("Cần đặt")}</Chu>, <>{TKD}<Dau>≤</Dau>{ROP}<Dau>{t("và")}</Dau><Ten>Q</Ten><Dau>&gt;</Dau>0</>, "⟺"],
    [<Chu key="ng">{t("Nhập gấp")}</Chu>, <>{t("Cần đặt")}<Dau>{t("và")}</Dau><Ten>DOI</Ten><Dau>&lt;</Dau>{L}</>, "⟺"],
  ];
}

function congThucKichBan() {
  const qChuan = <LamTronLen>{D}<Nhan />({T}<Dau>+</Dau>{L})<Dau>+</Dau>{SS}<Dau>−</Dau>{TKD}</LamTronLen>;
  return [
    {
      ma: "PRESET_01_STANDARD",
      dong: [
        [SS, <><Bien>Z</Bien><Nhan /><Bien>σ</Bien><Nhan /><Can>{L}</Can></>],
        [ROP, <>{D}<Nhan />{L}<Dau>+</Dau>{SS}</>],
        [<Bien key="q">Q</Bien>, qChuan],
      ],
    },
    {
      ma: "PRESET_02_PEAK",
      dong: [
        [Dp, <>{D}<Nhan />(1<Dau>+</Dau><Bien>g</Bien>)</>],
        [SS, <>{Dmax}<Nhan />{Lmax}<Dau>−</Dau>{D}<Nhan />{L}</>],
        [ROP, <>{Dp}<Nhan />{Lmax}<Dau>+</Dau>{SS}</>],
        [<Bien key="q">Q</Bien>, <LamTronLen>{Dp}<Nhan />(<Bien chiSo="sale">T</Bien><Dau>+</Dau>{Lmax})<Dau>+</Dau>{SS}<Dau>−</Dau>{TKD}</LamTronLen>],
      ],
    },
    {
      ma: "PRESET_03_LEAN",
      dong: [
        [SS, <>{D}<Nhan /><Bien>B</Bien></>],
        [ROP, <>{D}<Nhan />{L}<Dau>+</Dau>{SS}</>],
        [<Bien key="q">Q</Bien>, qChuan],
      ],
    },
    {
      ma: "PRESET_04_PHASE_OUT",
      dong: [
        [SS, <>{ROP}<Dau>=</Dau><Bien>Q</Bien><Dau>=</Dau>0</>],
        [<Chu key="du">{t("Dư")}</Chu>, <>({t("Tồn thực tế")}<Dau>−</Dau>{t("Giữ cho đơn")})<Dau>−</Dau><LamTronLen>{D}<Nhan /><Bien>N</Bien></LamTronLen></>],
      ],
    },
  ];
}

/** Bảng ký hiệu [mã, ký hiệu]; nghĩa lấy ở NGHIA_KY_HIEU. */
const KY_HIEU = [
  ["D", D], ["Dmax", Dmax], ["sigma", <Bien key="s">σ</Bien>], ["L", L], ["Lmax", Lmax], ["T", T],
  ["Z", <Bien key="z">Z</Bien>], ["g", <Bien key="g">g</Bien>], ["B", <Bien key="b">B</Bien>], ["N", <Bien key="n">N</Bien>],
  ["SS", SS], ["ROP", ROP], ["TKD", TKD], ["DOI", <Ten key="doi">DOI</Ten>], ["Q", <Bien key="q">Q</Bien>],
];

/** Mục Công thức tính của hộp Cách tính: phần dùng chung, bốn kịch bản (hai cột) và bảng ký hiệu. */
export default function CongThucTinh() {
  return (
    <div className="space-y-4">
      <div>
        <div className="mb-1.5 text-sm font-semibold text-bo-heading">{t("Dùng chung")}</div>
        <KhoiCongThuc dong={congThucDungChung()} />
      </div>
      <div className="grid gap-3 sm:grid-cols-2">
        {congThucKichBan().map((kb) => (
          <div key={kb.ma} className="min-w-0">
            <div className="mb-1.5 flex items-baseline gap-2">
              <span className="text-sm font-semibold text-bo-heading">{t(KICH_BAN_CONG_THUC[kb.ma].ten)}</span>
              <span className="text-xs text-bo-muted">{t(KICH_BAN_CONG_THUC[kb.ma].phu)}</span>
            </div>
            <KhoiCongThuc dong={kb.dong} className="h-[calc(100%-1.75rem)]" />
          </div>
        ))}
      </div>
      <div>
        <div className="mb-2 text-sm font-semibold text-bo-heading">{t("Ký hiệu trong công thức")}</div>
        <div className="grid grid-cols-1 gap-x-5 gap-y-1.5 text-xs sm:grid-cols-3">
          {KY_HIEU.map(([ma, kh]) => (
            <div key={ma} className="flex items-baseline gap-2">
              <span className="w-10 shrink-0 text-right text-[14px] text-bo-heading">{kh}</span>
              <span className="text-bo-muted">{t(NGHIA_KY_HIEU[ma])}</span>
            </div>
          ))}
        </div>
        <p className="mt-2 text-xs text-bo-muted">{t("Dấu ⌈ ⌉ là làm tròn lên. Số đặt không âm: tồn đã đủ thì không cần đặt.")}</p>
      </div>
    </div>
  );
}
