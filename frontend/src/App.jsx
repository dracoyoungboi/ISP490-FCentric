import { BrowserRouter, Routes, Route, Navigate, createRoutesFromChildren, useParams, useSearchParams } from "react-router-dom";
import BackofficeLayout from "@/components/backoffice/BackofficeLayout";
import ProtectedRoute from "@/components/auth/ProtectedRoute";
import { Toaster } from "@/components/ui/sonner";
import Login from "./pages/Login";
import DonBanHangInvoice from "./pages/sales-orders/DonBanHangInvoice";
import NotFound404 from "./pages/page-error/NotFound404";
import SettingsLayout from "./pages/settings/SettingsLayout";
import { SETTINGS_ROLES } from "./components/settings/settings.config";
import RequireRole from "./components/auth/RequireRole";
import {
  VAI_TRO_BAN_TAI_QUAY,
  VAI_TRO_BAO_CAO_DOANH_THU,
  VAI_TRO_BAO_CAO_NHAP_XUAT,
  VAI_TRO_BAO_CAO_SAN_PHAM,
  VAI_TRO_CHUYEN_KE,
  VAI_TRO_DANH_MUC,
  VAI_TRO_DANH_SACH_KHO,
  VAI_TRO_DON_BAN,
  VAI_TRO_DON_MUA,
  VAI_TRO_GHI_DON_BAN,
  VAI_TRO_GUI_YEU_CAU_BAO_GIA,
  VAI_TRO_IN_TEM,
  VAI_TRO_KENH_BAN,
  VAI_TRO_KHACH_HANG,
  VAI_TRO_KHO,
  VAI_TRO_NGUOI_DUNG,
  VAI_TRO_NHA_CUNG_CAP,
  VAI_TRO_TAO_DON_MUA,
  VAI_TRO_TAO_YEU_CAU_NHAP,
  VAI_TRO_XEM_PHIEU_NHAP,
  VAI_TRO_XEM_PHIEU_XUAT,
  VAI_TRO_XEM_YEU_CAU_BAO_GIA,
  VAI_TRO_XEM_YEU_CAU_NHAP,
  VAI_TRO_XUAT_KE_TOAN,
} from "./constants/vaiTroTheoNghiepVu";
import PosPage from "./pages/pos";
import PosLayout from "./pages/pos/PosLayout";
import KenhHopLe from "./pages/channels/KenhHopLe";
import ManHinhKhachPage from "./pages/pos/ManHinhKhachPage";
import GuiBaoGiaCuRedirect from "./pages/order/GuiBaoGiaCuRedirect.jsx";
import VungTaiTrang, { ThanhTaiTrang } from "@/components/shared/VungTaiTrang";
import { ghiNhanCayDuongDan, taiTrang, taiTruocDuongDan } from "@/lib/taiTrang";
import { DUONG_DAN_CONG, duongDanBaoGia } from "@/components/supplier-portal/phienCong";

/*
 * Mỗi trang là một tệp mã riêng, chỉ tải khi mở tới (taiTrang). Tải ngay cùng gói đầu: các khung, Đăng nhập, 404,
 * POS, màn hình phụ phía khách và hóa đơn bán hàng (thu ngân mở POS không phải chờ, hóa đơn in từ POS mở tab mới in ngay),
 * trang chuyển hướng cũ (không phải tải thêm một tệp chỉ để chuyển đi).
 */
