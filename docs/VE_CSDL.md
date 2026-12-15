# Hướng dẫn vẽ cơ sở dữ liệu ra giấy

Cô yêu cầu **vẽ CSDL ra giấy trước khi demo**. Tài liệu này giúp bạn vẽ đủ 26 bảng, 42 khóa ngoại của database `bookstore_dev` (đã chạy tới migration V8) trên **một tờ A3 nằm ngang**, theo thứ tự dễ nhớ, và trả lời được các câu hỏi về thiết kế.

> Xem sơ đồ đầy đủ ở cuối file (mục 7, Mermaid). GitHub và VS Code (extension *Markdown Preview Mermaid Support*) tự vẽ thành hình, bạn nhìn theo để chép ra giấy.

---

## 1. Chuẩn bị

- 1 tờ **A3** (hoặc 2 tờ A4 dán ngang), bút chì, bút bi **2 màu** (đen: bảng, đỏ: khóa / quan hệ), thước.
- Vẽ nháp bằng bút chì trước, chốt vị trí rồi mới tô bút bi.
- Mỗi bảng là 1 hình chữ nhật 2 ngăn:

```
┌──────────────────────────┐
│ orders                   │  ← tên bảng (in đậm)
├──────────────────────────┤
│ PK  id                   │  ← khóa chính: gạch chân hoặc ghi PK
│ FK  user_id   → user     │  ← khóa ngoại: ghi FK và bảng được tham chiếu
│ FK  staff_id  → user     │
│ FK  voucher_id→ voucher  │
│     order_code (UNIQUE)  │
│     total, status, ...   │  ← chỉ ghi các cột quan trọng
└──────────────────────────┘
```

- **Quan hệ 1 – n**: kẻ đường từ bảng "1" (có PK) sang bảng "n" (có FK). Đầu bảng "1" ghi số **1**, đầu bảng "n" ghi chữ **n** (hoặc vẽ chân chim ⋔). Có thể ghi tên quan hệ ngắn trên đường kẻ (ví dụ "đặt", "xác nhận").
- **Quan hệ n – n**: luôn tách thành **bảng trung gian** + 2 quan hệ 1 – n (ví dụ `promotion` – `promotion_category` – `category`).
- Không cần ghi các cột phụ (`created_at`, `slug`...) nếu thiếu chỗ, nhưng **bắt buộc có PK, FK và cột tiền** (`price`, `line_total`, `total`...).

---

## 2. Bố cục trên tờ A3 (5 cụm)

```
┌───────────────────────────────────────────────────────────────────────────────────┐
│  ① NGƯỜI DÙNG (trái trên)        ② SẢN PHẨM (giữa trên)        ⑤ KHUYẾN MÃI (phải trên) │
│   user   address   cart          author  publisher  category     promotion             │
│          cartitem                     book   imagebook           promotion_category    │
│                                                                  promotion_book        │
│                                                                  voucher  voucher_usage│
│                                                                                       │
│  ③ BÁN HÀNG (giữa dưới)                         ④ KHO HÀNG (phải dưới / trái dưới)     │
│   orders  orderdetail  payment                   supplier  import_receipt              │
│   order_status_history                           import_receipt_detail                 │
│   shipment  shipment_event                                                             │
│                                                  export_receipt  export_receipt_detail │
│                                                  stock_movement                        │
└───────────────────────────────────────────────────────────────────────────────────┘
```

Mẹo: đặt **`book` ở chính giữa tờ giấy**, vì có tới 9 bảng trỏ vào nó. Đặt **`user` ở góc trái**, vì 12 FK trỏ vào nó. `orders` nằm ngay dưới `book`.

---

## 3. Thứ tự vẽ (nhớ theo câu chuyện nghiệp vụ)

1. **Sản phẩm**: `category`, `author`, `publisher` → `book` → `imagebook`
   *"Sách thuộc 1 thể loại, 1 tác giả, 1 NXB, có nhiều ảnh."*
2. **Người dùng**: `user` → `address`, `cart` → `cartitem` (nối `cartitem` với `book`)
   *"Khách có sổ địa chỉ, 1 giỏ hàng, giỏ có nhiều dòng sách."*
3. **Bán hàng**: `orders` (FK `user_id` = khách, `staff_id` = nhân viên xác nhận) → `orderdetail` (FK `book_id`) → `payment`, `order_status_history` → `shipment` (vận đơn, FK `order_id`) → `shipment_event`
   *"Hóa đơn – chi tiết hóa đơn là main – sub form; giao hàng thì tạo vận đơn, đơn vị vận chuyển báo hành trình."*
