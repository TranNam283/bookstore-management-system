# Quy trình đơn hàng: ai đổi trạng thái nào

Tài liệu giải thích quy trình xử lý đơn hàng của đồ án, cách thanh toán MoMo (cổng giả lập), code nằm ở đâu và kịch bản demo.

## 1. Tóm tắt quy trình

| Bước | Ai làm | Thao tác |
|---|---|---|
| Đặt hàng | Khách | Giỏ hàng → Thanh toán → chọn COD hoặc MoMo → **Đặt hàng** |
| Thanh toán MoMo | **Cổng thanh toán** | MoMo báo kết quả về server (khi chạy local là trang Cổng MoMo giả lập) |
| Xác nhận đơn | Nhân viên | **✓ Xác nhận đơn** |
| Giao hàng | Nhân viên | **🚚 Giao hàng** → đơn "Đang giao", tự lập phiếu xuất kho |
| Kết quả giao | Nhân viên | **✓ Giao thành công**, hoặc **Giao thất bại** (chọn lý do, hàng nhập lại kho) |
| Hủy đơn | Khách (khi Chờ thanh toán / Chờ xác nhận), nhân viên (khi Chờ xác nhận / Đã xác nhận), hệ thống (đơn MoMo quá 15 phút chưa thanh toán) | Nút **Hủy đơn**, chọn lý do |
| Trả hàng | Khách gửi yêu cầu trong 7 ngày sau khi nhận, nhân viên duyệt | **Yêu cầu trả hàng** → **Duyệt trả hàng** / **Từ chối** |

Nhân viên phải làm **lần lượt từng bước**: không nhảy bước (Chờ xác nhận → Giao thành công), không quay lui, không đổi đơn đã kết thúc. Server chặn, không chỉ ẩn nút.

## 2. Sơ đồ trạng thái

```mermaid
stateDiagram-v2
    state "Chờ thanh toán (-1)" as CTT
    state "Chờ xác nhận (0)" as CXN
    state "Đã xác nhận (1)" as DXN
    state "Đang giao (2)" as DG
    state "Giao thành công (3)" as GTC
    state "Đã hủy (4)" as DH
    state "Trả hàng (5)" as TH
    state "Giao thất bại (6)" as GTB
    [*] --> CTT: Khách đặt, chọn MoMo
    [*] --> CXN: Khách đặt, chọn COD
    CTT --> CXN: Cổng thanh toán báo thành công
    CTT --> DH: Khách hủy / quá 15 phút / hết hàng lúc trả tiền
    CXN --> DXN: Nhân viên xác nhận
    CXN --> DH: Khách hủy / nhân viên hủy
    DXN --> DG: Nhân viên giao hàng
    DXN --> DH: Nhân viên hủy
    DG --> GTC: Nhân viên - giao thành công
    DG --> GTB: Nhân viên - giao thất bại
    GTC --> TH: Khách yêu cầu, nhân viên duyệt trả hàng
```

Bảng chuyển trạng thái trong code (`backend/src/main/java/com/bookstore/backend/utils/OrderStatus.java`, biến `ALLOWED`):

| Ai (`Actor`) | Từ → Đến |
|---|---|
| Khách hàng (`CUSTOMER`) | -1 → 4, 0 → 4 |
| Nhân viên (`STAFF`) | 0 → 1, 1 → 2, 2 → 3, 2 → 6, 0 → 4, 1 → 4, 3 → 5 (chỉ khi khách đã gửi yêu cầu trả hàng) |
| Cổng thanh toán (`PAYMENT`) | -1 → 0, -1 → 4 (khách trả tiền nhưng sách vừa hết hàng: tự hoàn tiền) |
| Hệ thống (`SYSTEM`) | -1 → 4 (quá 15 phút chưa thanh toán) |

- Mọi lần đổi trạng thái đều qua `OrderStatus.canChange(actor, from, to)`. Sai quy trình thì server trả **409** kèm lý do dễ hiểu (`OrderStatus.explainRejection`).
- Mỗi lần đổi ghi một dòng `order_status_history` có cột `actor`, nên lịch sử hóa đơn hiện rõ "Khách hàng / Nhân viên / Cổng thanh toán / Hệ thống".
- Đơn ở trạng thái 4, 5, 6 là **đã kết thúc**.

## 3. Việc hệ thống tự làm kèm theo

