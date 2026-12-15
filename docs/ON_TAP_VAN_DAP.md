# Ôn tập vấn đáp đồ án Nhà sách (MVC – Spring Boot + React + MySQL)

Đường dẫn code trong tài liệu tính từ thư mục `backend/src/main/java/com/bookstore/backend/` (viết tắt `BE/`) và `frontend/src/` (viết tắt `FE/`). Số dòng đúng với code tại thời điểm viết tài liệu. Nếu sửa code, dùng **Ctrl + Shift + O** trong VS Code để nhảy tới tên hàm.

---

## 0. Cách cô chấm

1. Chấm phần **demo** (đủ chức năng chưa) → ra **điểm đồ án**.
2. Cô hỏi chọn gói:
   - **Gói 5**: được 50% điểm đồ án vừa chấm, sau đó cô **hỏi mọi thứ trong đồ án**, phải trả lời được.
   - **Gói 7**: phải **code lại phần thống kê** cho cô xem. Cô **chọn 10 dòng code bất kỳ** và hỏi ý nghĩa.
3. Trước khi demo phải **vẽ CSDL ra giấy** → xem `docs/VE_CSDL.md`.
4. Cô sẽ để ý: **khuyến mãi**, **top quý**, **trình bày giao diện**.

**Chiến lược:** demo theo đúng thứ tự 7 yêu cầu trên bảng (mục 2). Học thuộc mục 3 (code ở đâu, chạy thế nào). Nếu chọn gói 7 thì luyện trước mục 5 ít nhất 3 lần, mỗi lần dưới 15 phút.

---

## 1. Chuẩn bị trước buổi (checklist)

- [ ] Chạy local: `powershell -ExecutionPolicy Bypass -File .\chay-local.ps1` (hoặc 2 terminal, xem `docs/HUONG_DAN_LOCAL_VA_DATABASE.md`). Mở http://localhost:5173/admin/login.
- [ ] Đăng nhập **`quanly@bookstore.vn` / `123456`** (quản trị). Mở sẵn một tab trình duyệt khác với tài khoản khách `minhanh.pham01@gmail.com` / `123456` để demo voucher ở trang thanh toán.
- [ ] Mở sẵn MySQL Workbench, kết nối `bookstore_dev`, mở file `db/demo_queries.sql` (mục 12, 13 là khuyến mãi và bảng thống kê đúng mẫu).
- [ ] Mở VS Code ở 4 file: `BE/service/InvoiceStatisticsService.java`, `BE/utils/AdvancedFilter.java`, `BE/cache/ListCache.java`, `BE/service/VoucherService.java`.
- [ ] Bản vẽ CSDL trên giấy (26 bảng).
- [ ] Kiểm tra console backend đang bật `show-sql`, để chứng minh khi tìm kiếm không có câu `select` mới.

---

## 2. Kịch bản demo (khoảng 12 phút, theo thứ tự trên bảng)