4. **Kho**: `supplier` → `import_receipt` → `import_receipt_detail`; `export_receipt` (FK `order_id`) → `export_receipt_detail`; `stock_movement` (thẻ kho)
   *"Nhập hàng làm tăng tồn, bán / xuất làm giảm tồn, mỗi lần thay đổi ghi 1 dòng thẻ kho."*
5. **Khuyến mãi**: `promotion` + 2 bảng trung gian `promotion_category`, `promotion_book`; `voucher` → `voucher_usage`; thêm FK `orderdetail.promotion_id`, `orders.voucher_id`
   *"Chương trình giảm giá từng cuốn, voucher giảm cả hóa đơn."*

---

## 4. Danh sách 26 bảng (ghi lên giấy)

PK của mọi bảng là `id` kiểu chuỗi UUID, trừ 2 bảng trung gian dùng khóa chính ghép.

### ① Người dùng

| Bảng | Cột chính (FK in đậm) | Ý nghĩa |
|---|---|---|
| `user` | id, email (UNIQUE), password (bcrypt), fullname, **role** (0 quản trị, 1 bán hàng, 2 kho, 3 khách), status | Tài khoản cả nhân viên lẫn khách |
| `address` | id, **user_id**, fullname, phone, speaddress, ward, city | Sổ địa chỉ của khách |
| `cart` | id, **user_id** | Giỏ hàng (mỗi khách 1 giỏ) |
| `cartitem` | id, **cart_id**, **book_id**, quantity | Sách trong giỏ |

### ② Sản phẩm

| Bảng | Cột chính | Ý nghĩa |
|---|---|---|
| `category` | id, name, slug, status | Thể loại |
| `author` | id, fullname, slug | Tác giả |
| `publisher` | id, name, slug | Nhà xuất bản |
| `book` | id, title, price, discount (giảm riêng / cuốn), stock, status, **category_id**, **author_id**, **publisher_id** | Sách |
| `imagebook` | id, **book_id**, image | Ảnh sách |

### ③ Bán hàng

| Bảng | Cột chính | Ý nghĩa |
|---|---|---|
| `orders` | id, order_code (UNIQUE), **user_id** (khách), **staff_id** (NV xác nhận), **voucher_id**, **order_promotion_id**, voucher_code, status, paymethod, subtotal, discount_total, order_discount, voucher_discount, total, confirmed_at, cancel_reason, cancelled_by, delivered_at, return_status, return_reason, created_at | Hóa đơn (main) |
| `orderdetail` | id, **order_id**, **book_id**, **promotion_id**, quantity, price, discount, subtotal, discount_amount, line_total | Chi tiết hóa đơn (sub) – lưu **thành tiền từng dòng** |
| `payment` | id, **order_id**, amount, paymethod, transaction_id, status | Giao dịch MoMo / hoàn tiền |
| `order_status_history` | id, **order_id**, **staff_id**, from_status, to_status, actor, note | Lịch sử xử lý hóa đơn (actor: khách / nhân viên / ĐVVC / cổng thanh toán / hệ thống) |
| `shipment` | id, **order_id** (UNIQUE), **created_by** (NV bàn giao), tracking_code (UNIQUE), carrier, status, cod_amount, picked_up_at, delivered_at | Vận đơn giao cho đơn vị vận chuyển (V8) |
| `shipment_event` | id, **shipment_id**, status, description, location, created_at | Hành trình vận đơn do ĐVVC báo về (V8) |

Công thức cần nhớ:
- `orderdetail.subtotal = quantity × price`
- `discount_amount = quantity × discount`
- `line_total = subtotal − discount_amount`
- `orders.total = Σ subtotal − Σ discount_amount − voucher_discount`

### ④ Kho hàng

| Bảng | Cột chính | Ý nghĩa |
|---|---|---|
| `supplier` | id, code (UNIQUE), name, phone, email, status | Nhà cung cấp |
| `import_receipt` | id, receipt_code, **supplier_id**, **publisher_id**, **staff_id**, total_quantity, total_amount, status (1 hoàn tất / 0 hủy) | Phiếu nhập (tổng chi) |
| `import_receipt_detail` | id, **receipt_id**, **book_id**, quantity, import_price, line_total | Chi tiết phiếu nhập |
| `export_receipt` | id, receipt_code, type (SALE / DAMAGED / RETURN_SUPPLIER / OTHER), **order_id**, **supplier_id**, **staff_id**, total_amount | Phiếu xuất |
| `export_receipt_detail` | id, **receipt_id**, **book_id**, quantity, unit_price, line_total | Chi tiết phiếu xuất |
| `stock_movement` | id, **book_id**, **staff_id**, type, quantity_change (+/−), stock_after, ref_type, ref_code | Thẻ kho |