const UserDetail = taiTrang(() => import("./pages/UserDetail"));
const ForgotPassword = taiTrang(() => import("./pages/ForgotPassword"));
const SetPassword = taiTrang(() => import("./pages/SetPassword"));
const Warehouse = taiTrang(() => import("./pages/warehouse/Warehouse"));
const SupplierList = taiTrang(() => import("./pages/supplier/SupplierList"));
const SupplierDetailView = taiTrang(() => import("./pages/supplier/SupplierDetailView"));
const ProductList = taiTrang(() => import("./pages/product"));
const ViewUserListByAdmin = taiTrang(() => import("./pages/admin/ViewUserListByAdmin"));
const ViewUserDetailByAdmin = taiTrang(() => import("@/pages/admin/ViewUserDetailByAdmin.jsx"));
const NhatKyDangNhapPage = taiTrang(() => import("@/pages/admin/NhatKyDangNhapPage.jsx"));
const EditUserRoleByAdmin = taiTrang(() => import("@/pages/admin/EditUserRoleByAdmin.jsx"));
const PhieuNhapKhoList = taiTrang(() => import("./pages/receipt/PhieuNhapKhoList"));
const PhieuNhapKhoCreate = taiTrang(() => import("./pages/receipt/PhieuNhapKhoCreate"));
const PhieuNhapKhoDetail = taiTrang(() => import("./pages/receipt/PhieuNhapKhoDetail.jsx"));
const KhaiBaoLo = taiTrang(() => import("./pages/receipt/KhaiBaoLo.jsx"));
const KiemDemLo = taiTrang(() => import("./pages/receipt/KiemDemLo.jsx"));
const ViTriKhoPage = taiTrang(() => import("./pages/warehouse/vi-tri-kho/ViTriKhoPage.jsx"));
const MaVachNhaCungCapPage = taiTrang(() => import("./pages/supplier/MaVachNhaCungCapPage.jsx"));
const PhieuXuatKhoList = taiTrang(() => import("./pages/issue/PhieuXuatKhoList.jsx"));
const PurchaseOrderDetail = taiTrang(() => import("./pages/order/PurchaseOrderDetail.jsx"));
const PurchaseOrder = taiTrang(() => import("./pages/order/PurchaseOrder.jsx"));
const TemMaVachPage = taiTrang(() => import("./pages/product/TemMaVachPage"));
const PhieuXuatKhoCreate = taiTrang(() => import("./pages/issue/PhieuXuatKhoCreate.jsx"));
const PhieuXuatKhoDetail = taiTrang(() => import("./pages/issue/PhieuXuatKhoDetail.jsx"));
const PhieuXuatKhoView = taiTrang(() => import("./pages/issue/PhieuXuatKhoView.jsx"));
const PickLot = taiTrang(() => import("./pages/issue/PickLot.jsx"));
const SupplierQuotation = taiTrang(() => import("./pages/supplier/pages/Supplierquotation.jsx"));
const SupplierLogin = taiTrang(() => import("./pages/supplier/pages/Supplierlogin.jsx"));
const CongCanXuLy = taiTrang(() => import("./pages/supplier/pages/CongCanXuLy.jsx"));
const CongBienBan = taiTrang(() => import("./pages/supplier/pages/CongBienBan.jsx"));
const CongLichSu = taiTrang(() => import("./pages/supplier/pages/CongLichSu.jsx"));
const KhachHangPage = taiTrang(() => import("./pages/customer/KhachHangPage"));
const DanhMucQuanAoTree = taiTrang(() => import("./pages/danh-muc-quan-ao/DanhMucQuanAoTree.jsx"));
const PhieuChuyenKhoList = taiTrang(() => import("./pages/chuyenKhoNoiBo/PhieuChuyenKhoList"));
const KhachHangDetails = taiTrang(() => import("./pages/customer/KhachHangDetails"));
const ProductAttributeHub = taiTrang(() => import("@/pages/attribute/ProductAttributeHub"));
const DonBanHangList = taiTrang(() => import("./pages/sales-orders/DonBanHangList"));
const DonBanHangDetail = taiTrang(() => import("./pages/sales-orders/DonBanHangDetail"));
const DoiSoatChuyenKhoan = taiTrang(() => import("./pages/pos-transfers/DoiSoatChuyenKhoan"));
const PosReturnsPage = taiTrang(() => import("./pages/pos/returns/PosReturnsPage"));
const PosReturnPrintPage = taiTrang(() => import("./pages/pos/returns/PosReturnPrintPage"));
const ProductDetail = taiTrang(() => import("./pages/product/components/product/ProductDetail"));
const PhieuChuyenKhoDetail = taiTrang(() => import("./pages/chuyenKhoNoiBo/PhieuChuyenKhoDetail"));
const PhieuChuyenKhoCreate = taiTrang(() => import("./pages/chuyenKhoNoiBo/PhieuChuyenKhoCreate"));
const NhanHangChuyenKho = taiTrang(() => import("./pages/chuyenKhoNoiBo/NhanHangChuyenKho"));
const PhieuDieuChinhChuyenKho = taiTrang(() => import("./pages/chuyenKhoNoiBo/PhieuDieuChinhChuyenKho"));
const InChuyenKho = taiTrang(() => import("./pages/chuyenKhoNoiBo/InChuyenKho"));
const StockTakeList = taiTrang(() => import("./pages/stock-take/StockTakeList"));
const StockTakeCreate = taiTrang(() => import("./pages/stock-take/StockTakeCreate"));
const StockTakeDetail = taiTrang(() => import("./pages/stock-take/StockTakeDetail"));
const StockTakeLockMap = taiTrang(() => import("./pages/stock-take/StockTakeLockMap"));
const StockTakeUnshelved = taiTrang(() => import("./pages/stock-take/StockTakeUnshelved"));
const BinMovePage = taiTrang(() => import("./pages/bin-move/BinMovePage"));
const BinMoveHistory = taiTrang(() => import("./pages/bin-move/BinMoveHistory"));
const InKiemKe = taiTrang(() => import("./pages/stock-take/InKiemKe"));
const BaoCaoDoanhThu = taiTrang(() => import("./pages/bao-cao/BaoCaoDoanhThu"));
const XuatDuLieuKeToan = taiTrang(() => import("./pages/bao-cao/XuatDuLieuKeToan"));
const TaoLoKeToan = taiTrang(() => import("./pages/bao-cao/TaoLoKeToan"));
const ChiTietLoKeToan = taiTrang(() => import("./pages/bao-cao/ChiTietLoKeToan"));
const NhatKyNhapXuat = taiTrang(() => import("./pages/bao-cao/NhatKyNhapXuat"));
const BaoCaoSanPham = taiTrang(() => import("./pages/bao-cao/BaoCaoSanPham"));
const PhieuNhapKhoPrint = taiTrang(() => import("./pages/receipt/PhieuNhapKhoPrint"));
const InBienBanTraHang = taiTrang(() => import("./pages/supplier-returns/InBienBanTraHang"));
const PhieuXuatKhoPrint = taiTrang(() => import("./pages/issue/PhieuXuatKhoPrint"));
const EcommercePackingSlipPrint = taiTrang(() => import("./pages/issue/EcommercePackingSlipPrint"));
const SalesOrderPackingSlipPrint = taiTrang(() => import("./pages/sales-orders/SalesOrderPackingSlipPrint"));
const Dashboard = taiTrang(() => import("@/pages/dashboard/Dashboard"));
const TonKhoTongQuan = taiTrang(() => import("./pages/bao-cao/TonKhoTongQuan"));
const LichSuGiaoDichKhoList = taiTrang(() => import("./pages/lich-su-giao-dich-kho/LichSuGiaoDichKhoList"));
const QuotationRequestList = taiTrang(() => import("./pages/order/QuotationRequestList"));
const QuotationRequestCreate = taiTrang(() => import("./pages/order/QuotationRequestCreate"));
const PurchaseOrderCreateManual = taiTrang(() => import("./pages/order/PurchaseOrderCreateManual"));
const PurchaseRequestList = taiTrang(() => import("./pages/order/PurchaseRequestList"));
const DssReplenishmentPage = taiTrang(() => import("./pages/order/DssReplenishmentPage"));
// Màn Gợi ý nhập hàng bản cũ: chỉ vào bằng tay qua /purchase-requests/dss1 (không có trên menu), giữ để đối chiếu màn mới
const DssReplenishmentPageCu = taiTrang(() => import("./pages/order/DssReplenishmentPageCu"));
const CreatePurchaseRequestPage = taiTrang(() => import("./pages/order/CreatePurchaseRequestPage"));
const SendQuotationRequestPage = taiTrang(() => import("./pages/order/SendQuotationRequestPage"));
const PurchaseRequestDetail = taiTrang(() => import("./pages/order/PurchaseRequestDetail"));
const QuotationRequestDetail = taiTrang(() => import("./pages/order/QuotationRequestDetail"));
const QuotationDetail = taiTrang(() => import("./pages/order/QuotationDetail"));
const PurchaseRequestPrint = taiTrang(() => import("./pages/order/PurchaseRequestPrint"));
const QuotationRequestPrint = taiTrang(() => import("./pages/order/QuotationRequestPrint"));
const PurchaseOrderPrint = taiTrang(() => import("./pages/order/PurchaseOrderPrint"));
const PrintTemplateEditorPage = taiTrang(() => import("./pages/settings/PrintTemplateEditorPage"));
const PaymentSettingsPage = taiTrang(() => import("./pages/settings/PaymentSettingsPage"));
const VatSettingsPage = taiTrang(() => import("./pages/settings/VatSettingsPage"));
const AccountingSettingsPage = taiTrang(() => import("./pages/settings/AccountingSettingsPage"));
const OperationsSettingsPage = taiTrang(() => import("./pages/settings/OperationsSettingsPage"));
const StoreSettingsPage = taiTrang(() => import("./pages/settings/StoreSettingsPage"));
const PrintTemplateListPage = taiTrang(() => import("./pages/settings/PrintTemplateListPage"));
const DonChoXuatPage = taiTrang(() => import("./pages/issue/DonChoXuatPage"));
const PickListList = taiTrang(() => import("./pages/issue/PickListList"));
const PickListDetail = taiTrang(() => import("./pages/issue/PickListDetail"));
const DongGoiPage = taiTrang(() => import("./pages/issue/DongGoiPage"));
const ChannelsPage = taiTrang(() => import("./pages/channels/ChannelsPage"));
const ChannelSetupWizard = taiTrang(() => import("./pages/channels/ChannelSetupWizard"));
const ChannelMappingsPage = taiTrang(() => import("./pages/channels/ChannelMappingsPage"));
const ChannelSyncDashboard = taiTrang(() => import("./pages/channels/ChannelSyncDashboard"));
const OmnichannelAnalyticsPage = taiTrang(() => import("./pages/channels/OmnichannelAnalyticsPage"));
const ChannelOrdersPage = taiTrang(() => import("./pages/channels/ChannelOrdersPage"));
const ChannelSettingsPage = taiTrang(() => import("./pages/channels/ChannelSettingsPage"));
const OAuthCallbackPage = taiTrang(() => import("./pages/channels/OAuthCallbackPage"));

