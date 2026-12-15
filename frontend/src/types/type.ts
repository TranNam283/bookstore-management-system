export interface User {
  id?: string;
  fullname: string;
  email: string;
  role?: number;
  password?: string;
  status?: number;
}

export interface Category {
  id?: string;
  name: string;
  slug?: string;
  status: number;
}

export interface Author {
  id?: string;
  fullname: string;
  slug?: string;
}

export interface Publisher {
  id?: string;
  name: string;
  slug?: string;
}

export interface Book {
  id: string;
  images: ImageBook[];
  title: string;
  price: number;
  discount: number;
  description: string;
  publicationDate: string;
  numberOfPages: number;
  weight: number;
  width: number;
  length: number;
  thickness: number;
  slug: string;
  status: number;
  stock: number;
  category: Category;
  author: Author;
  publisher: Publisher;
  totalSold?: number;
  createdAt?: string;
  promotionName?: string | null; // chương trình khuyến mãi đang áp (trang khách hàng)
}

export interface ImageBook {
  id: string;
  image: string;
}

export interface Address {
  id?: string;
  fullname: string;
  phone: string;
  speaddress: string;
  ward: string;
  city: string;
  user?: string;
}

export interface Order {
  id: string;
  orderCode: string;
  userId: string;
  fullname: string;
  phone: string;
  speaddress: string;
  city: string;
  ward: string;
  accountEmail: string;
  paymethod: string;
  items: ProductBuy[];
  status: number;
  total: number; // tổng thanh toán (sau giảm)
  subtotal?: number; // tổng tiền trước giảm
  discountTotal?: number; // tổng tiền giảm theo sản phẩm (khuyến mãi / giảm giá sách)
  orderPromotionId?: string | null; // khuyến mãi theo hóa đơn được áp dụng
  orderPromotionName?: string | null;
  orderDiscount?: number; // tiền giảm theo khuyến mãi hóa đơn
  voucherCode?: string | null; // mã giảm giá áp cho cả hóa đơn
  voucherDiscount?: number; // tiền giảm bằng voucher
  totalQuantity?: number;
  staffId?: string | null; // nhân viên xác nhận đơn
  staffName?: string | null;
  confirmedAt?: string | null;
  history?: OrderStatusHistory[];
  exportReceiptCode?: string | null;
  shipment?: Shipment | null; // vận đơn giao cho đơn vị vận chuyển
  cancelReason?: string | null;
  cancelledBy?: string | null; // CUSTOMER / STAFF / PAYMENT / SYSTEM
  deliveredAt?: string | null;
  returnStatus?: "REQUESTED" | "APPROVED" | "REJECTED" | null;
  returnReason?: string | null;
  returnRequestedAt?: string | null;
  paymentExpiresAt?: string | null; // hạn thanh toán (đơn chờ thanh toán MoMo)
  createdAt: string;
}

export interface OrderStatusHistory {
  fromStatus: number | null;
  toStatus: number;
  staffName?: string | null;
  actor?: string | null; // CUSTOMER / STAFF / CARRIER / PAYMENT / SYSTEM
  note?: string | null;
  createdAt: string;
}

export interface ShipmentEvent {
  status: string;
  description?: string | null;
  location?: string | null;
  createdAt: string;
}

/** Vận đơn: cửa hàng bàn giao đơn cho đơn vị vận chuyển (bên thứ 3) */
export interface Shipment {
  carrier: string;
  trackingCode: string;
  status: string; // READY_TO_PICK / PICKED_UP / DELIVERING / DELIVERED / FAILED / CANCELLED
  statusLabel: string;
  codAmount: number;
  createdByName?: string | null;
  createdAt: string;
  pickedUpAt?: string | null;
  deliveredAt?: string | null;
  nextStatuses: string[]; // các bước ĐVVC được báo tiếp
  events: ShipmentEvent[];
  // thông tin đơn (trang giả lập đơn vị vận chuyển)
  orderCode?: string;
  orderStatus?: number;
  receiverName?: string;
  receiverPhone?: string;
  address?: string;
  paymethod?: string;
  totalQuantity?: number;
}

export interface ProductBuy {
  id: string;
  bookId: string;
  title: string;
  images: string[];
  quantity: number;
  price: number;
  discount: number;
  subtotal?: number; // quantity * price
  discountAmount?: number; // quantity * discount
  lineTotal?: number; // thành tiền
  promotionId?: string | null; // chương trình khuyến mãi áp cho dòng này
  promotionName?: string | null;
}