### ⑤ Khuyến mãi (V6)

| Bảng | Cột chính | Ý nghĩa |
|---|---|---|
| `promotion` | id, code (UNIQUE), name, discount_type (PERCENT / FIXED), discount_value, max_discount, scope (ALL / CATEGORY / BOOK), start_at, end_at, status, **created_by** | Chương trình khuyến mãi |
| `promotion_category` | **promotion_id** + **category_id** (PK ghép) | Thể loại được giảm (n – n) |
| `promotion_book` | **promotion_id** + **book_id** (PK ghép) | Sách được giảm (n – n) |
| `voucher` | id, code (UNIQUE), discount_type, discount_value, max_discount, min_order_value, usage_limit, used_count, per_user_limit, start_at, end_at, status, **created_by** | Mã giảm giá |
| `voucher_usage` | id, **voucher_id**, **order_id** (UNIQUE), **user_id**, discount_amount, used_at | Lịch sử dùng mã |

---

## 5. Danh sách quan hệ (42 khóa ngoại)

| Bảng "1" | Bảng "n" (cột FK) | Đọc là |
|---|---|---|
| user | address (user_id), cart (user_id) | 1 khách có nhiều địa chỉ / 1 giỏ |
| user | orders (**user_id**) | 1 khách đặt nhiều hóa đơn |
| user | orders (**staff_id**) | 1 nhân viên xác nhận nhiều hóa đơn |
| user | order_status_history, import_receipt, export_receipt, stock_movement (staff_id), shipment (created_by) | nhân viên thao tác chứng từ |
| user | promotion (created_by), voucher (created_by), voucher_usage (user_id) | |
| category / author / publisher | book | 1 thể loại / tác giả / NXB có nhiều sách |
| book | imagebook, cartitem, orderdetail, import_receipt_detail, export_receipt_detail, stock_movement, promotion_book | |
| cart | cartitem | |
| orders | orderdetail, payment, order_status_history, export_receipt, voucher_usage, shipment | |
| shipment | shipment_event | 1 vận đơn có nhiều mốc hành trình |
| supplier | import_receipt, export_receipt | |
| publisher | import_receipt | |
| import_receipt | import_receipt_detail | |
| export_receipt | export_receipt_detail | |
| promotion | promotion_category, promotion_book, orderdetail (promotion_id), orders (order_promotion_id) | |
| category | promotion_category | |
| voucher | orders (voucher_id), voucher_usage | |

**Các quan hệ n – n (vẽ qua bảng trung gian):**

| n – n | Bảng trung gian | Thuộc tính riêng của quan hệ |
|---|---|---|
| orders ↔ book | `orderdetail` | quantity, price, discount, line_total |
| cart ↔ book | `cartitem` | quantity |
| import_receipt ↔ book | `import_receipt_detail` | quantity, import_price |
| export_receipt ↔ book | `export_receipt_detail` | quantity, unit_price |
| promotion ↔ category | `promotion_category` | (không có) |
| promotion ↔ book | `promotion_book` | (không có) |

**Quan hệ 1 – 1 trên thực tế:**
- `orders` – `export_receipt` (SALE): mỗi hóa đơn có tối đa 1 phiếu xuất bán.
- `orders` – `voucher_usage`: `order_id` UNIQUE, mỗi hóa đơn dùng tối đa 1 mã.
- `orders` – `shipment`: `order_id` UNIQUE, mỗi hóa đơn có tối đa 1 vận đơn.

**Hai quan hệ giữa cùng 2 bảng:** `user` – `orders` có 2 đường. `user_id` là **khách đặt hàng**, `staff_id` là **nhân viên xác nhận**. Trên giấy vẽ 2 đường riêng và ghi rõ tên.

---

## 6. Câu hỏi thiết kế CSDL hay gặp

