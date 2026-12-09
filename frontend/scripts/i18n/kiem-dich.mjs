#!/usr/bin/env node
/**
 * Kiểm đa ngôn ngữ của frontend: `node scripts/i18n/kiem-dich.mjs [thư-mục-hoặc-tệp ...] [--chi-tiet] [--json]`
 *
 * 1. CHƯA BỌC: câu có dấu tiếng Việt hiện ra giao diện mà chưa đi qua t() (chữ trong JSX, thuộc tính, chuỗi, template).
 *    Bỏ qua: chú thích, khóa object, so sánh/tra cứu (===, includes, switch case…), console.*, import,
 *    đối số đầu của t()/tNeuChuoi(); tệp test, thư mục ở BO_QUA_THU_MUC (phan-tich.mjs).
 *    Cố ý giữ tiếng Việt: chú thích `i18n-giu-nguyen` trên dòng đó hoặc dòng ngay trên; cả tệp: `i18n-giu-nguyen-ca-tep`.
 *    Cũng báo ở đây: t() nhận phần tử React làm tham số (hiện "[object Object]") — phải dùng tCoPhanTu().
 * 2. THIẾU BẢN DỊCH: khóa t("…") viết thẳng mà không có trong src/i18n/en/*.json.
 * 3. LỆCH: một khóa có hai bản dịch khác nhau ở hai tệp en.
 * `--ghi-thieu <ten>`: thêm các khóa còn thiếu vào src/i18n/en/<ten>.json với giá trị rỗng để điền bản dịch.
 * Thoát mã 1 nếu còn lỗi.
 */
import fs from "node:fs";
import path from "node:path";
import {
  CO_DAU, GOC, THU_MUC_EN, chonTep, chuJsx, coKhoa, coKhoaTaiChoGoi, docCay, dongGiuNguyen, giuNguyenCaTep, laNgoaiLe, laTenHam, napBanDich, thamSoLaPhanTu, traverse,
} from "./phan-tich.mjs";

const thamSo = process.argv.slice(2);
const chiTiet = thamSo.includes("--chi-tiet");
const raJson = thamSo.includes("--json");
const viTriGhi = thamSo.indexOf("--ghi-thieu");
const tepGhi = viTriGhi >= 0 ? thamSo[viTriGhi + 1] : null;
const dsDuongDan = thamSo
  .filter((x, i) => !x.startsWith("--") && !(viTriGhi >= 0 && i === viTriGhi + 1))
  .map((x) => path.resolve(process.cwd(), x));
const CHI_T = new Set(["t", "tCoPhanTu"]);

/** context ở tham số thứ hai của t(): undefined = không có, chuỗi = viết thẳng, null = biến (không biết trước). */
function contextCuaChoGoi(tuyChon) {
  if (!tuyChon) return undefined;
  if (tuyChon.type !== "ObjectExpression") return null;
  if (tuyChon.properties.some((x) => x.type === "SpreadElement")) return null;
  const ctx = tuyChon.properties.find((x) => x.key?.name === "context" || x.key?.value === "context");
  if (!ctx) return undefined;
  return ctx.value?.type === "StringLiteral" ? ctx.value.value : null;
}

function kiemTep(tep, gop) {
  const ma = fs.readFileSync(tep, "utf8");
  if (giuNguyenCaTep(ma)) return { chuaBoc: [], thieu: [] };
  let cay;
  try {
    cay = docCay(ma);
  } catch (loi) {
    return { chuaBoc: [{ dong: 0, chu: `KHÔNG ĐỌC ĐƯỢC TỆP: ${loi.message}` }], thieu: [] };
  }
  const giuNguyen = dongGiuNguyen(ma);
  const chuaBoc = [];
  const thieu = [];
  const ghi = (node, chu) => {
    const so = node.loc?.start.line ?? 0;
    if (!giuNguyen(so)) chuaBoc.push({ dong: so, chu: chu.replace(/\s+/g, " ").trim().slice(0, 100) });
  };
  traverse(cay, {
    StringLiteral(p) {
      if (CO_DAU.test(p.node.value) && !p.parentPath.isDirective?.() && !laNgoaiLe(p)) ghi(p.node, p.node.value);
    },
    TemplateLiteral(p) {
      const chu = p.node.quasis.map((q) => q.value.cooked ?? "").join("…");
      if (CO_DAU.test(chu) && !p.parentPath.isTaggedTemplateExpression() && !laNgoaiLe(p)) ghi(p.node, chu);
    },
    JSXText(p) {
      if (CO_DAU.test(p.node.value)) ghi(p.node, chuJsx(p.node.value));
    },
    CallExpression(p) {
      if (!laTenHam(p.node.callee, CHI_T)) return;
      const a = p.node.arguments[0];
      if (laTenHam(p.node.callee, new Set(["t"]))) {
        for (const ten of thamSoLaPhanTu(p)) {
          const so = p.node.loc?.start.line ?? 0;
          if (!giuNguyen(so)) chuaBoc.push({ dong: so, chu: `t() nhận phần tử React ở {{${ten}}} nên hiện "[object Object]": dùng tCoPhanTu()` });
        }
      }
      // Mọi khóa viết thẳng đều phải có bản dịch, kể cả câu không dấu ("In tem", "STT"); có context thì tra đúng
      // khóa kèm context (context là biến thì không biết trước, chấp nhận mọi khóa `<khóa>_…`)
      if (a?.type === "StringLiteral" && /\p{L}/u.test(a.value) && !coKhoaTaiChoGoi(gop, a.value, contextCuaChoGoi(p.node.arguments[1]))) {
        thieu.push({ dong: a.loc?.start.line ?? 0, chu: a.value });
      } else if (a?.type === "StringLiteral" && !gop.has(a.value) && (gop.has(`${a.value}_one`) || gop.has(`${a.value}_other`))) {
        // Khóa chỉ có dạng số ít/nhiều: thiếu count thì tiếng Anh không tìm thấy câu, hiện lại tiếng Việt
        const tuyChon = p.node.arguments[1];
        const coTen = (ten) => tuyChon?.type === "ObjectExpression" && tuyChon.properties.some((x) => x.type === "SpreadElement" || x.key?.name === ten || x.key?.value === ten);
        if (!tuyChon || (tuyChon.type === "ObjectExpression" && !coTen("count") && !coTen("context"))) {
          thieu.push({ dong: a.loc?.start.line ?? 0, chu: `${a.value}  (khóa chỉ có _one/_other, chỗ gọi thiếu count)`, thieuCount: true });
        }
      } else if (a?.type === "TemplateLiteral" && a.expressions.length > 0) {
        chuaBoc.push({ dong: a.loc?.start.line ?? 0, chu: `t() nhận template có biến, phải viết t("…{{ten}}…", { ten })` });
      }
    },
  });
  return { chuaBoc, thieu };
}