export interface OrderAdd {
  voucherCode?: string | null; // mã giảm giá (server kiểm tra lại)
  fullname: string;
  phone: string;
  speaddress: string;
  city: string;
  ward: string;
  paymethod: string;
  items: {
    bookId: string;
    quantity: number;
    price: number;
    discount: number;
  }[];
}

export interface Payment {
  id?: string;
  orderId: string;
  orderCode: string;
  paymethod: string;
  amount: number;
  transactionId: string;
  status: number;
  createdAt: string;
}

export interface ProductInCart {
  id: string;
  bookId: string;
  title: string;
  images: string[];
  price: number;
  discount: number;
  slug: string;
  name:string;
  quantity: number;
  stock: number;
}

export interface Cart {
  id?: string;
  user?: string;
  items: ProductInCart[];
}

export type Ward = {
  name: string;
  mergedFrom?: string[];
};

export type Province = {
  id: string;
  province: string;
  wards: Ward[];
};

// ---------------------------------------------------------------- phiếu nhập
export interface ImportReceiptItem {
  bookId: string;
  title?: string;
  image?: string | null;
  quantity: number;
  importPrice: number;
  lineTotal?: number;
}

export interface ImportReceipt {
  id: string;
  receiptCode: string;
  supplierId?: string | null;
  supplierName?: string | null;
  status?: number; // 1 hoàn tất, 0 đã hủy
  cancelledAt?: string | null;
  cancelReason?: string | null;
  publisherId?: string | null;
  publisherName?: string | null;
  staffId?: string | null;
  staffName?: string | null;
  note?: string | null;
  totalQuantity: number;
  totalAmount: number;
  createdAt: string;
  items: ImportReceiptItem[];
}

// ---------------------------------------------------------------- khách hàng (admin)
export interface CustomerSummary {
  id: string;
  fullname: string;
  email: string;
  phone?: string | null;
  address?: string | null;
  status: number;
  createdAt: string;
  cities: string[];
  orderCount: number;
  deliveredCount: number;
  cancelledCount?: number;
  totalSpent: number;
  firstOrderAt?: string | null;
  lastOrderAt?: string | null;
}

// ---------------------------------------------------------------- nhân viên (admin)
export interface StaffSummary {
  id: string;
  fullname: string;
  email: string;
  role: number; // 0 quản trị, 1 bán hàng, 2 kho
  roleName: string;
  status: number;
  createdAt: string;
  confirmedCount: number; // hóa đơn đã xác nhận / xử lý
  deliveredCount: number;
  cancelledCount: number;
  revenue: number; // tổng tiền hóa đơn giao thành công
  importReceiptCount: number;
  importAmount: number;
  exportReceiptCount: number;
  lastActivityAt?: string | null;
}

// ---------------------------------------------------------------- tìm kiếm nâng cao
export type SearchOperator = "=" | "!=" | ">" | "<" | ">=" | "<=" | "contains";

export interface SearchCondition {
  field: string;
  operator: SearchOperator;
  value: string;
}

export interface SearchGroup {
  logic: "AND" | "OR";
  conditions: SearchCondition[];
  not?: boolean; // NOT (...): phủ định cả nhóm
}

export interface AdvancedSearchRequest {
  keyword?: string;
  groups: SearchGroup[];
  page: number;
  limit: number;
  sortBy?: string;
  sortDir?: "asc" | "desc";
}

export interface SearchResponse<T> {
  items: T[];
  total: number;
  totalPages: number;
  page: number;
  limit: number;
  summary: Record<string, number>;
  cachedAt?: string | null;
}

export interface SearchField {
  key: string;
  label: string;
  type: "number" | "date" | "text" | "select";
  options?: { value: string; label: string }[];
  hint?: string;
  unit?: string;
  min?: number;
  max?: number;
  step?: number;
}

// ---------------------------------------------------------------- kho hàng
export interface Supplier {
  id: string;
  code: string;
  name: string;
  contactName?: string | null;
  phone?: string | null;
  email?: string | null;
  address?: string | null;
  taxCode?: string | null;
  status: number; // 1 đang hợp tác, 0 ngừng
  createdAt?: string;
  receiptCount?: number;
  totalImported?: number;
  lastImportAt?: string | null;
}