**Vì sao `orderdetail` lưu lại `price`, `discount`, `line_total` mà không lấy từ bảng `book`?**
Giá sách và khuyến mãi thay đổi theo thời gian. Hóa đơn phải giữ đúng giá **tại thời điểm bán** (giá lịch sử). Cô cũng yêu cầu "lưu thành tiền từng dòng", và thống kê theo sản phẩm cộng trực tiếp `line_total`.

**`orders.total` là dữ liệu dư thừa (tính được từ chi tiết), sao vẫn lưu?**
Là dư thừa có kiểm soát (denormalization) để thống kê nhanh, không phải JOIN và cộng lại mỗi lần. Tính nhất quán được đảm bảo theo 2 cách:
- Code: `Order.recalculateTotals()` luôn tính lại tổng.
- SQL đối chiếu: `db/demo_queries.sql` mục 12f, kết quả phải rỗng.

**Vì sao `orders` lưu cả `voucher_id` lẫn `voucher_code`?**
`voucher_id` là khóa ngoại để JOIN. `voucher_code` là bản chụp mã tại lúc đặt, nên nếu sau này sửa hoặc xóa voucher thì hóa đơn cũ vẫn hiện đúng mã (FK để `ON DELETE SET NULL`).

**Có cần bảng `voucher_usage` không, khi `voucher.used_count` đã có số lượt?**
Cần.
- `used_count` để kiểm tra nhanh còn lượt hay không.
- `voucher_usage` để biết **ai** dùng, ở **hóa đơn nào**, giảm bao nhiêu, và để chặn "mỗi khách tối đa N lần".
- Hai nguồn phải khớp nhau; câu kiểm tra nằm cuối file V6.

**Database đạt chuẩn mấy?**
Các bảng danh mục và chứng từ đạt **3NF**: mỗi cột phụ thuộc trực tiếp vào khóa chính, nhóm lặp đã tách sang bảng chi tiết. Ngoại lệ có chủ đích là các cột tổng tiền và cột "chụp" giá (lý do như trên).

**Vì sao khuyến mãi theo thể loại / sách lại dùng bảng trung gian?**
1 chương trình áp cho nhiều thể loại, 1 thể loại có thể nằm trong nhiều chương trình. Đây là quan hệ n – n, nên phải tách bảng trung gian, không lưu danh sách id vào một cột.

**Ràng buộc nào đảm bảo dữ liệu đúng?**
- `UNIQUE`: `email`, `order_code`, `promotion.code`, `voucher.code`, `voucher_usage.order_id`, `shipment.order_id`, `shipment.tracking_code`.
- `CHECK`: `end_at > start_at`, `discount_value > 0`, `0 ≤ used_count ≤ usage_limit`.
- `FOREIGN KEY ... ON DELETE CASCADE / SET NULL`.

**Thẻ kho `stock_movement` để làm gì, khi `book.stock` đã có tồn kho?**
`book.stock` chỉ cho biết tồn **hiện tại**. Thẻ kho lưu **lịch sử từng lần tăng / giảm** (nhập, bán, hủy, xuất, điều chỉnh) cùng tồn sau mỗi lần, nhờ đó lập được báo cáo nhập – xuất – tồn theo khoảng ngày.

---

## 7. Sơ đồ ERD (Mermaid)