| # | Yêu cầu trên bảng | Thao tác trên giao diện | Câu nói ngắn |
|---|---|---|---|
| ① | Dòng code chạy câu truy vấn | Mở `BE/service/OrderService.java:248` (`findAll` trong `loadOrdersFromDatabase`) + console backend hiện câu `select` | "Đây là chỗ duy nhất đọc danh sách hóa đơn từ DB; sau đó mọi tìm kiếm / thống kê dùng lại list trên RAM." |
| ② | Tái sử dụng biến bộ nhớ (5' → 10') | Header admin: **"Phiên dữ liệu RAM 10': còn x phút"**. Tìm kiếm nhiều lần → console không có `select`. Bấm **Làm mới dữ liệu** → có lại 1 lượt `select` | "Danh sách giữ trên RAM 10 phút; thêm / sửa dữ liệu thì xóa cache để đọc lại." |
| ③ | Main – Sub form | **Bán hàng → Hóa đơn**: bảng DSHD bên trái, CTHD bên phải; phím ↑/↓ đổi hóa đơn | "DSHD là bảng `orders`, CTHD là `orderdetail` (quan hệ 1 – n)." |
| ④ | Tìm kiếm nâng cao `>, <, >=, <=, <>`, AND, OR, NOT | Hóa đơn → **Tìm kiếm nâng cao** → Thành phố chọn *Hồ Chí Minh* + *Hà Nội*, Tổng tiền *1.000.000 – 2.000.000* → **Tìm kiếm** | "Giao diện là form; code đổi thành điều kiện: chọn nhiều giá trị = OR, khoảng Từ – Đến = `>=` AND `<=`, ô chữ = contains, các ô nối nhau bằng AND. Backend còn hỗ trợ `>`, `<`, `<>` và NOT (`AdvancedFilter`)." |
| ⑤a | Tổng tiền HĐ từ ngày a đến ngày b | **Báo cáo thống kê → Bảng thống kê theo mẫu**, dòng a) | |
| ⑤b | Theo tháng / quý / năm (Thu – Chi – Lợi nhuận) | Bảng b), đổi Theo quý / Theo tháng | "Tổng chi lấy từ phiếu nhập hàng." |
| ⑤c | Theo NV và năm | Bảng c) (★ = NV dẫn đầu năm) | |
| ⑤d | Theo SP và quý (**top quý**) | Bảng d): dòng "Top Q1 … Q4", ô ★ | "Sắp theo cột TC giảm dần, ★ là sản phẩm bán chạy nhất của quý." |
| ⑤ | Tương tự theo KH và năm / quý | Bảng khách hàng | |
| ⑥ | Đọc / ghi file xls | Mỗi bảng có **Xuất Excel**; **Kho hàng → Lập phiếu nhập → Đọc từ file Excel** (tải file mẫu trước); **Sách → Nhập từ Excel** | "Ghi bằng Apache POI, đọc được cả .xls lẫn .xlsx." |
| ⑦ | Lập báo cáo → in ấn, xuất PDF | **Xem & in PDF** ở mỗi bảng thống kê; Hóa đơn → **Xuất PDF**; Phiếu nhập → **Xem & in PDF** | "PDF tạo ở backend bằng OpenPDF, nhúng font Noto Sans nên hiện đúng tiếng Việt." |
| + | **Khuyến mãi** | **Khuyến mãi → Chương trình khuyến mãi**: 4 trạng thái; chọn KM-QK2026 → tab hóa đơn đã áp dụng. Trang khách: sách Tiểu thuyết / Ngôn tình đang giảm 20% | "Giá bán = giá gốc − mức giảm có lợi nhất (giảm riêng của sách hoặc khuyến mãi đang chạy)." |
| + | **Voucher** | **Khuyến mãi → Voucher**: SALE50K đã dùng 8/200. Tab khách: **Thanh toán → Mã giảm giá → SALE50K** → tổng giảm 50.000đ | "Server kiểm tra lại mã khi đặt hàng; hủy đơn thì hoàn lượt." |
| + | **Quy trình đơn hàng** | Khách hủy đơn chờ xác nhận; admin **Xác nhận đơn → Tạo vận đơn**; tab **/carrier** (đơn vị vận chuyển giả lập) bấm *Đã lấy hàng* → *Giao thành công*; đơn MoMo qua cổng MoMo giả lập. Kịch bản chi tiết: `docs/QUY_TRINH_DON_HANG.md` mục 7 | "Đang giao / Giao thành công do đơn vị vận chuyển báo về qua webhook có chữ ký, nhân viên không tự bấm được." |
| + | Người dùng / kho | Nhân viên (vai trò), Khách hàng (hóa đơn đã mua + NV xử lý), Tồn kho & thẻ kho | |

---

## 3. Từng yêu cầu: code ở đâu, chạy thế nào

### Mô hình MVC của đồ án

```
Trình duyệt (React = VIEW)
   │  HTTP JSON, ví dụ GET /api/statistics/table/staff?fromYear=2024&toYear=2026
   ▼
Controller (BE/controller/*Controller.java)   ← nhận request, đọc tham số, trả JSON
   ▼
Service (BE/service/*Service.java)            ← nghiệp vụ: tính tiền, kiểm tra voucher, thống kê
   ▼
Repository (BE/repository/*Repository.java)   ← Spring Data JPA sinh câu SQL
   ▼
Entity (BE/entities/*.java) ↔ MySQL            ← MODEL: mỗi entity ánh xạ 1 bảng
```