export type ExportType = "SALE" | "DAMAGED" | "RETURN_SUPPLIER" | "OTHER";

export interface ExportReceiptItem {
  bookId: string;
  title?: string;
  image?: string | null;
  quantity: number;
  unitPrice?: number;
  lineTotal?: number;
}

export interface ExportReceipt {
  id: string;
  receiptCode: string;
  type: ExportType;
  orderId?: string | null;
  orderCode?: string | null;
  supplierId?: string | null;
  supplierName?: string | null;
  staffName?: string | null;
  reason?: string | null;
  totalQuantity: number;
  totalAmount: number;
  createdAt: string;
  items: ExportReceiptItem[];
}

export interface StockMovement {
  id: string;
  bookId: string;
  bookTitle: string;
  type: string;
  quantityChange: number;
  stockAfter: number;
  refType?: string | null;
  refId?: string | null;
  refCode?: string | null;
  staffName?: string | null;
  note?: string | null;
  createdAt: string;
}

export interface CustomerDetail {
  customer: CustomerSummary;
  addresses: { fullname: string; phone: string; speaddress: string; ward: string; city: string }[];
  orders: Order[];
  ordersByStatus: Record<string, number>;
  topBooks: { title: string; quantity: number; amount: number }[];
}

export interface StaffDetail {
  staff: StaffSummary;
  orders: Order[];
  ordersByStatus: Record<string, number>;
  importReceipts: ImportReceipt[];
  exportReceipts: ExportReceipt[];
}

// ---------------------------------------------------------------- khuyến mãi & voucher
export type DiscountType = "PERCENT" | "FIXED";
export type PromotionScope = "ALL" | "CATEGORY" | "BOOK" | "ORDER";
export type PromoState = "RUNNING" | "UPCOMING" | "ENDED" | "PAUSED" | "SOLD_OUT";

export interface Promotion {
  id: string;
  code: string;
  name: string;
  description?: string | null;
  discountType: DiscountType;
  discountValue: number;
  maxDiscount?: number | null;
  minOrderValue?: number; // giá trị đơn tối thiểu (khuyến mãi theo hóa đơn)
  scope: PromotionScope;
  startAt: string;
  endAt: string;
  status: number;
  state: PromoState;
  categoryIds: string[];
  categoryNames: string[];
  bookIds: string[];
  bookTitles: string[];
  createdByName?: string | null;
  createdAt?: string;
  orderCount: number;
  quantity: number;
  discountTotal: number;
  revenue: number;
}

export interface PromotionDetail {
  promotion: Promotion;
  books: {
    id: string;
    title: string;
    image?: { image: string } | null;
    category?: string | null;
    price: number;
    ownDiscount: number;
    promotionDiscount: number;
    finalPrice: number;
    promotionWins: boolean;
    stock: number;
  }[];
  orders: {
    orderId: string;
    orderCode: string;
    createdAt: string;
    customer: string;
    status: number;
    quantity: number;
    discountAmount: number;
    lineTotal: number;
  }[];
}

export interface Voucher {
  id: string;
  code: string;
  name: string;
  description?: string | null;
  discountType: DiscountType;
  discountValue: number;
  maxDiscount?: number | null;
  minOrderValue: number;
  usageLimit: number;
  usedCount: number;
  perUserLimit: number;
  startAt: string;
  endAt: string;
  status: number;
  state: PromoState;
  createdByName?: string | null;
  createdAt?: string;
  remaining: number;
  totalDiscount: number;
}

export interface VoucherUsage {
  id: string;
  voucherId: string;
  voucherCode: string;
  orderId: string;
  orderCode: string;
  orderStatus: number;
  orderTotal: number;
  userId: string;
  customerName: string;
  customerEmail: string;
  discountAmount: number;
  usedAt: string;
}

/** Báo giá ở trang thanh toán (áp mã giảm giá). */
export interface OrderQuote {
  items: { bookId: string; title: string; quantity: number; price: number; discount: number; promotionName?: string | null; lineTotal: number }[];
  subtotal: number;
  discountTotal: number;
  orderDiscount: number;
  orderPromotionName?: string | null;
  voucherDiscount: number;
  total: number;
  voucherCode?: string;
  voucherName?: string;
  voucherError?: string;
}