/**
 * Đường dẫn cũ của trang báo giá (/supplier/quotation[?id=]): nay trang báo giá nằm trong cổng nhà cung cấp
 * (/supplier/portal/quotation/:id, cần phiên cổng); không có id thì về Cần xử lý.
 */
function SupplierQuotationRedirect() {
  const [thamSo] = useSearchParams();
  const id = thamSo.get("id");
  return <Navigate to={id && /^\d+$/.test(id) ? duongDanBaoGia(id) : DUONG_DAN_CONG.canXuLy} replace />;
}

/*
 * Vai trò chặn đường dẫn lấy từ constants/vaiTroTheoNghiepVu.js (ma trận phân quyền SRS 4.4), cùng nguồn với menu,
 * khớp @RequireAuth của API chính mà trang gọi.
 */
/** Đường dẫn cũ /supplier/view/:id → trang chi tiết /supplier/:id (giống /customers/:id, /users/:id). */
function SupplierViewRedirect() {
  const { id } = useParams();
  return <Navigate to={`/supplier/${id}`} replace />;
}

/** Đường dẫn cũ của trang xem / sửa mẫu in -> trình sửa một màn của loại chứng từ. */
function MauInRedirect() {
  const { documentType } = useParams();
  return <Navigate to={`/settings/print-templates/${documentType}`} replace />;
}

/** Trang Công cụ cũ của gian hàng đã gộp vào trang Sản phẩm của sàn. */
function ChuyenSangSanPham() {
  const { maKenh } = useParams();
  return <Navigate to={`/channels/${maKenh}/products`} replace />;
}

/** Hàng chưa có kệ chuyển từ /stock-take/unshelved sang mục Kho hàng /warehouse/unshelved: giữ ?khoId=&tuDot=. */
function HangChuaCoKeRedirect() {
  const [params] = useSearchParams();
  const tham = params.toString();
  return <Navigate to={`/warehouse/unshelved${tham ? `?${tham}` : ""}`} replace />;
}

/** Sửa khách hàng nay là popup trên trang chi tiết: đường dẫn cũ /customers/:id/edit mở trang chi tiết kèm popup. */
function SuaKhachHangRedirect() {
  const { id } = useParams();
  return <Navigate to={`/customers/${id}`} replace state={{ moSuaKhach: true }} />;
}

/**
 * Điều hướng thông minh ở Trang chủ (/):
 * - Nếu nhận được query ?code= hoặc ?auth_code= từ sàn TMĐT (sàn redirect về domain gốc):
 *   Tự động xác định kênh (TikTok Shop, Shopee, Lazada) từ session hoặc state, giữ nguyên query params và chuyển hướng đúng trang callback.
 * - Nếu không có OAuth callback, chuyển về /dashboard (đã đăng nhập) hoặc /login (chưa đăng nhập).
 */