- **Model**: `entities/` (Order, OrderDetail, Promotion, Voucher...) và `repository/`. DTO (`dto/`) là dữ liệu trả cho View.
- **View**: React, thư mục `FE/components/admin/...`, `FE/components/client/...`.
- **Controller**: `@RestController`, ví dụ `BE/controller/StatisticsController.java:52` (bảng thống kê theo mẫu).
- Ví dụ đường đi khi đặt hàng: `OrderController.createOrder` (`BE/controller/OrderController.java:122`) → `OrderService.createOrder` (`BE/service/OrderService.java:869`) → `orderRepository.save` → bảng `orders` + `orderdetail`.

### ① Dòng code chạy câu truy vấn

- Spring Data JPA tự sinh SQL từ tên hàm, ví dụ `orderRepository.findAll(Sort.by("createdAt").descending())` ở `BE/service/OrderService.java:248` sinh ra `select ... from orders order by created_at desc`.
- Câu viết tay (JPQL): `BE/repository/VoucherRepository.java:28`, `update Voucher v set v.usedCount = v.usedCount + 1 where v.id = :id and v.usedCount < v.usageLimit`.
- Xem SQL thật: `spring.jpa.show-sql=true` trong `application-dev.properties`, console backend in `Hibernate: select ...`.

### ② Tái sử dụng biến bộ nhớ (cache RAM 10 phút)

- `BE/cache/ListCache.java:40`, hàm `get()`:
  ```java
  public synchronized List<T> get() {
    if (data == null || isExpired()) {      // chưa có dữ liệu hoặc quá 10 phút
      List<T> loaded = loader.get();        // chạy câu truy vấn (findAll) đúng 1 lần
      data = ... unmodifiableList(loaded);  // giữ danh sách trên RAM, không cho sửa
      loadedAt = clock.instant();           // thời điểm nạp
      loadCount++;                          // đếm số lần đọc DB (hiện ở header admin)
    }
    return data;                            // các lần sau trả list có sẵn, không query
  }
  ```
- `BE/cache/DataCacheRegistry.java:53`, `register(...)`: đăng ký từng danh sách (orders, books, customers, promotions, vouchers...), thời hạn lấy từ `app.cache.ttl-minutes=10` (đề cho 5' → 10').
- `DataCacheRegistry.invalidate(...)` (dòng 69): khi thêm / sửa / xóa thì xóa cache liên quan **sau khi transaction commit**, để lần sau đọc lại DB.
- **Câu hỏi:** "Sửa thẳng trong Workbench thì web có thấy không?" → Không thấy ngay, tối đa 10 phút (hết phiên) hoặc bấm **Làm mới dữ liệu**. Đó là đánh đổi của cache theo yêu cầu đề.
- **Câu hỏi:** "Vì sao `synchronized`?" → Nhiều request cùng lúc thì chỉ 1 luồng nạp DB, các luồng khác chờ rồi dùng chung kết quả.

### ③ Main – Sub form

- FE: `FE/components/admin/order/Order.tsx`: bảng hóa đơn (main) và panel chi tiết (sub), chọn dòng thì đổi `?selected=` trên URL.
- Dữ liệu chi tiết lấy luôn từ hóa đơn đã có trên RAM (`OrderDTO.items`), không gọi thêm API.

### ④ Tìm kiếm nâng cao (>, <, >=, <=, <>, AND, OR, NOT)

- `BE/utils/AdvancedFilter.java:76` `toPredicate`: keyword AND nhóm 1 AND nhóm 2...
- `BE/utils/AdvancedFilter.java:98` `groupPredicate`: trong nhóm, `OR` → `anyMatch`, `AND` → `allMatch`. Dòng 117: `group.isNot() ? combined.negate() : combined` là **NOT**.
- `BE/utils/AdvancedFilter.java:323` `normalizeOperator`: `<>` đổi thành `!=`, `≥` thành `>=`...
- So sánh chữ không phân biệt hoa thường / dấu (`normalize`: "Hà Nội" = "ha noi").
- Lọc trên **list RAM** (`stream().filter(...)`), không query DB.
- SQL tương đương để đối chiếu:
  ```sql
  SELECT * FROM orders
  WHERE (total >= 1000000 AND total <= 2000000) AND NOT (city = 'Hồ Chí Minh' OR city = 'Hà Nội');
  ```