| Khi | Hệ thống tự làm |
|---|---|
| Đặt đơn COD / MoMo thanh toán thành công | Trừ tồn kho, ghi thẻ kho |
| Giao hàng (→ Đang giao) | Lập **phiếu xuất kho** bán hàng |
| Giao thành công | Ghi ngày giao (mốc tính hạn trả hàng 7 ngày); đơn COD ghi nhận tiền mặt đã thu vào bảng `payment` |
| Hủy / Giao thất bại / Trả hàng | Cộng lại tồn kho (nếu đơn đã trừ kho); đơn đã trả tiền thì **hoàn tiền** (MoMo hoàn qua MoMo) |
| Hủy | Hoàn lượt voucher; lưu người hủy và lý do (`orders.cancelled_by`, `orders.cancel_reason`) |

## 4. Thanh toán MoMo

1. Khách đặt đơn chọn MoMo → đơn **Chờ thanh toán**, giữ chỗ **15 phút**.
2. Backend tạo giao dịch MoMo (ký **HMAC-SHA256** bằng secret key, đúng chuẩn API v2 của MoMo), nhận `payUrl` và chuyển khách sang.
3. Có 2 chế độ (`momo.mode`, biến môi trường `MOMO_MODE`):
   - **`simulator`** (mặc định, dùng khi demo): trang **Cổng MoMo (giả lập)** `/payment/momo-simulator` ngay trên web, có 2 nút **Xác nhận thanh toán** / **Hủy giao dịch**. Kết quả được backend ký bằng secret key, rồi đi qua đúng hàm xử lý kết quả của MoMo thật.
   - **`sandbox`**: cổng test thật của MoMo (`test-payment.momo.vn`); cần app MoMo test và backend có địa chỉ public (ngrok) để MoMo gọi IPN.
4. Kết quả xử lý ở `OrderService.handleMomoResult`:
   - Kiểm tra chữ ký và số tiền; MoMo báo nhiều lần chỉ xử lý lần đầu.
   - **Thành công** → **Chờ xác nhận**, ghi giao dịch, trừ kho, xóa giỏ hàng.
   - **Hủy giao dịch** → vẫn **Chờ thanh toán**. Trong 15 phút khách bấm **Thanh toán ngay** (chi tiết đơn) hoặc **Hủy đơn**. Quá hạn → hệ thống tự hủy (chạy mỗi 60 giây).
   - Trả tiền khi đơn đã bị hủy, hoặc sách vừa hết hàng → tự **hoàn tiền**.

## 5. Code ở đâu

| Phần | File |
|---|---|
| Máy trạng thái (ai được chuyển gì) | `backend/.../utils/OrderStatus.java` |
| Nhân viên xử lý đơn | `service/OrderService.java` → `updateOrderStatus`, `changeStatus` (hoàn kho, hoàn tiền, phiếu xuất kho, lịch sử) |
| Khách hủy, yêu cầu trả hàng | `OrderService.cancelByCustomer`, `requestReturn` |
| Duyệt / từ chối trả hàng | `OrderService.approveReturn`, `rejectReturn` |
| Thanh toán MoMo | `OrderService.handleMomoResult`; `service/MomoService.java`; `controller/MomoController.java` |
| Tự hủy đơn quá hạn thanh toán | `OrderService.cancelExpiredPayments` (`@Scheduled`, mỗi 60 giây) |
| Admin – khối "Xử lý đơn" | `frontend/src/components/admin/order/OrderProcessPanel.tsx`, `hooks/admin/useOrderActions.tsx` |
| Khách – chi tiết / danh sách đơn | `components/client/order/orderdetail/OrderInfo.tsx`, `components/client/order/OrderHistory.tsx`, `hooks/client/useCustomerOrderActions.tsx` |
| Cổng MoMo giả lập | `pages/simulator/MomoSimulatorPage.tsx` |
| Database | `db/migrations/V8__quy_trinh_don_hang.sql`, `db/migrations/V9__bo_don_vi_van_chuyen.sql` |
| Test | `OrderService_UpdateOrderStatusTest`, `OrderService_CustomerAndDeliveryTest`, `OrderService_MomoPaymentTest`, `MomoServiceTest`, `OrderStatusTest`, `integration/OrderFlowIntegrationTest` (chạy cả vòng đời đơn) |

**API chính**

| Phương thức | Đường dẫn | Ai gọi |
|---|---|---|
| `PUT` | `/api/order/{id}?status=1` (xác nhận), `2` (giao hàng), `3` (giao thành công), `6&reason=...` (giao thất bại), `4&reason=...` (hủy) | Nhân viên |
| `POST` | `/api/order/{id}/return/approve`, `/api/order/{id}/return/reject` | Nhân viên |
| `POST` | `/api/order/user/{userId}/{orderCode}/cancel`, `/api/order/user/{userId}/{orderCode}/return` | Khách (sai chủ đơn → 403) |
| `POST` | `/api/payment/momo/qr/{orderCode}` | Khách (tạo / tạo lại giao dịch MoMo) |
| `POST` / `GET` | `/api/payment/momo/ipn`, `/api/payment/momo/redirect` | MoMo |
| `GET` / `POST` | `/api/payment/momo/simulator/{orderCode}` | Trang MoMo giả lập |