function RootOAuthRedirect() {
  const [searchParams] = useSearchParams();
  const code = searchParams.get("code") || searchParams.get("auth_code");
  const state = searchParams.get("state") || "";
  const token = localStorage.getItem("access_token");

  if (code) {
    const savedKenh = (window.sessionStorage.getItem("fc:dang-uy-quyen-kenh") || "").toLowerCase();
    const stateLower = state.toLowerCase();

    let kenhSlug = "lazada";
    if (savedKenh.includes("tiktok") || stateLower.includes("tiktok") || stateLower.includes("tts")) {
      kenhSlug = "tiktok";
    } else if (savedKenh.includes("shopee-official") || stateLower.includes("shopee-official") || stateLower.includes("shopee_official")) {
      kenhSlug = "shopee";
    } else if (savedKenh.includes("shopee") || stateLower.includes("shopee")) {
      kenhSlug = "shopee";
    } else if (savedKenh.includes("lazada") || stateLower.includes("lazada")) {
      kenhSlug = "lazada";
    }

    const target = `/channels/oauth/callback/${kenhSlug}${window.location.search}`;
    if (!token) {
      return <Navigate to={`/login?returnUrl=${encodeURIComponent(target)}`} replace />;
    }
    return <Navigate to={target} replace />;
  }

  return <Navigate to={token ? "/dashboard" : "/login"} replace />;
}

/*
 * Cây đường dẫn của app, để ở cấp tệp để ghi một lần vào taiTrang.js: tải trước trang theo đường dẫn (rê chuột vào
 * menu, lúc mở app, lúc rảnh) dùng chung cây này, không phải khai báo đường dẫn lần hai.
 */