### ⑤ Thống kê (bảng đúng mẫu trên bảng)

- Toàn bộ code 4 tab "Tổng tiền hóa đơn theo thời gian / nhân viên / khách hàng / sản phẩm" nằm trong một file riêng: `BE/service/InvoiceStatisticsService.java`.
- Hàm dùng chung `pivotRows` ở `BE/service/InvoiceStatisticsService.java:75` (code ở mục 5.1).
- Các bảng:

| Mẫu | Hàm | Hàng | Cột | Giá trị |
|---|---|---|---|---|
| a) từ ngày a đến ngày b | `getFinanceTable(fromDate, toDate)` (`:227`) | Thu / Chi / LN | (chỉ cột tổng) | `orders.total`, `import_receipt.total_amount` |
| b) Thu – Chi – Lợi nhuận | `getFinanceTable` (`:201`) | Thu / Chi / LN | Q1..Q4 (hoặc T1..T12) | `orders.total`, `import_receipt.total_amount` |
| c) NV × năm | `getStaffTable` (`:343`) | nhân viên xác nhận | năm | `orders.total` |
| d) SP × quý (top quý) | `getProductTable` (`:378`) | sách | Q1..Q4 | `orderdetail.line_total` |
| KH × quý / năm | `getCustomerTable` (`:458`) | khách | quý / năm | `orders.total` |

- API: `GET /api/statistics/table/{finance|staff|product|customer}` (`BE/controller/StatisticsController.java:52`).
- Doanh thu chỉ tính hóa đơn **giao thành công (status = 3)**. Tổng chi chỉ tính phiếu nhập **còn hiệu lực (status = 1)**.
- Đối chiếu bằng SQL: `db/demo_queries.sql` mục 13 (ra đúng từng số như giao diện).

### ⑥ Đọc / ghi file Excel

- Ghi: `BE/service/ExcelService.java:71` `writeTable` (Apache POI, `XSSFWorkbook`, định dạng `#,##0`, dòng TC in đậm).
- Đọc: `BE/service/ExcelService.java:199` `read`. `WorkbookFactory.create` tự nhận `.xls` (HSSF) hoặc `.xlsx` (XSSF). Số giữ nguyên, ngày đổi về `yyyy-MM-dd`.
- Nghiệp vụ đọc phiếu nhập: `BE/service/ExcelImportService.java:128`. Tìm dòng tiêu đề cột, khớp sách theo id hoặc tên (không phân biệt dấu), báo lỗi kèm **số dòng trong Excel**.
- API: `GET /api/report/statistics/{type}/excel`, `POST /api/report/orders/excel` (xuất theo bộ lọc đang dùng), `POST /api/import-receipt/parse-excel`, `POST /api/book/import-excel`.

### ⑦ Lập báo cáo → in ấn, xuất PDF

- `BE/service/PdfReportService.java:154` `pivotReport`: tiêu đề, kỳ báo cáo, bảng + TC, người lập (lấy từ token đăng nhập), chỗ ký.
- `:235` `invoice` (hóa đơn có dòng khuyến mãi + voucher), và `importReceipt` (phiếu nhập).
- Font `BE/../resources/fonts/NotoSans-*.ttf` nhúng vào PDF (`BaseFont.IDENTITY_H`) nên hiện đúng dấu tiếng Việt.
- FE mở PDF ở tab mới (`FE/utils/download.ts`). In bằng nút in của trình duyệt.

### Khuyến mãi (chương trình giảm giá sách)

