// Nhãn + màu dùng chung cho các trạng thái / loại chứng từ trong trang quản trị.

export type Tone = "gray" | "blue" | "indigo" | "green" | "amber" | "red" | "orange" | "teal";

export const EXPORT_TYPE: Record<string, { label: string; tone: Tone }> = {
  SALE: { label: "Xuất bán", tone: "blue" },
  DAMAGED: { label: "Hư hỏng / mất", tone: "red" },
  RETURN_SUPPLIER: { label: "Trả nhà cung cấp", tone: "orange" },
  OTHER: { label: "Xuất khác", tone: "gray" },
};

export const MOVEMENT_TYPE: Record<string, { label: string; tone: Tone }> = {
  OPENING: { label: "Tồn đầu kỳ", tone: "gray" },
  IMPORT: { label: "Nhập hàng", tone: "green" },
  SALE: { label: "Bán hàng", tone: "blue" },
  CANCEL_RETURN: { label: "Hủy / trả - hoàn kho", tone: "teal" },
  EXPORT: { label: "Xuất kho", tone: "orange" },
  IMPORT_CANCEL: { label: "Hủy phiếu nhập", tone: "red" },
  ADJUST: { label: "Điều chỉnh", tone: "indigo" },
};

// Vai trò tài khoản (cột user.role)
export const ROLE: Record<number, { label: string; short: string; tone: Tone; description: string }> = {
  0: {
    label: "Quản trị viên hệ thống",
    short: "Quản trị",
    tone: "red",
    description: "Toàn quyền: quản lý tài khoản nhân viên, khách hàng và mọi chức năng",
  },
  1: {
    label: "Nhân viên bán hàng",
    short: "Bán hàng",
    tone: "blue",
    description: "Xác nhận, xử lý hóa đơn; xem khách hàng",
  },
  2: {
    label: "Nhân viên kho",
    short: "Kho",
    tone: "teal",
    description: "Lập phiếu nhập / xuất, theo dõi tồn kho",
  },
  3: { label: "Khách hàng", short: "Khách", tone: "gray", description: "Mua hàng trên website" },
};

export const roleLabel = (role?: number | null) =>
  role === undefined || role === null ? "-" : (ROLE[role]?.label ?? "Không xác định");

export const PAYMETHOD_LABEL: Record<string, string> = {
  cod: "COD (tiền mặt)",
  momo: "Ví MoMo",
};

// Trạng thái chương trình khuyến mãi / voucher (tính theo thời điểm hiện tại)
export const PROMO_STATE: Record<string, { label: string; tone: Tone }> = {
  RUNNING: { label: "Đang chạy", tone: "green" },
  UPCOMING: { label: "Sắp diễn ra", tone: "blue" },
  ENDED: { label: "Đã kết thúc", tone: "gray" },
  PAUSED: { label: "Tạm dừng", tone: "amber" },
  SOLD_OUT: { label: "Hết lượt", tone: "red" },
};

export const PROMO_SCOPE: Record<string, string> = {
  ALL: "Tất cả sách",
  CATEGORY: "Theo thể loại",
  BOOK: "Sách chỉ định",
  ORDER: "Hóa đơn",
};

/** Mô tả mức giảm: "20% (tối đa 50.000đ)" hoặc "30.000đ". */
export const describeDiscount = (type: string, value: number, max?: number | null, perBook = false) =>
  type === "PERCENT"
    ? `${value}%${max ? ` (tối đa ${max.toLocaleString("vi-VN")}đ${perBook ? "/cuốn" : ""})` : ""}`
    : `${value.toLocaleString("vi-VN")}đ${perBook ? "/cuốn" : ""}`;

export const ORDER_STATUS_TONE: Record<number, Tone> = {
  [-1]: "gray",
  0: "amber",
  1: "blue",
  2: "indigo",
  3: "green",
  4: "red",
  5: "orange",
  6: "red",
};

// Ai chuyển trạng thái hóa đơn (cột order_status_history.actor)
export const ORDER_ACTOR: Record<string, { label: string; tone: Tone }> = {
  CUSTOMER: { label: "Khách hàng", tone: "teal" },
  STAFF: { label: "Nhân viên", tone: "blue" },
  CARRIER: { label: "Đơn vị vận chuyển", tone: "indigo" },
  PAYMENT: { label: "Cổng thanh toán", tone: "green" },
  SYSTEM: { label: "Hệ thống", tone: "gray" },
};

// Trạng thái vận đơn do đơn vị vận chuyển báo về
export const SHIPMENT_STATUS: Record<string, { label: string; tone: Tone }> = {
  READY_TO_PICK: { label: "Chờ lấy hàng", tone: "amber" },
  PICKED_UP: { label: "Đã lấy hàng", tone: "blue" },
  DELIVERING: { label: "Đang giao", tone: "indigo" },
  DELIVERED: { label: "Giao thành công", tone: "green" },
  FAILED: { label: "Giao thất bại", tone: "red" },
  CANCELLED: { label: "Đã hủy vận đơn", tone: "gray" },
};

// Yêu cầu trả hàng của khách
export const RETURN_STATUS: Record<string, { label: string; tone: Tone }> = {
  REQUESTED: { label: "Khách yêu cầu trả hàng - chờ duyệt", tone: "amber" },
  APPROVED: { label: "Đã duyệt trả hàng", tone: "orange" },
  REJECTED: { label: "Từ chối trả hàng", tone: "gray" },
};

export const TONE_CLASS: Record<Tone, string> = {
  gray: "text-gray-600",
  blue: "text-blue-700",
  indigo: "text-indigo-700",
  green: "text-emerald-700",
  amber: "text-amber-700",
  red: "text-red-700",
  orange: "text-orange-700",
  teal: "text-teal-700",
};