const CAY_DUONG_DAN = (
  <>
    {/* ========== PUBLIC ROUTES ========== */}
    <Route path="/" element={<RootOAuthRedirect />} />
    <Route path="/login" element={<Login />} />
    <Route path="/forgot-password" element={<ForgotPassword />} />
    {/* Liên kết trong email tạo tài khoản / cấp lại mật khẩu: /set-password#t=<mã dùng một lần> */}
    <Route path="/set-password" element={<SetPassword />} />
    {/* Cổng nhà cung cấp (công khai, phiên riêng theo email nhà cung cấp — không dùng tài khoản nhân viên) */}
    <Route path="/supplier/quotation" element={<SupplierQuotationRedirect />} />
    <Route path="/supplier/portal" element={<CongCanXuLy />} />
    <Route path="/supplier/portal/history" element={<CongLichSu />} />
    <Route path="/supplier/portal/returns/:id" element={<CongBienBan />} />
    <Route path="/supplier/portal/quotation/:id" element={<SupplierQuotation />} />
    {/* Trang cũ sau khi gửi báo giá: nay báo thành công ngay trên trang báo giá; giữ đường dẫn để link cũ không hỏng */}
    <Route path="/quote-success" element={<Navigate to="/supplier/login" replace />} />
    <Route path="/supplier/login" element={<SupplierLogin />} />
    {/* Màn hình phụ quay về phía khách (cửa sổ riêng mở từ menu tài khoản của POS): chỉ hiện nội dung màn bán hàng
        cùng máy, cùng tài khoản gửi sang qua BroadcastChannel; không gọi API, không có thao tác. Để ngoài kiểm tra
        phiên đăng nhập để tải lại lúc phiên hết hạn không hiện màn đăng nhập / báo lỗi trước mặt khách. */}
    <Route path="/pos/customer-display" element={<ManHinhKhachPage />} />

    {/* ========== BACKOFFICE ROUTES (CÓ SIDEBAR + HEADER) ========== */}
    <Route element={<ProtectedRoute />}>
      <Route element={<BackofficeLayout />}>
      {/* Dashboard */}
      <Route path="/dashboard" element={<Dashboard />} />

      {/* Hồ sơ cá nhân (mở từ menu tài khoản ở Header) */}
      <Route path="/profile" element={<UserDetail />} />
      {/* Legacy: /user/:id chuyển hướng sang /profile, chặn xem hồ sơ người dùng khác */}
      <Route path="/user/:id" element={<Navigate to="/profile" replace />} />
      <Route path="/user" element={<Navigate to="/profile" replace />} />

      {/* User management: chỉ quản trị viên (AdminController) */}
      <Route element={<RequireRole roles={VAI_TRO_NGUOI_DUNG} />}>
        <Route path="/users" element={<ViewUserListByAdmin />} />
        {/* Thêm người dùng là popup trên trang danh sách; giữ đường dẫn cũ để mở sẵn popup */}
        <Route path="/users/add" element={<Navigate to="/users" replace state={{ openCreateUser: true }} />} />
        {/* Nhật ký đăng nhập toàn hệ thống: phải đứng TRƯỚC /users/:id để không bị nhận nhầm là id */}
        <Route path="/users/sign-in-log" element={<NhatKyDangNhapPage />} />
        <Route path="/users/:id" element={<ViewUserDetailByAdmin />} />
        <Route
          path="/users/:id/edit-role"
          element={<EditUserRoleByAdmin />}
        />
      </Route>

      {/* Danh mục, thuộc tính (màu, size, chất liệu, thương hiệu): SRS 4.4 chỉ quản trị viên, kể cả xem trang quản lý.
          Vai trò khác vẫn đọc danh mục, thuộc tính qua ô chọn / bộ lọc ở màn sản phẩm. */}
      <Route path="/attribute" element={<Navigate to="/attributes" replace />} />
      <Route element={<RequireRole roles={VAI_TRO_DANH_MUC} />}>
        <Route path="/attributes" element={<ProductAttributeHub />} />
        <Route path="/categories" element={<DanhMucQuanAoTree />} />
      </Route>

      {/* Product */}
      <Route path="/products" element={<ProductList />} />
      {/* Tem mã vạch: in tem cho quản trị viên, quản lý kho, nhân viên kho, nhân viên bán hàng; giá bán chỉ xem */}
      <Route element={<RequireRole roles={VAI_TRO_IN_TEM} />}>
        <Route path="/products/barcode-labels" element={<TemMaVachPage />} />
      </Route>
      {/* Legacy: màn "Giá bán & tem mã vạch" và "Biến thể SKU & giá" cũ */}
      <Route path="/products/gia-ban-tem" element={<Navigate to="/products/barcode-labels" replace />} />
      <Route path="/sku-builder" element={<Navigate to="/products/barcode-labels" replace />} />
      {/* Legacy: URL tiếng Việt cũ chuyển hướng sang URL mới, giữ bookmark không bị hỏng */}
      <Route path="/danh-muc-quan-ao" element={<Navigate to="/categories" replace />} />
      <Route path="/products/:id" element={<ProductDetail />} />
      {/* Warehouse */}
      <Route element={<RequireRole roles={VAI_TRO_DANH_SACH_KHO} />}>
        <Route path="/warehouse" element={<Warehouse />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_KHO} />}>
        <Route path="/warehouse/locations" element={<ViTriKhoPage />} />
      </Route>

      {/* Purchase Order */}
      {/* Yêu cầu nhập hàng (danh sách, chi tiết): quản lý kho, nhân viên kho; nhân viên mua hàng chỉ xem (SRS 4.4) */}
      <Route element={<RequireRole roles={VAI_TRO_XEM_YEU_CAU_NHAP} />}>
        <Route path="/purchase-requests" element={<PurchaseRequestList />} />
        <Route path="/purchase-requests/dss" element={<DssReplenishmentPage />} />
        <Route path="/purchase-requests/dss1" element={<DssReplenishmentPageCu />} />
      </Route>
      {/* Yêu cầu báo giá (danh sách, chi tiết): nhân viên mua hàng; quản lý kho xem để so báo giá trước khi chốt đơn mua.
          Máy chủ bỏ giá mua với vai trò không xem đơn mua và màn tự ẩn cột giá */}
      <Route element={<RequireRole roles={VAI_TRO_XEM_YEU_CAU_BAO_GIA} />}>
        <Route path="/quotation-requests" element={<QuotationRequestList />} />
        <Route path="/quotation-requests/:id" element={<QuotationRequestDetail />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_DON_MUA} />}>
        <Route path="/purchase-orders" element={<PurchaseOrder />} />
        <Route path="/purchase-orders/:id" element={<PurchaseOrderDetail />} />
        {/* Báo giá của nhà cung cấp (có giá mua): cùng vai trò xem đơn mua */}
        <Route path="/quotation/:id" element={<QuotationDetail />} />
      </Route>
      {/* Tạo yêu cầu nhập hàng: quản lý kho, nhân viên kho tại kho của mình (khớp POST /nghiep-vu/yeu-cau-mua-hang/create) */}
      <Route element={<RequireRole roles={VAI_TRO_TAO_YEU_CAU_NHAP} />}>
        <Route path="/purchase-requests/create" element={<CreatePurchaseRequestPage />} />
      </Route>
      {/* Gửi yêu cầu báo giá cho nhà cung cấp: khớp POST /nghiep-vu/don-mua-hang/gui-yeu-cau-bao-gia */}
      <Route element={<RequireRole roles={VAI_TRO_GUI_YEU_CAU_BAO_GIA} />}>
        <Route path="/purchase-requests/:id/send-quotation" element={<SendQuotationRequestPage />} />
        <Route path="/quotation-requests/create" element={<QuotationRequestCreate />} />
      </Route>
      <Route path="/purchase-requests/:id/gui-bao-gia" element={<GuiBaoGiaCuRedirect />} />
      <Route element={<RequireRole roles={VAI_TRO_TAO_DON_MUA} />}>
        <Route path="/purchase-orders/create" element={<PurchaseOrderCreateManual />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_XEM_YEU_CAU_NHAP} />}>
        <Route path="/purchase-requests/:id" element={<PurchaseRequestDetail />} />
      </Route>


      {/* Supplier — SRS 4.4 "Supplier": quản trị viên, nhân viên mua hàng. Thêm / Sửa là popup; giữ đường dẫn cũ để link
          cũ không hỏng */}
      <Route element={<RequireRole roles={VAI_TRO_NHA_CUNG_CAP} />}>
        <Route path="/supplier" element={<SupplierList />} />
        <Route path="/supplier/new" element={<Navigate to="/supplier" replace state={{ openCreateSupplier: true }} />} />
        <Route path="/supplier/view/:id" element={<SupplierViewRedirect />} />
        <Route path="/supplier/:id" element={<SupplierDetailView />} />
      </Route>
      <Route
        element={<RequireRole roles={["quan_tri_vien", "quan_ly_kho", "nhan_vien_kho", "nhan_vien_mua_hang"]} />}
      >
        <Route path="/supplier-barcodes" element={<MaVachNhaCungCapPage />} />
      </Route>

      {/* Customer: khớp KhachHangController — SRS 4.4 "Customer": quản trị viên, nhân viên bán hàng */}
      <Route element={<RequireRole roles={VAI_TRO_KHACH_HANG} />}>
        <Route path="/customers" element={<KhachHangPage />} />
        <Route path="/customers/:id" element={<KhachHangDetails />} />
      </Route>
      <Route path="/customers/:id/edit" element={<SuaKhachHangRedirect />} />

      {/* Receipt: vai trò kho (PhieuNhapKhoController); danh sách và chi tiết cho thêm nhân viên mua hàng chỉ xem */}
      <Route element={<RequireRole roles={VAI_TRO_XEM_PHIEU_NHAP} />}>
        <Route path="/goods-receipts" element={<PhieuNhapKhoList />} />
        <Route path="/goods-receipts/:id" element={<PhieuNhapKhoDetail />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_KHO} />}>
        <Route path="/goods-receipts/create" element={<PhieuNhapKhoCreate />} />
        <Route path="/goods-receipts/:phieuNhapKhoId/lot-input/:bienTheSanPhamId" element={<KhaiBaoLo />} />
        {/* FO-097/098: kiểm đếm & khóa lô một biến thể của phiếu nhập từ đơn mua */}
        <Route path="/goods-receipts/:phieuNhapKhoId/receive/:bienTheSanPhamId" element={<KiemDemLo />} />
      </Route>

      {/* Issue: vai trò kho (PhieuXuatKhoController); trang xem chỉ đọc cho thêm nhân viên bán hàng */}
      <Route element={<RequireRole roles={VAI_TRO_KHO} />}>
        <Route path="/goods-issues" element={<PhieuXuatKhoList />} />
        <Route path="/goods-issues/create" element={<PhieuXuatKhoCreate />} />
        <Route path="/goods-issues/:id" element={<PhieuXuatKhoDetail />} />
        <Route path="/goods-issues/:phieuXuatKhoId/pick-lot/:chiTietPhieuXuatKhoId" element={<PickLot />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_XEM_PHIEU_XUAT} />}>
        <Route path="/goods-issues/:id/view" element={<PhieuXuatKhoView />} />
      </Route>

      {/* Sales-orders */}
      <Route element={<RequireRole roles={VAI_TRO_DON_BAN} />}>
        <Route path="/sales-orders" element={<DonBanHangList />} />
        <Route path="/sales-orders/:id" element={<DonBanHangDetail />} />
      </Route>
      {/* Đơn bán chỉ tạo từ quầy POS và sàn: đường dẫn cũ của màn tạo đơn thủ công về danh sách đơn bán */}
      <Route path="/sales-orders/create" element={<Navigate to="/sales-orders" replace />} />
      <Route path="/sales-quotations/*" element={<Navigate to="/sales-orders" replace />} />

      {/* Chuyen kho noi bo: vai trò kho (PhieuChuyenKhoController) */}
      <Route element={<RequireRole roles={VAI_TRO_KHO} />}>
        <Route path="/transfer-tickets" element={<PhieuChuyenKhoList />} />
        <Route path="/transfer-tickets/create" element={<PhieuChuyenKhoCreate />} />
        <Route path="/transfer-tickets/:id" element={<PhieuChuyenKhoDetail />} />
        <Route path="/transfer-tickets/:id/receive" element={<NhanHangChuyenKho />} />
        <Route path="/transfer-tickets/adjustments/:id" element={<PhieuDieuChinhChuyenKho />} />
      </Route>

      {/* Kiểm kê kho hàng: đúng vai trò máy chủ cho (KiemKeController). Lập / sửa đợt: quản trị viên, quản lý kho và nhân
          viên kho có quyền "Lập đợt kiểm kê" — trang Tạo đợt tự chặn người không có quyền (components/kiem-ke/quyenLapDot) */}
      <Route element={<RequireRole roles={VAI_TRO_KHO} />}>
        <Route path="/stock-take/new" element={<StockTakeCreate />} />
        <Route path="/stock-take/:id/edit" element={<StockTakeCreate />} />
        <Route path="/stock-take" element={<StockTakeList />} />
        <Route path="/stock-take/lock-map" element={<StockTakeLockMap />} />
        {/* Hàng chưa có kệ: mục ở Kho hàng, cùng vai trò với API xếp kệ; URL cũ trong kiểm kê chuyển hướng */}
        <Route path="/warehouse/unshelved" element={<StockTakeUnshelved />} />
        <Route path="/stock-take/unshelved" element={<HangChuaCoKeRedirect />} />
        <Route path="/stock-take/:id" element={<StockTakeDetail />} />
      </Route>

      {/* Chuyển kệ nội bộ (UC-7.4 Scan-to-Move): vai trò kho và nhân viên bán hàng kiêm kho cửa hàng (ChuyenKeNoiBoController) */}
      <Route element={<RequireRole roles={VAI_TRO_CHUYEN_KE} />}>
        <Route path="/warehouse/bin-moves" element={<BinMovePage />} />
        <Route path="/warehouse/bin-moves/history" element={<BinMoveHistory />} />
      </Route>

      {/* Báo cáo (UC 11.3–11.5): doanh thu, sản phẩm bán chạy cho quản trị viên và nhân viên bán hàng (cửa hàng mình,
          máy chủ không gửi giá vốn / lợi nhuận); nhập xuất cho quản trị viên, quản lý kho, nhân viên kho */}
      <Route element={<RequireRole roles={VAI_TRO_BAO_CAO_DOANH_THU} />}>
        <Route path="/reports/revenue" element={<BaoCaoDoanhThu />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_BAO_CAO_SAN_PHAM} />}>
        <Route path="/reports/products" element={<BaoCaoSanPham />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_BAO_CAO_NHAP_XUAT} />}>
        <Route path="/reports/stock-movements" element={<NhatKyNhapXuat />} />
      </Route>
      {/* Xuất dữ liệu kế toán (AMIS): API chỉ cho quản trị viên */}
      <Route element={<RequireRole roles={VAI_TRO_XUAT_KE_TOAN} />}>
        <Route path="/reports/accounting-export" element={<XuatDuLieuKeToan />} />
        <Route path="/reports/accounting-export/new" element={<TaoLoKeToan />} />
        <Route path="/reports/accounting-export/:id" element={<ChiTietLoKeToan />} />
      </Route>
      <Route path="/reports/inventory" element={<TonKhoTongQuan />} />
      {/* Legacy: URL tiếng Việt cũ chuyển hướng sang URL mới */}
      <Route path="/bao-cao/doanh-thu" element={<Navigate to="/reports/revenue" replace />} />
      {/* Báo cáo khách hàng đã bỏ (hệ thống không có chương trình khách thân thiết): đường dẫn cũ sang báo cáo doanh thu,
          cùng người xem là quản trị viên và nhân viên bán hàng */}
      <Route path="/reports/customers" element={<Navigate to="/reports/revenue" replace />} />
      <Route path="/bao-cao/khach-hang" element={<Navigate to="/reports/revenue" replace />} />
      <Route path="/bao-cao/xuat-nhap" element={<Navigate to="/reports/stock-movements" replace />} />
      <Route path="/bao-cao/ton-kho" element={<Navigate to="/reports/inventory" replace />} />

      {/* Màn "Duyệt yêu cầu tạo đơn" cũ: backend không còn API này; việc duyệt nằm ở Yêu cầu nhập hàng */}
      <Route path="/duyet-don-hang" element={<Navigate to="/purchase-requests" replace />} />

      {/*Lịch sử giao dịch kho: vai trò kho (LichSuGiaoDichKhoController) */}
      <Route element={<RequireRole roles={VAI_TRO_KHO} />}>
        <Route path="/inventory-transactions" element={<LichSuGiaoDichKhoList />} />
      </Route>
      {/* Legacy: URL tiếng Việt cũ chuyển hướng sang URL mới */}
      <Route path="/lich-su-giao-dich-kho" element={<Navigate to="/inventory-transactions" replace />} />

      {/* Trung tâm Cấu hình: menu trái + từng mục (SettingsLayout tự lọc mục theo vai trò, settings.config.js).
          Frontend chặn chỉ là UX — backend @RequireAuth mới là chốt chặn thật. */}
      <Route element={<RequireRole roles={SETTINGS_ROLES} />}>
        <Route path="/settings" element={<SettingsLayout />}>
          <Route path="product" element={<OperationsSettingsPage key="product" part="product" />} />
          <Route path="stock" element={<OperationsSettingsPage key="stock" part="stock" />} />
          <Route path="sync" element={<OperationsSettingsPage key="sync" part="sync" />} />
          <Route path="customer" element={<OperationsSettingsPage key="customer" part="customer" />} />
          <Route path="inbound" element={<OperationsSettingsPage key="inbound" part="inbound" />} />
          <Route path="documents" element={<OperationsSettingsPage key="documents" part="documents" />} />
          <Route path="transfer" element={<OperationsSettingsPage key="transfer" part="transfer" />} />
          <Route path="purchasing" element={<OperationsSettingsPage key="purchasing" part="purchasing" />} />
          <Route path="store" element={<StoreSettingsPage />} />
          <Route path="payment" element={<PaymentSettingsPage />} />
          <Route path="vat" element={<VatSettingsPage />} />
          <Route path="accounting" element={<AccountingSettingsPage />} />
          <Route path="print-templates" element={<PrintTemplateListPage />} />
        </Route>
        {/* Đường dẫn cũ */}
        <Route path="/settings/inventory" element={<Navigate to="/settings/stock" replace />} />
        <Route path="/settings/company-profile" element={<Navigate to="/settings/store" replace />} />
      </Route>

      {/* Trình sửa mẫu in một màn (xem trước + chỉnh sửa): toàn chiều rộng, ngoài khung Cấu hình.
          Đường dẫn cũ (trang xem mẫu, /edit, theo định danh mẫu) chuyển về trình sửa của loại chứng từ.
          Chỉ quản trị viên (SRS 4.4 "Print Template": cả danh sách mẫu ở Cấu hình › Mẫu in cũng chỉ quản trị viên). */}
      <Route element={<RequireRole roles={["quan_tri_vien"]} />}>
        <Route path="/settings/print-templates/:documentType" element={<PrintTemplateEditorPage />} />
        <Route path="/settings/print-templates/:documentType/edit" element={<MauInRedirect />} />
        <Route path="/settings/print-templates/:documentType/:templateId" element={<MauInRedirect />} />
        <Route path="/settings/print-templates/:documentType/:templateId/edit" element={<MauInRedirect />} />
      </Route>

      {/* Xuất kho theo Pick List (FO-045–047) — vai trò kho, khớp @RequireAuth của NhatHangController.
          Đường dẫn tĩnh được ưu tiên hơn /goods-issues/:id nên không đè chi tiết phiếu xuất. */}
      <Route element={<RequireRole roles={VAI_TRO_KHO} />}>
        <Route path="/goods-issues/pending-orders" element={<DonChoXuatPage />} />
        <Route path="/goods-issues/pick-lists" element={<PickListList />} />
        <Route path="/goods-issues/pick-lists/:id" element={<PickListDetail />} />
        <Route path="/goods-issues/packing/:donId" element={<DongGoiPage />} />
      </Route>

      {/* Đối soát chuyển khoản: xử lý giao dịch đã nhận tiền nhưng chưa có đơn — chỉ quản trị viên (khớp @RequireAuth) */}
      <Route element={<RequireRole roles={["quan_tri_vien"]} />}>
        <Route path="/pos-transfers" element={<DoiSoatChuyenKhoan />} />
      </Route>

      {/* Kênh bán hàng (FO-073–077) — chỉ quản trị viên; màn Hiệu năng & Đề xuất cho cả quản lý kho xem */}
      <Route element={<RequireRole roles={VAI_TRO_DANH_SACH_KHO} />}>
        <Route path="/channels/analytics" element={<OmnichannelAnalyticsPage />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_KENH_BAN} />}>
        <Route path="/channels" element={<ChannelsPage />} />
        {/* Mỗi sàn (shopify, lazada, tiktok) cùng bộ trang; sàn chờ cấp API (shopee) chỉ có màn giới thiệu, trang con
            chuyển về đó; mã sàn lạ thì KenhHopLe hiện "Không tìm thấy trang" */}
        <Route element={<KenhHopLe />}>
          {/* Trang quay về sau khi người bán đồng ý trên trang của sàn (redirect_uri của ứng dụng) */}
          <Route path="/channels/oauth/callback/:maKenh" element={<OAuthCallbackPage />} />
          <Route path="/channels/:maKenh" element={<ChannelSyncDashboard />} />
          <Route path="/channels/:maKenh/setup" element={<ChannelSetupWizard />} />
          <Route path="/channels/:maKenh/products" element={<ChannelMappingsPage />} />
          <Route path="/channels/:maKenh/orders" element={<ChannelOrdersPage />} />
          <Route path="/channels/:maKenh/tools" element={<ChuyenSangSanPham />} />
          <Route path="/channels/:maKenh/settings" element={<ChannelSettingsPage />} />
        </Route>
      </Route>
      </Route>

      {/* POS — Bán hàng tại quầy: màn hình toàn màn hình riêng, NGOÀI BackofficeLayout
          (không sidebar/header quản trị). Vẫn dưới ProtectedRoute; chỉ quản trị viên
          + nhân viên bán hàng (khớp sidebar; backend vẫn là chốt chặn thật). */}
      <Route element={<PosLayout />}>
        <Route element={<RequireRole roles={VAI_TRO_BAN_TAI_QUAY} />}>
          <Route path="/pos" element={<PosPage />} />
          {/* Trả hàng tại quầy theo hóa đơn POS gốc (đặc tả BA "Trả hàng / Đổi hàng tại POS") */}
          <Route path="/pos/returns" element={<PosReturnsPage />} />
        </Route>
      </Route>

      {/* In phiếu — ngoài BackofficeLayout (không sidebar/header, không bị shell clipping); cùng vai trò với trang chi tiết */}
      <Route element={<RequireRole roles={VAI_TRO_BAN_TAI_QUAY} />}>
        <Route path="/pos/returns/:id/print" element={<PosReturnPrintPage />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_XEM_YEU_CAU_NHAP} />}>
        <Route path="/purchase-requests/:id/print" element={<PurchaseRequestPrint />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_XEM_YEU_CAU_BAO_GIA} />}>
        <Route path="/quotation-requests/:id/print" element={<QuotationRequestPrint />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_DON_MUA} />}>
        <Route path="/purchase-orders/:id/print" element={<PurchaseOrderPrint />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_XEM_PHIEU_NHAP} />}>
        <Route path="/goods-receipts/:id/print" element={<PhieuNhapKhoPrint />} />
        <Route path="/supplier-returns/:id/print" element={<InBienBanTraHang />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_KHO} />}>
        <Route path="/goods-issues/:id/print" element={<PhieuXuatKhoPrint />} />
        <Route path="/goods-issues/:id/print-packing-slip" element={<EcommercePackingSlipPrint />} />
        {/* Chuyển kho nội bộ: loai = yeu-cau | lenh-dieu-dong | xknb | bien-ban; phiếu điều chỉnh kho in riêng */}
        <Route path="/transfer-tickets/:id/print/:loai" element={<InChuyenKho />} />
        <Route path="/transfer-tickets/adjustments/:id/print" element={<InChuyenKho dieuChinh />} />
      </Route>
      {/* Kiểm kê: biên bản cùng vai trò với chi tiết đợt; phiếu điều chỉnh có giá vốn nên chỉ quản trị viên, quản lý kho */}
      <Route element={<RequireRole roles={VAI_TRO_KHO} />}>
        <Route path="/stock-take/:id/print" element={<InKiemKe loai="bien-ban" />} />
      </Route>
      <Route element={<RequireRole roles={["quan_tri_vien", "quan_ly_kho"]} />}>
        <Route path="/stock-take/:id/print-adjustment" element={<InKiemKe loai="dieu-chinh" />} />
      </Route>
      {/* Hóa đơn bán hàng: SRS 4.4 "Invoice" chỉ nhân viên bán hàng (và quản trị viên) */}
      <Route element={<RequireRole roles={VAI_TRO_GHI_DON_BAN} />}>
        <Route path="/sales-orders/:id/invoice" element={<DonBanHangInvoice />} />
      </Route>
      <Route element={<RequireRole roles={VAI_TRO_DON_BAN} />}>
        <Route path="/sales-orders/:id/print-packing-slip" element={<SalesOrderPackingSlipPrint />} />
      </Route>
    </Route>

    {/* ========== 404 ========== */}
    <Route
      path="*"
      element={<NotFound404 />}
    />
  </>
);