- Bảng `promotion` + `promotion_category` + `promotion_book`, migration `db/migrations/V6__khuyen_mai_voucher.sql`.
- `BE/service/PromotionService.java:190` `discountFor`: lấy **mức giảm có lợi nhất** giữa giảm riêng của sách và các chương trình **đang chạy** áp cho sách đó (theo ALL / thể loại / sách).
- `:176` `unitDiscount`: % thì `round(giá × % / 100)` có mức trần, cố định thì số tiền; không vượt giá sách.
- `:119` `stateOf`: Đã kết thúc / Tạm dừng / Sắp diễn ra / Đang chạy, tính theo thời điểm hiện tại.
- Áp vào: giá trang khách (`BE/service/BookService.java:150` `toStorefront`), giỏ hàng (`CartService`), tạo hóa đơn (`OrderService.createOrder` lưu `promotion_id` vào từng dòng).
- Không xóa được chương trình đã áp vào hóa đơn, chỉ tạm dừng.

### Voucher (mã giảm giá cho cả hóa đơn)

- `BE/service/VoucherService.java:235` `validate`: kiểm tra lần lượt tồn tại → tạm dừng → chưa tới ngày → hết hạn → hết lượt → chưa đủ đơn tối thiểu → khách đã dùng đủ số lần. Mỗi lỗi có thông báo riêng.
- Tính giảm: % (có mức trần) hoặc số tiền, không vượt giá trị đơn **sau khuyến mãi sản phẩm**.
- `:275` `recordUsage`: tăng lượt bằng câu UPDATE có điều kiện (`VoucherRepository.java:28` `increaseUsage`). Trả về 0 nghĩa là vừa hết lượt → ném lỗi → **rollback cả hóa đơn** (`createOrder` có `@Transactional`).
- `:292` `release`: hủy đơn (kể cả đơn MoMo quá hạn thanh toán bị hệ thống tự hủy) thì hoàn 1 lượt và xóa dòng `voucher_usage`. Trả hàng thì không hoàn.
- Trang thanh toán gọi `POST /api/voucher/apply`, server tự tính lại giá, không tin số tiền phía client gửi.

---

## 4. Câu hỏi thường gặp (trả lời ngắn)

**Hai khách cùng dùng lượt voucher cuối cùng một lúc thì sao?**
Câu `UPDATE ... SET used_count = used_count + 1 WHERE id = ? AND used_count < usage_limit` chạy nguyên tử trong MySQL. Chỉ một khách được cập nhật (trả về 1 dòng). Người còn lại nhận 0 dòng → báo "vừa hết lượt" → hóa đơn của người đó bị rollback.

**`@Transactional` để làm gì trong `createOrder`?**
Tạo hóa đơn gồm nhiều bước: lưu hóa đơn, trừ tồn kho, ghi thẻ kho, ghi lượt voucher. Nếu một bước lỗi thì tất cả quay lại như cũ, không có chuyện trừ kho rồi mà không có hóa đơn.

**Khách sửa giá trong trình duyệt để mua rẻ hơn được không?**
Không. Server lấy giá từ bảng `book`, tính khuyến mãi và kiểm tra voucher lại từ đầu. Giá client gửi lên bị bỏ qua.

**Doanh thu có bị trừ voucher không?**
Có. `orders.total` đã trừ voucher. Riêng bảng thống kê theo sản phẩm cộng `line_total` từng dòng nên **chưa trừ** voucher (voucher giảm trên cả đơn, không chia cho từng sách). Giao diện có ghi chú điều này.

**Vì sao chọn cache 10 phút?**
Đề cho phép 5 → 10 phút. Có thể đổi trong `application-dev.properties` (`CACHE_TTL_MINUTES`).

**Đăng nhập, phân quyền hoạt động thế nào?**
- Đăng nhập trả về **JWT** chứa id, role, fullname. Mật khẩu lưu dạng **bcrypt**.
- FE lưu token trong cookie. `PrivateRoute` kiểm tra role.
- Backend đọc token qua `CurrentUserResolver` để ghi nhân viên xác nhận đơn / người lập phiếu.
- Vai trò: 0 quản trị, 1 bán hàng, 2 kho, 3 khách.

**Nhân viên trên hóa đơn là ai?**
Người **xác nhận đơn** (chuyển 0 → 1), lưu ở `orders.staff_id`. Thống kê theo nhân viên dùng cột này.