**Cấu hình** (`application-dev.properties`, đổi bằng biến môi trường nếu cần):

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `MOMO_MODE` | `simulator` | `simulator` hoặc `sandbox` |
| `PAYMENT_TIMEOUT_MINUTES` | `15` | Thời gian giữ đơn chờ thanh toán |
| `ORDER_RETURN_DAYS` | `7` | Số ngày được yêu cầu trả hàng sau khi nhận |

## 6. Kịch bản demo (khoảng 5 phút)

Mở 2 tab: **khách** (http://localhost:5173) và **admin** (http://localhost:5173/admin/orders).

1. **Khách tự hủy:** khách đặt đơn COD → *Đơn hàng* → chi tiết → **Hủy đơn hàng**, chọn lý do. Admin thấy "Đã hủy", người hủy: Khách hàng, kèm lý do; tồn kho cộng lại.
2. **MoMo:**
   - Khách đặt đơn MoMo → trang Cổng MoMo (giả lập) → **Hủy giao dịch** → đơn vẫn "Chờ thanh toán", có đồng hồ đếm ngược.
   - Bấm **Thanh toán ngay** → **Xác nhận thanh toán** → "Đặt hàng thành công", đơn sang "Chờ xác nhận".
3. **Nhân viên xử lý:** chọn đơn → **✓ Xác nhận đơn** → **🚚 Giao hàng** (phiếu xuất kho tự lập) → **✓ Giao thành công**. Lịch sử đơn ghi đủ từng bước, ai làm, lúc nào.
4. **Trả hàng:** khách → **Yêu cầu trả hàng** → admin thấy nhãn **↩ YC trả** → **Duyệt trả hàng** → đơn "Trả hàng", tồn kho cộng lại.
5. **Giao thất bại** (tùy chọn): một đơn khác đang giao → **Giao thất bại** (chọn lý do) → hàng nhập lại kho.

## 7. Câu hỏi vấn đáp thường gặp

**Vì sao không cho chọn trạng thái tùy ý như trước?**
Chọn tùy ý dễ sai: nhảy thẳng sang "Giao thành công" khi chưa giao, hoặc quay lui làm sai tồn kho, doanh thu. Giờ mỗi trạng thái chỉ có nút của bước kế tiếp, và server kiểm tra lại theo bảng `ALLOWED`.

**MoMo gọi về hai lần thì có trừ kho hai lần không?**
Không. Lần đầu đơn đã rời "Chờ thanh toán"; lần sau thấy đơn không còn chờ thanh toán nên bỏ qua.

**Làm sao biết kết quả thanh toán đúng là của MoMo?**
Hai bên dùng chung secret key. MoMo ký nội dung bằng HMAC-SHA256, server ký lại rồi so sánh. Sửa bất kỳ trường nào (số tiền, kết quả) thì chữ ký không khớp → bỏ qua.

**Khách trả tiền MoMo khi đơn đã quá 15 phút và bị hủy?**
Hệ thống tự hoàn tiền MoMo, ghi dòng hoàn tiền vào `payment`, trang kết quả báo "đã hoàn tiền".

**Đơn MoMo chờ thanh toán có giữ hàng trong kho không?**
Không trừ kho khi chưa trả tiền. Thanh toán thành công mới trừ; nếu đúng lúc đó sách hết hàng thì hoàn tiền và hủy đơn.

**Phiếu xuất kho bán hàng lập lúc nào?**
Lúc nhân viên bấm **Giao hàng**: lúc đó hàng mới rời kho.

**Sau khi xác nhận, khách muốn hủy thì sao?**
Khách không tự hủy được (giao diện báo liên hệ cửa hàng). Nhân viên hủy được tới trước khi giao hàng; đang giao thì chỉ còn "Giao thất bại", giao xong thì khách yêu cầu trả hàng.

## 8. Database

- **V8** – `orders` thêm `cancel_reason`, `cancelled_by`, `delivered_at`, `return_status` (REQUESTED / APPROVED / REJECTED), `return_reason`, `return_requested_at`; `order_status_history` thêm `actor`; thêm trạng thái 6 "Giao thất bại".
- **V9** – bỏ đơn vị vận chuyển: xóa bảng `shipment`, `shipment_event`; các bước lịch sử trước đây ghi do đơn vị vận chuyển chuyển thành nhân viên; mã giao dịch tiền mặt COD là mã hóa đơn.
- Cuối mỗi file có câu SQL đối chiếu, kết quả phải rỗng / bằng 0.