ghiNhanCayDuongDan(createRoutesFromChildren(CAY_DUONG_DAN));

// Mở app (F5, link trực tiếp) khi đã đăng nhập: tải tệp trang song song với lúc ProtectedRoute hỏi máy chủ /me,
// thay vì chờ /me xong mới bắt đầu tải. Gõ thẳng tên miền ("/") thì RootOAuthRedirect sẽ chuyển về Tổng quan.
try {
  if (localStorage.getItem("access_token")) {
    const { pathname, search } = window.location;
    taiTruocDuongDan(pathname === "/" && !search ? "/dashboard" : pathname + search);
  }
} catch {
  // Trình duyệt chặn lưu trữ: bỏ qua, trang vẫn tải lúc dựng như thường
}

export default function App() {
  return (
    <BrowserRouter>
      {/* Toaster global: dùng chung cho mọi trang (kể cả auth — toast từ ProtectedRoute
          cần sống sót khi chuyển sang /login, nơi BackofficeLayout không còn mount) */}
      <Toaster />
      <ThanhTaiTrang />
      {/* Chờ tải / lỗi của trang ngoài khung quản trị (trang in, đăng nhập, quên mật khẩu...); trong khung thì
          BackofficeLayout, SettingsLayout, PosLayout có vùng riêng để menu vẫn hiện */}
      <VungTaiTrang className="min-h-dvh">
      <Routes>{CAY_DUONG_DAN}</Routes>
      </VungTaiTrang>
    </BrowserRouter>
  );
}