**Tồn kho thay đổi khi nào?**
- COD: trừ ngay khi đặt. MoMo: trừ khi thanh toán thành công.
- Hủy / trả hàng / giao thất bại (hàng hoàn về): cộng lại. Nhập hàng: cộng. Xuất hỏng / trả NCC: trừ.
- Mỗi lần đều ghi một dòng `stock_movement` (thẻ kho).

**Ai đổi trạng thái đơn hàng?**
Mỗi bước do đúng một bên: khách (đặt, hủy khi chờ xác nhận, yêu cầu trả hàng), cổng thanh toán (MoMo báo đã trả tiền), nhân viên (xác nhận, tạo vận đơn, hủy trước khi giao, duyệt trả hàng), đơn vị vận chuyển (đang giao, giao thành công / thất bại, qua webhook có chữ ký HMAC), hệ thống (tự hủy đơn quá 15 phút chưa thanh toán). Bảng quy tắc nằm ở `BE/utils/OrderStatus.java` (`ALLOWED`); sai quy tắc thì API trả 409. Chi tiết: `docs/QUY_TRINH_DON_HANG.md` mục 8.

**Main – sub form lấy dữ liệu chi tiết thế nào mà nhanh?**
Danh sách hóa đơn trên RAM đã kèm sẵn chi tiết từng dòng, nên chọn hóa đơn khác không phải gọi server.

---

## 5. Gói 7: code lại thống kê trước mặt cô

### 5.1 Hàm bảng chéo đang dùng (`BE/service/InvoiceStatisticsService.java:75`)

```java
static <T> List<PivotRow> pivotRows(
    List<T> data,                         // 1. danh sách trên RAM (hóa đơn / dòng hàng / phiếu nhập)
    Function<T, String> rowKey,           // 2. phần tử thuộc HÀNG nào (nhân viên, sản phẩm, khách...)
    Function<T, String> rowLabel,         // 3. tên hiển thị của hàng
    Function<T, String> colKey,           // 4. phần tử thuộc CỘT nào (Q1..Q4, 2024..2026)
    ToDoubleFunction<T> value,            // 5. giá trị cộng dồn (tổng tiền, số cuốn)
    List<String> columns) {               // 6. danh sách cột cần thống kê
  Map<String, double[]> cells = new LinkedHashMap<>();   // hàng -> mảng giá trị theo cột
  Map<String, String> labels = new HashMap<>();
  for (T item : data) {                                   // duyệt list RAM, không query DB
    int col = columns.indexOf(colKey.apply(item));        // vị trí cột của phần tử
    if (col < 0) continue;                                // không thuộc kỳ đang xét -> bỏ qua
    String row = rowKey.apply(item);
    cells.computeIfAbsent(row, k -> new double[columns.size()])[col] += value.applyAsDouble(item);
    labels.putIfAbsent(row, rowLabel.apply(item));
  }
  List<PivotRow> rows = new ArrayList<>();
  cells.forEach((key, values) -> rows.add(new PivotRow(key, labels.get(key),
      Arrays.stream(values).boxed().toList(),             // giá trị từng cột
      Arrays.stream(values).sum())));                     // cột TC = tổng hàng
  rows.sort(Comparator.comparingDouble(PivotRow::total).reversed()); // TC giảm dần = TOP
  return rows;
}
```

Dùng cho bảng nhân viên × năm (`getStaffTable`, dòng 957):

```java
pivotRows(
    deliveredOrders(orderService.getCachedOrders()),          // hóa đơn giao thành công trên RAM
    o -> o.getStaffId() == null ? "" : o.getStaffId(),        // hàng = nhân viên
    o -> o.getStaffId() == null ? "(Chưa ghi nhận nhân viên)" : o.getStaffName(),
    o -> columnOf(dateOf(o.getCreatedAt()), "year"),          // cột = năm của hóa đơn
    o -> nz(o.getTotal()),                                    // giá trị = tổng tiền
    columns);                                                 // ["2024", "2025", "2026"]
```

**Dòng TC** (tổng từng cột) và **top từng cột** được tính trong `buildTable`: cộng các hàng theo từng cột; với mỗi cột chọn hàng có giá trị lớn nhất (dấu ★ trên giao diện).

