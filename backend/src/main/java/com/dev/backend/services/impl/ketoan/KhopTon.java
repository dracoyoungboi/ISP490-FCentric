package com.dev.backend.services.impl.ketoan;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Kiểm khớp tồn giữa F Centric và những gì đã giao sang AMIS: cộng số lượng kho của mọi dòng chứng từ trong các tệp
 * Excel (tồn đầu kỳ, mua, chuyển kho, nhập / xuất kho khác, hàng bán trả lại, bán hàng) — đúng những gì AMIS nhận — rồi
 * so với tồn F Centric tại ngày chốt, theo từng kho × mã hàng. AMIS không theo lô nên so ở mức mã hàng.
 *
 * <p>Chiều của từng mẫu: tồn đầu kỳ, mua hàng, nhập kho khác, hàng bán trả lại cộng vào "Mã kho"; bán hàng, xuất kho
 * khác trừ ở "Mã kho"; chuyển kho trừ "Xuất tại kho", cộng "Nhập tại kho". Dòng không có mã kho (dịch vụ vận chuyển,
 * hàng bán trả lại không kèm phiếu nhập kho) không đổi tồn.</p>
 */
final class KhopTon {

    private KhopTon() {
    }

    record Khoa(String maKho, String maSku) {
    }

    /** Một dòng tồn của chứng từ: số chứng từ (để bỏ chứng từ đã mở khóa), kho × mã, số lượng có dấu. */
    record Dong(String mau, String soChungTu, Khoa khoa, BigDecimal soLuong) {
    }

    /** Kho × mã lệch: fCentric tồn F Centric tại ngày chốt, chungTu tồn cộng từ chứng từ đã và sắp giao. */
    record Lech(String maKho, String maSku, BigDecimal fCentric, BigDecimal chungTu) {
        BigDecimal chenh() {
            return fCentric.subtract(chungTu);
        }
    }

    // ── Dòng tồn của một tệp ───────────────────────────────────────────────

    /** Dòng tồn của một tệp theo mẫu; mẫu không đổi tồn (danh mục) trả rỗng. Khóa của dòng là tên cột gọn. */
    static List<Dong> dongTon(String mau, List<Map<String, Object>> dsDong) {
        List<Dong> kq = new ArrayList<>();
        for (Map<String, Object> goc : dsDong) {
            Map<String, Object> r = new HashMap<>();
            goc.forEach((k, v) -> r.put(HoSoAmis.tenGon(k), v));
            String ma = chu(r.get(HoSoAmis.tenGon("Mã hàng")));
            BigDecimal sl = so(r.get(HoSoAmis.tenGon("Số lượng")));
            if (ma == null || sl == null || sl.signum() == 0) continue;
            String soCt = chu(r.get(HoSoAmis.tenGon(HoSoAmis.MUA_HANG.equals(mau) ? "Số phiếu nhập" : "Số chứng từ")));
            String maKho = chu(r.get(HoSoAmis.tenGon("Mã kho")));
            switch (mau) {
                case HoSoAmis.TON_DAU_KY, HoSoAmis.MUA_HANG, HoSoAmis.NHAP_KHO, HoSoAmis.TRA_LAI -> {
                    if (maKho != null) kq.add(new Dong(mau, soCt, new Khoa(maKho, ma), sl));
                }
                case HoSoAmis.BAN_HANG, HoSoAmis.XUAT_KHO -> {
                    if (maKho != null) kq.add(new Dong(mau, soCt, new Khoa(maKho, ma), sl.negate()));
                }
                case HoSoAmis.CHUYEN_KHO -> {
                    String xuat = chu(r.get(HoSoAmis.tenGon("Xuất tại kho")));
                    String nhap = chu(r.get(HoSoAmis.tenGon("Nhập tại kho")));
                    if (xuat != null) kq.add(new Dong(mau, soCt, new Khoa(xuat, ma), sl.negate()));
                    if (nhap != null) kq.add(new Dong(mau, soCt, new Khoa(nhap, ma), sl));
                }
                default -> {
                    // danh mục: không đổi tồn
                }
            }
        }
        return kq;
    }

    /** Dòng tồn của các tệp trong một lô đang dựng. */
    static List<Dong> dongTon(List<DungChungTuAmis.Tep> dsTep) {
        List<Dong> kq = new ArrayList<>();
        for (DungChungTuAmis.Tep t : dsTep) kq.addAll(dongTon(t.mau(), t.dong()));
        return kq;
    }

    // ── Đọc lại tệp nén của lô đã giao ─────────────────────────────────────

