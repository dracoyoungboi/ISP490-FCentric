import apiClient from "@/services/apiClient";

const purchaseRequestService = {
    /**
     * Tạo yêu cầu mua hàng mới
     * POST /api/v1/nghiep-vu/yeu-cau-mua-hang/create
     */
    create: (data) => apiClient.post("/api/v1/nghiep-vu/yeu-cau-mua-hang/create", data),

    /**
     * Màn Tạo yêu cầu nhập hàng: Kho tổng nhận hàng và mọi mã nhập được kèm khả dụng, đang về, số đề xuất, cờ còn dư,
     * yêu cầu nhập đang mở. `khoId` trống: Kho tổng đầu tiên.
     * GET /api/v1/nghiep-vu/yeu-cau-mua-hang/hang-kho-tong?khoId=
     */
    hangKhoTong: (khoId) =>
        apiClient.get("/api/v1/nghiep-vu/yeu-cau-mua-hang/hang-kho-tong", { params: khoId ? { khoId } : undefined }),

    /**
     * Hạn giao sớm nhất cho yêu cầu tạo hôm nay: { soNgayBaoGia, hanBaoGiaNeuGui, hanGiaoSomNhat } (yyyy-MM-dd).
     * Hạn giao phải sau hạn báo giá nếu gửi yêu cầu báo giá hôm nay.
     * GET /api/v1/nghiep-vu/yeu-cau-mua-hang/han-giao-som-nhat
     */
    hanGiaoSomNhat: () => apiClient.get("/api/v1/nghiep-vu/yeu-cau-mua-hang/han-giao-som-nhat"),

    /**
     * Lấy chi tiết yêu cầu mua hàng theo id
     * GET /api/v1/yeu-cau-mua-hang/get-by-id/:id
     */
    getById: (id) => apiClient.get(`/api/v1/yeu-cau-mua-hang/get-by-id/${id}`),

    /**
     * Lọc danh sách yêu cầu mua hàng
     * POST /api/v1/yeu-cau-mua-hang/filter — `config` (tùy chọn): cấu hình axios, vd. { signal } để hủy lần tìm cũ
     */
    filter: (payload, config) => apiClient.post("/api/v1/yeu-cau-mua-hang/filter", payload, config),

    /**
     * Duyệt hoặc từ chối yêu cầu mua hàng đang Chờ duyệt
     * PUT /api/v1/nghiep-vu/yeu-cau-mua-hang/duyet-tu-choi/:id/:trangThai
     * trangThai: 2 = duyệt, 4 = từ chối (bắt buộc lyDoTuChoi, ≤ 500 ký tự)
     */
    approve: (id, trangThai, lyDoTuChoi) =>
        apiClient.put(
            `/api/v1/nghiep-vu/yeu-cau-mua-hang/duyet-tu-choi/${id}/${trangThai}`,
            trangThai === 4 ? { lyDoTuChoi } : {}
        ),

    /**
     * Gửi yêu cầu báo giá đến nhà cung cấp (sau khi duyệt)
     * POST /api/v1/nghiep-vu/don-mua-hang/gui-yeu-cau-bao-gia
     */
    sendQuotationRequest: (data) =>
        apiClient.post("/api/v1/nghiep-vu/don-mua-hang/gui-yeu-cau-bao-gia", data),
};

export default purchaseRequestService;