const { gop, lech } = napBanDich();
const cacTep = chonTep(dsDuongDan);
const ketQua = [];
for (const tep of cacTep) {
  const { chuaBoc, thieu } = kiemTep(tep, gop);
  if (chuaBoc.length || thieu.length) ketQua.push({ tep: path.relative(GOC, tep).split(path.sep).join("/"), chuaBoc, thieu });
}

/**
 * constants/ giữ chữ tiếng Việt (dùng chung với mẫu in) và chỉ dịch lúc vẽ bằng t(nhan): mọi chữ ở đây phải có sẵn
 * bản dịch, nếu không màn tiếng Anh hiện lại tiếng Việt. Bỏ qua dòng i18n-giu-nguyen và trường `mau` (tên màu ghi chú).
 */
function kiemHangSo(tep, gop) {
  const ma = fs.readFileSync(tep, "utf8");
  if (giuNguyenCaTep(ma)) return [];
  const giuNguyen = dongGiuNguyen(ma);
  const thieu = [];
  traverse(docCay(ma), {
    StringLiteral(p) {
      const chu = p.node.value.trim();
      if (!CO_DAU.test(chu) || p.parentPath.isImportDeclaration() || p.parentPath.isExportDeclaration()) return;
      if (p.parentPath.isObjectProperty() && p.parentPath.node.value === p.node && p.parentPath.node.key?.name === "mau") return;
      const so = p.node.loc?.start.line ?? 0;
      if (giuNguyen(so) || coKhoa(gop, chu) || coKhoa(gop, `${chu}_trang_thai`)) return;
      thieu.push({ dong: so, chu: `${chu}  (nhãn trong constants chưa có bản dịch)`, thieuCount: true });
    },
  });
  return thieu;
}
if (!dsDuongDan.length) {
  const thuMucHangSo = path.join(GOC, "src", "constants");
  for (const tep of fs.readdirSync(thuMucHangSo, { recursive: true }).map((x) => path.join(thuMucHangSo, x))
    .filter((x) => /\.(js|jsx)$/.test(x) && !/\.test\.js$/.test(x))) {
    const thieu = kiemHangSo(tep, gop);
    if (thieu.length) ketQua.push({ tep: path.relative(GOC, tep).split(path.sep).join("/"), chuaBoc: [], thieu });
  }
}
if (tepGhi) {
  const duongDan = path.join(THU_MUC_EN, `${tepGhi.replace(/\.json$/, "")}.json`);
  const cu = fs.existsSync(duongDan) ? JSON.parse(fs.readFileSync(duongDan, "utf8")) : {};
  let them = 0;
  for (const { thieu } of ketQua) for (const { chu, thieuCount } of thieu) if (!thieuCount && !(chu in cu)) { cu[chu] = ""; them++; }
  fs.writeFileSync(duongDan, JSON.stringify(cu, null, 2) + "\n");
  console.log(`Đã thêm ${them} khóa rỗng vào ${path.relative(GOC, duongDan)}`);
}
const tongChuaBoc = ketQua.reduce((s, x) => s + x.chuaBoc.length, 0);
const tongThieu = ketQua.reduce((s, x) => s + x.thieu.length, 0);

if (raJson) {
  console.log(JSON.stringify({ tongChuaBoc, tongThieu, lech, ketQua }, null, 2));
} else {
  for (const { tep, chuaBoc, thieu } of ketQua) {
    console.log(`${tep}: ${chuaBoc.length} chưa bọc, ${thieu.length} thiếu bản dịch`);
    if (chiTiet) {
      for (const x of chuaBoc) console.log(`  [chưa bọc] ${x.dong}: ${x.chu}`);
      for (const x of thieu) console.log(`  [thiếu]    ${x.dong}: ${x.chu}`);
    }
  }
  for (const x of lech) console.log(`[lệch] "${x.khoa}"\n  ${x.cac.join("\n  ")}`);
  console.log(`\nTệp kiểm: ${cacTep.length} · Chưa bọc: ${tongChuaBoc} · Thiếu bản dịch: ${tongThieu} · Lệch: ${lech.length}`);
}
process.exitCode = tongChuaBoc || tongThieu || lech.length ? 1 : 0;