    /** Mẫu của một tệp trong tệp nén theo tiền tố tên (đổi tên tệp hàng bán trả lại 31 → 23 ngày 01/12/2026). */
    static String mauTheoTen(String tenTep) {
        String ten = tenTep.contains("/") ? tenTep.substring(tenTep.lastIndexOf('/') + 1) : tenTep;
        if (!ten.endsWith(".xlsx") || ten.length() < 3) return null;
        return switch (ten.substring(0, 3)) {
            case "05_" -> HoSoAmis.TON_DAU_KY;
            case "10_" -> HoSoAmis.MUA_HANG;
            case "20_" -> HoSoAmis.CHUYEN_KHO;
            case "22_" -> HoSoAmis.NHAP_KHO;
            case "23_", "31_" -> HoSoAmis.TRA_LAI;
            case "25_" -> HoSoAmis.XUAT_KHO;
            case "30_" -> HoSoAmis.BAN_HANG;
            default -> null;
        };
    }

    /** Dòng tồn của mọi tệp chứng từ trong tệp nén của một lô đã giao. */
    static List<Dong> docLo(byte[] zip) {
        List<Dong> kq = new ArrayList<>();
        try (ZipInputStream vao = new ZipInputStream(new ByteArrayInputStream(zip), java.nio.charset.StandardCharsets.UTF_8)) {
            ZipEntry e;
            while ((e = vao.getNextEntry()) != null) {
                String mau = mauTheoTen(e.getName());
                if (mau == null) continue;
                kq.addAll(dongTon(mau, docTep(HoSoAmis.mau(mau), vao)));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return kq;
    }

    /** Đọc các dòng dữ liệu dưới dòng tiêu đề của mẫu: tên cột (nguyên văn trong tệp) → giá trị chữ / số. */
    static List<Map<String, Object>> docTep(HoSoAmis.Mau mau, InputStream vao) throws IOException {
        byte[] du = vao.readAllBytes();
        List<Map<String, Object>> kq = new ArrayList<>();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(du))) {
            Sheet sh = wb.getSheetAt(0);
            Row tieuDe = sh.getRow(mau.dongTieuDe() - 1);
            if (tieuDe == null) return kq;
            Map<Integer, String> ten = new HashMap<>();
            for (Cell c : tieuDe) {
                if (c.getCellType() == CellType.STRING && !c.getStringCellValue().isBlank()) {
                    ten.put(c.getColumnIndex(), c.getStringCellValue());
                }
            }
            for (int i = mau.dongTieuDe(); i <= sh.getLastRowNum(); i++) {
                Row row = sh.getRow(i);
                if (row == null) continue;
                Map<String, Object> r = new HashMap<>();
                for (Cell c : row) {
                    String cot = ten.get(c.getColumnIndex());
                    if (cot == null) continue;
                    switch (c.getCellType()) {
                        case NUMERIC -> r.put(cot, new BigDecimal(BigDecimal.valueOf(c.getNumericCellValue())
                                .stripTrailingZeros().toPlainString()));
                        case STRING -> r.put(cot, c.getStringCellValue());
                        default -> {
                        }
                    }
                }
                if (!r.isEmpty()) kq.add(r);
            }
        }
        return kq;
    }

    // ── So sánh ────────────────────────────────────────────────────────────

    static Map<Khoa, BigDecimal> cong(Collection<Dong> ds) {
        Map<Khoa, BigDecimal> kq = new HashMap<>();
        for (Dong d : ds) kq.merge(d.khoa(), d.soLuong(), BigDecimal::add);
        return kq;
    }

    /** Kho × mã có tồn F Centric khác tồn theo chứng từ, sắp theo kho, mã. */
    static List<Lech> soSanh(Map<Khoa, BigDecimal> fCentric, Map<Khoa, BigDecimal> chungTu) {
        Set<Khoa> tatCa = new TreeSet<>(Comparator.comparing(Khoa::maKho).thenComparing(Khoa::maSku));
        tatCa.addAll(fCentric.keySet());
        tatCa.addAll(chungTu.keySet());
        List<Lech> kq = new ArrayList<>();
        for (Khoa k : tatCa) {
            BigDecimal fc = fCentric.getOrDefault(k, BigDecimal.ZERO);
            BigDecimal ct = chungTu.getOrDefault(k, BigDecimal.ZERO);
            if (fc.compareTo(ct) != 0) kq.add(new Lech(k.maKho(), k.maSku(), fc, ct));
        }
        return kq;
    }

    private static String chu(Object v) {
        if (v == null) return null;
        String s = v instanceof BigDecimal b ? b.stripTrailingZeros().toPlainString() : v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private static BigDecimal so(Object v) {
        if (v instanceof BigDecimal b) return b;
        if (v instanceof Number n) return new BigDecimal(n.toString());
        if (v instanceof String s && !s.isBlank()) {
            try {
                return new BigDecimal(s.trim().replace(",", ""));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