```mermaid
erDiagram
  user ||--o{ address : "có"
  user ||--o| cart : "có"
  cart ||--o{ cartitem : "gồm"
  book ||--o{ cartitem : ""
  category ||--o{ book : "thuộc"
  author ||--o{ book : "viết"
  publisher ||--o{ book : "xuất bản"
  book ||--o{ imagebook : "ảnh"

  user ||--o{ orders : "đặt (user_id)"
  user ||--o{ orders : "xác nhận (staff_id)"
  voucher |o--o{ orders : "áp mã"
  orders ||--|{ orderdetail : "gồm"
  book ||--o{ orderdetail : ""
  promotion |o--o{ orderdetail : "giảm theo"
  orders ||--o{ payment : ""
  orders ||--o{ order_status_history : "lịch sử"
  user |o--o{ order_status_history : "nhân viên"
  promotion |o--o{ orders : "KM hóa đơn"
  orders ||--o| shipment : "vận đơn"
  user |o--o{ shipment : "bàn giao"
  shipment ||--o{ shipment_event : "hành trình"

  supplier ||--o{ import_receipt : "cung cấp"
  publisher |o--o{ import_receipt : ""
  user |o--o{ import_receipt : "lập phiếu"
  import_receipt ||--|{ import_receipt_detail : "gồm"
  book ||--o{ import_receipt_detail : ""
  orders |o--o| export_receipt : "xuất bán"
  supplier |o--o{ export_receipt : "trả hàng"
  user |o--o{ export_receipt : "lập phiếu"
  export_receipt ||--|{ export_receipt_detail : "gồm"
  book ||--o{ export_receipt_detail : ""
  book ||--o{ stock_movement : "thẻ kho"
  user |o--o{ stock_movement : ""

  user |o--o{ promotion : "tạo"
  promotion ||--o{ promotion_category : ""
  category ||--o{ promotion_category : ""
  promotion ||--o{ promotion_book : ""
  book ||--o{ promotion_book : ""
  user |o--o{ voucher : "tạo"
  voucher ||--o{ voucher_usage : "lượt dùng"
  orders ||--o| voucher_usage : ""
  user ||--o{ voucher_usage : "khách"

  user {
    string id PK
    string email UK
    string password
    string fullname
    int role "0 QT 1 BH 2 Kho 3 Khach"
    int status
  }
  book {
    string id PK
    string title UK
    double price
    double discount
    int stock
    string category_id FK
    string author_id FK
    string publisher_id FK
  }
  orders {
    string id PK
    string order_code UK
    string user_id FK
    string staff_id FK
    string voucher_id FK
    int status
    double subtotal
    double discount_total
    double voucher_discount
    double total
    string cancelled_by
    string return_status
  }
  shipment {
    string id PK
    string order_id FK "UK"
    string tracking_code UK
    string status
    double cod_amount
  }
  shipment_event {
    string id PK
    string shipment_id FK
    string status
    datetime created_at
  }
  orderdetail {
    string id PK
    string order_id FK
    string book_id FK
    string promotion_id FK
    int quantity
    double price
    double discount
    double line_total
  }
  promotion {
    string id PK
    string code UK
    string discount_type
    double discount_value
    double max_discount
    string scope
    datetime start_at
    datetime end_at
    int status
  }
  promotion_category {
    string promotion_id PK, FK
    string category_id PK, FK
  }
  promotion_book {
    string promotion_id PK, FK
    string book_id PK, FK
  }
  voucher {
    string id PK
    string code UK
    double discount_value
    double min_order_value
    int usage_limit
    int used_count
    int per_user_limit
  }
  voucher_usage {
    string id PK
    string voucher_id FK
    string order_id FK "UNIQUE"
    string user_id FK
    double discount_amount
  }
  import_receipt {
    string id PK
    string receipt_code UK
    string supplier_id FK
    string staff_id FK
    double total_amount
    int status
  }
  import_receipt_detail {
    string id PK
    string receipt_id FK
    string book_id FK
    int quantity
    double import_price
    double line_total
  }
  export_receipt {
    string id PK
    string receipt_code UK
    string type
    string order_id FK
    string supplier_id FK
  }
  stock_movement {
    string id PK
    string book_id FK
    string type
    int quantity_change
    int stock_after
  }
```

Muốn xem bản đầy đủ mọi cột thì mở MySQL Workbench → **Database → Reverse Engineer** → chọn `bookstore_dev`, Workbench sẽ tự vẽ ERD (xem `docs/HUONG_DAN_LOCAL_VA_DATABASE.md` mục 4.2).

---

## 8. Checklist trước khi nộp bản vẽ

- [ ] Đủ **26 bảng**, có tên bảng, PK, FK.
- [ ] Đủ 5 cụm, `book` ở giữa, `user` ở góc.
- [ ] Ghi **1 / n** ở hai đầu mọi đường nối.
- [ ] `user` – `orders` có **2 đường** (khách / nhân viên).
- [ ] 6 bảng trung gian n – n đều có (orderdetail, cartitem, import_receipt_detail, export_receipt_detail, promotion_category, promotion_book).
- [ ] Ghi công thức tiền của `orderdetail` và `orders` ở góc giấy.
- [ ] Đánh dấu UNIQUE: `email`, `order_code`, `promotion.code`, `voucher.code`, `voucher_usage.order_id`, `shipment.order_id`, `shipment.tracking_code`.
- [ ] Tự đọc to một lượt: "khách đặt hóa đơn → hóa đơn gồm nhiều dòng sách → mỗi dòng có thể được giảm theo một chương trình khuyến mãi → cả hóa đơn có thể dùng một voucher → giao hàng thì tạo vận đơn, đơn vị vận chuyển lấy hàng thì lập phiếu xuất và ghi thẻ kho".