### 5.2 Bài luyện: viết lại từ đầu, không dùng hàm có sẵn (khoảng 25 dòng)

Khi cô yêu cầu "code lại thống kê tổng tiền hóa đơn theo nhân viên và năm", viết vào `InvoiceStatisticsService` (hoặc một class mới) như sau. Luyện gõ tay cho thuộc.

```java
/** Thống kê tổng tiền hóa đơn theo nhân viên và năm (mẫu c) - viết lại không dùng hàm chung. */
public Map<String, Object> thongKeNhanVienTheoNam(int tuNam, int denNam) {
  Map<String, double[]> bang = new TreeMap<>();        // tên NV -> tổng tiền từng năm
  int soCot = denNam - tuNam + 1;
  for (OrderDTO o : orderService.getCachedOrders()) {  // (1) dùng lại danh sách RAM
    if (o.getStatus() == null || o.getStatus() != 3) { // (2) chỉ hóa đơn giao thành công
      continue;
    }
    int nam = o.getCreatedAt().getYear();
    if (nam < tuNam || nam > denNam) {                 // (3) ngoài khoảng năm cần xem
      continue;
    }
    String nv = o.getStaffName() == null ? "(Chưa có NV)" : o.getStaffName();
    double[] dong = bang.computeIfAbsent(nv, k -> new double[soCot]); // (4) lấy / tạo hàng
    dong[nam - tuNam] += o.getTotal();                 // (5) cộng vào ô (NV, năm)
  }
  double[] tongCot = new double[soCot];                // (6) dòng TC
  List<Map<String, Object>> hang = new ArrayList<>();
  for (Map.Entry<String, double[]> e : bang.entrySet()) {
    double tc = 0;
    for (int i = 0; i < soCot; i++) {
      tc += e.getValue()[i];                           // cột TC của hàng
      tongCot[i] += e.getValue()[i];                   // cộng dồn vào dòng TC
    }
    hang.add(Map.<String, Object>of("nhanVien", e.getKey(), "theoNam", e.getValue(), "TC", tc));
  }
  hang.sort((a, b) -> Double.compare((double) b.get("TC"), (double) a.get("TC"))); // (7) top
  return Map.<String, Object>of("tuNam", tuNam, "denNam", denNam, "hang", hang, "dongTC", tongCot);
}
```

Thêm 1 endpoint để xem kết quả trên trình duyệt:

```java
// StatisticsController
@GetMapping("/practice/staff")
public ResponseEntity<Map<String, Object>> practice(
    @RequestParam int fromYear, @RequestParam int toYear) {
  return ResponseEntity.ok(statisticsService.thongKeNhanVienTheoNam(fromYear, toYear));
}
```

Mở http://localhost:8082/api/statistics/practice/staff?fromYear=2024&toYear=2026. Số liệu phải **khớp** bảng c) trên giao diện và câu SQL 13c.

**Đổi sang bảng khác chỉ cần sửa 3 chỗ:**

| Bảng | (4) Khóa hàng | (5) Chỉ số cột | Giá trị cộng |
|---|---|---|---|
| SP × quý | `item.getTitle()` (duyệt thêm `for (OrderDetailDTO item : o.getItems())`) | `quy - 1` với `quy = (thang - 1) / 3 + 1` | `item.getLineTotal()` |
| KH × năm | `o.getAccountEmail()` | `nam - tuNam` | `o.getTotal()` |
| Thu – Chi theo quý | 2 vòng lặp: hóa đơn (status 3) và phiếu nhập (status 1) | `quy - 1` | `total` / `totalAmount`, Lợi nhuận = Thu − Chi |

### 5.3 SQL tương đương (nếu cô hỏi viết bằng SQL)

```sql
SELECT COALESCE(u.fullname, 'TC') AS nhan_vien,
       SUM(CASE WHEN YEAR(o.created_at) = 2024 THEN o.total ELSE 0 END) AS `2024`,
       SUM(CASE WHEN YEAR(o.created_at) = 2025 THEN o.total ELSE 0 END) AS `2025`,
       SUM(CASE WHEN YEAR(o.created_at) = 2026 THEN o.total ELSE 0 END) AS `2026`,
       SUM(o.total) AS TC
FROM orders o JOIN user u ON u.id = o.staff_id
WHERE o.status = 3
GROUP BY u.fullname WITH ROLLUP;   -- WITH ROLLUP thêm dòng TC
```

`SUM(CASE WHEN ... THEN giá trị ELSE 0 END)` là kỹ thuật "xoay" hàng thành cột (pivot) trong MySQL.

---

## 6. Khi cô chọn 10 dòng code bất kỳ

Cách trả lời một dòng: **(1) dòng này làm gì → (2) dữ liệu vào / ra → (3) vì sao cần**. Ví dụ:

- `if (data == null || isExpired())` → "Nếu chưa có dữ liệu hoặc đã quá 10 phút thì mới đọc DB. Đây là điều kiện để tái sử dụng bộ nhớ."
- `cells.computeIfAbsent(row, k -> new double[columns.size()])[col] += value.applyAsDouble(item);` → "Lấy hàng của nhân viên, chưa có thì tạo mảng 0, rồi cộng tiền hóa đơn vào đúng cột năm."
- `return group.isNot() ? combined.negate() : combined;` → "Nếu nhóm được đánh NOT thì đảo kết quả của cả nhóm."
- `if (voucherRepository.increaseUsage(voucher.getId()) == 0)` → "Câu UPDATE có điều kiện trả về số dòng bị sửa; 0 nghĩa là mã đã hết lượt → báo lỗi, rollback."
- `double discount = "PERCENT".equals(type) ? Math.round(amount * v / 100) : v;` → "Giảm theo % thì lấy % giá trị đơn (làm tròn đồng), giảm cố định thì lấy số tiền."
- `this.total = Math.max(0, sub - disc - orderDisc - voucher);` (`BE/entities/Order.java:190`) → "Tổng thanh toán = tiền hàng − giảm sản phẩm − giảm theo hóa đơn − giảm voucher, không âm."
- `this.lineTotal = this.subtotal - this.discountAmount;` (`BE/entities/OrderDetail.java:79`) → "Thành tiền từng dòng, lưu vào DB theo yêu cầu."
- `@Transactional` → "Mọi lệnh ghi trong hàm là một giao dịch: lỗi ở đâu thì quay lại hết."
- `cacheRegistry.invalidate(CacheNames.PROMOTIONS)` → "Có thay đổi thì xóa cache để lần sau đọc DB mới."

Các file nên đọc kỹ từng dòng: `ListCache.java` (60 dòng), `AdvancedFilter.java` (phần lọc), `InvoiceStatisticsService.java` (cả file: 4 tab thống kê), `VoucherService.java` (validate / recordUsage / release), `PromotionService.java` (discountFor), `Order.recalculateTotals`.

---

## 7. Sự cố khi demo và cách xử lý

| Hiện tượng | Xử lý |
|---|---|
| Sửa DB bằng Workbench nhưng web chưa đổi | Bấm **Làm mới dữ liệu** ở header (cache RAM 10 phút) |
| Trang trắng / không đăng nhập được | Kiểm tra backend cổng 8082 đang chạy, MySQL service `MySQL84` đang bật |
| Voucher báo "đã dùng mã này" | Mỗi khách giới hạn số lần, đổi sang mã khác hoặc khách khác |
| Đơn MoMo đứng ở "Chờ thanh toán" | Kiểm tra `MOMO_MODE` là `simulator` (mặc định): khách được chuyển sang trang Cổng MoMo (giả lập) để bấm **Xác nhận thanh toán**; hoặc mở chi tiết đơn → **Thanh toán ngay** |
| Đơn không sang "Đang giao" | Đúng quy trình: nhân viên **Tạo vận đơn**, rồi ở trang `/carrier` bấm **Đã lấy hàng** |
| PDF không mở | Trình duyệt chặn popup: cho phép popup cho `localhost:5173` |
| Đọc Excel báo lỗi dòng | Đọc thông báo "Dòng N: ..." (số dòng trong Excel); dùng **Tải file mẫu** |
