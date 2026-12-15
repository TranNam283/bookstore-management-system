# Quy trình đơn hàng: ai đổi trạng thái nào

Tài liệu giải thích quy trình xử lý đơn hàng của đồ án (giống các sàn bán hàng thực tế), cách thanh toán MoMo và đơn vị vận chuyển (bên thứ 3) báo trạng thái về hệ thống, code nằm ở đâu và kịch bản demo.

## 1. Ngoài thực tế người ta làm thế nào

Ở các trang bán hàng thật (Shopee, Tiki, Fahasa…), **mỗi trạng thái do đúng một bên báo**, cửa hàng không tự bấm thay bên khác:

| Bước | Ai làm | Cách làm ở web thật |
|---|---|---|
| Đặt hàng | Khách | Điền thông tin, chọn COD hoặc thanh toán online |
| Thanh toán online | **Cổng thanh toán** (MoMo, VNPay…) | Khách trả tiền trên app MoMo, MoMo gọi về server cửa hàng (IPN) báo kết quả. Khách không tự bấm "đã thanh toán", nhân viên cũng không |
| Xác nhận đơn | Cửa hàng | Kiểm tra hàng, đóng gói |
| Bàn giao vận chuyển | Cửa hàng | Tạo vận đơn trên hệ thống đơn vị vận chuyển (GHN, GHTK, Viettel Post…), nhận **mã vận đơn**, in phiếu dán lên gói hàng |
| Đang giao / Giao thành công / Giao thất bại | **Đơn vị vận chuyển** | Shipper quét mã khi lấy hàng, khi giao xong; hệ thống của họ gọi **webhook** về server cửa hàng. Cửa hàng không tự bấm "đã giao" |
| Hủy đơn | Khách (khi cửa hàng chưa xác nhận) hoặc cửa hàng (khi chưa bàn giao vận chuyển) | Sau khi đã bàn giao vận chuyển thì không hủy được nữa |
| Trả hàng | Khách gửi yêu cầu trong N ngày sau khi nhận, cửa hàng duyệt | Duyệt thì nhận lại hàng và hoàn tiền |

Đồ án làm đúng như vậy. Vì nhóm không làm shipper và không có tài khoản MoMo thật, có thêm **2 trang giả lập bên thứ 3** (mục 4 và 5). Hai trang này gọi vào hệ thống **đúng như bên thứ 3 thật**: có chữ ký, đi qua cùng một hàm xử lý.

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
    DXN --> DG: ĐVVC lấy hàng (webhook)
    DXN --> DH: Nhân viên hủy (trước khi ĐVVC lấy hàng)
    DG --> GTC: ĐVVC giao thành công (webhook)
    DG --> GTB: ĐVVC giao thất bại, hoàn hàng (webhook)
    GTC --> TH: Khách yêu cầu, nhân viên duyệt trả hàng
```

Bảng chuyển trạng thái trong code (`backend/src/main/java/com/bookstore/backend/utils/OrderStatus.java`, biến `ALLOWED`):

| Ai (`Actor`) | Từ → Đến | Thao tác |
|---|---|---|
| Khách hàng (`CUSTOMER`) | -1 → 4, 0 → 4 | Nút **Hủy đơn hàng** ở trang chi tiết đơn / danh sách đơn |
| Nhân viên (`STAFF`) | 0 → 1 | **Xác nhận đơn** |
| | 0 → 4, 1 → 4 | **Hủy đơn** (chọn lý do) |
| | 3 → 5 | **Duyệt trả hàng** (chỉ khi khách đã gửi yêu cầu) |
| Đơn vị vận chuyển (`CARRIER`) | 1 → 2, 2 → 3, 2 → 6 | Webhook `POST /api/shipping/webhook` |
| Cổng thanh toán (`PAYMENT`) | -1 → 0, -1 → 4 | IPN / redirect của MoMo (-1 → 4 khi khách trả tiền nhưng sách vừa hết hàng: tự hoàn tiền) |
| Hệ thống (`SYSTEM`) | -1 → 4 | Tự hủy đơn quá 15 phút chưa thanh toán |

Mọi lần đổi trạng thái đều qua `OrderStatus.canChange(actor, from, to)`. Sai quy trình thì server trả **409** kèm lý do dễ hiểu (`OrderStatus.explainRejection`), ví dụ nhân viên gọi API chuyển "Đang giao" sẽ nhận: *Trạng thái "Đang giao" do đơn vị vận chuyển cập nhật khi lấy hàng / giao hàng…*. Mỗi lần đổi ghi một dòng `order_status_history` có cột `actor` (ai làm), nên lịch sử hóa đơn hiện rõ "Khách hàng / Nhân viên / Đơn vị vận chuyển / Cổng thanh toán / Hệ thống".

Đơn ở trạng thái 4, 5, 6 là **đã kết thúc**, không đổi được nữa.

## 3. Hủy đơn và trả hàng

**Hủy đơn**

| Ai | Được hủy khi | Ghi chú |
|---|---|---|
| Khách | Chờ thanh toán, Chờ xác nhận | Đơn đã xác nhận thì giao diện báo "liên hệ cửa hàng" |
| Nhân viên | Chờ xác nhận, Đã xác nhận | Nếu đã tạo vận đơn mà ĐVVC chưa lấy hàng thì vận đơn bị hủy theo |
| Hệ thống | Chờ thanh toán quá 15 phút | Chạy mỗi 60 giây (`OrderService.cancelExpiredPayments`) |

Khi hủy, hệ thống tự làm hết:
- cộng lại tồn kho nếu đơn đã trừ kho (ghi thẻ kho);
- hoàn lượt voucher;
- **hoàn tiền MoMo** nếu đơn đã thanh toán;
- lưu người hủy và lý do (`orders.cancelled_by`, `orders.cancel_reason`). Lý do hiện cho cả khách và nhân viên xem.

**Trả hàng**
1. Đơn "Giao thành công": khách bấm **Yêu cầu trả hàng** trong **7 ngày** kể từ ngày giao, chọn lý do. Mỗi đơn chỉ gửi một lần.
2. Trang Hóa đơn của admin hiện nhãn **↩ YC trả**. Nhân viên chọn:
   - **Duyệt trả hàng**: đơn sang "Trả hàng", sách cộng lại kho, hoàn tiền (MoMo hoàn qua MoMo; COD ghi một dòng hoàn tiền trong bảng `payment`).
   - **Từ chối**: phải kèm lý do; đơn giữ "Giao thành công".

## 4. Thanh toán MoMo

**Vì sao trước đây đơn đứng mãi ở "Chờ thanh toán"?** Mã QR trên web là mã giả, không quét được. Không ai báo kết quả về server, nên không có gì chuyển đơn sang bước tiếp theo.

**Bây giờ:**
1. Khách đặt đơn chọn MoMo → đơn **Chờ thanh toán**, giữ chỗ **15 phút**.
2. Backend tạo giao dịch MoMo (ký **HMAC-SHA256** bằng secret key, đúng chuẩn API v2 của MoMo) và nhận `payUrl`. Khách được chuyển sang trang thanh toán.
3. Có 2 chế độ (`momo.mode`, biến môi trường `MOMO_MODE`):
   - **`simulator`** (mặc định, dùng khi demo): `payUrl` là trang **Cổng MoMo (giả lập)** `/payment/momo-simulator` ngay trên web, giao diện giống trang MoMo, có đếm ngược và 2 nút **Xác nhận thanh toán** / **Hủy giao dịch**. Trang này nhờ backend **ký kết quả bằng secret key**, rồi đi qua đúng hàm xử lý kết quả của MoMo thật.
   - **`sandbox`**: gọi cổng test thật của MoMo (`test-payment.momo.vn`). Cần app MoMo bản test để quét mã, và backend phải có địa chỉ public (ví dụ ngrok) để MoMo gọi IPN về.
4. Kết quả xử lý ở `OrderService.handleMomoResult`. Hàm này dùng chung cho IPN, redirect và trang giả lập:
   - Kiểm tra **chữ ký** (sai → bỏ qua) và **số tiền** (khác tổng đơn → bỏ qua).
   - MoMo báo nhiều lần cho cùng một đơn → chỉ xử lý lần đầu.
   - **Thành công** → đơn sang **Chờ xác nhận**. Hệ thống ghi giao dịch vào bảng `payment`, trừ kho, xóa giỏ hàng.
   - **Thất bại / khách hủy giao dịch** → đơn vẫn **Chờ thanh toán**. Trong 15 phút khách bấm **Thanh toán ngay** để trả lại, hoặc **Hủy đơn**. Trang chi tiết đơn có đồng hồ đếm ngược.
   - **Trả tiền khi đơn đã bị hủy** (quá hạn) hoặc **sách vừa hết hàng** → tự **hoàn tiền**; trang kết quả báo cho khách.

## 5. Đơn vị vận chuyển (bên thứ 3)

1. Đơn **Đã xác nhận** → nhân viên bấm **🚚 Tạo vận đơn (bàn giao ĐVVC)** (`POST /api/shipping/orders/{orderId}`).
   - Hệ thống tạo bản ghi `shipment` với mã vận đơn dạng `VC261215xxxxxx`, trạng thái *Chờ lấy hàng*.
   - Tiền thu hộ (COD) = tổng đơn, hoặc 0 nếu đã thanh toán MoMo.
   - Đơn **vẫn "Đã xác nhận"**: shipper chưa đến lấy.
2. Đơn vị vận chuyển báo trạng thái qua **webhook** `POST /api/shipping/webhook`:
   - Nội dung gồm mã vận đơn, trạng thái, thời gian, vị trí, ghi chú, kèm **chữ ký HMAC-SHA256** (khóa bí mật chung `app.shipping.webhook-secret`).
   - Chữ ký sai → **400**, không xử lý. Báo trùng → bỏ qua. Nhảy cóc (chưa lấy hàng đã báo giao xong) → **409**.

   | Trạng thái vận đơn ĐVVC báo | Hóa đơn |
   |---|---|
   | `PICKED_UP` – đã lấy hàng | → **Đang giao**; **tự lập phiếu xuất kho** bán hàng |
   | `DELIVERING` – đang vận chuyển | chỉ thêm một mốc hành trình |
   | `DELIVERED` – giao thành công | → **Giao thành công**; ghi ngày giao, ghi tiền COD đã thu vào bảng `payment` |
   | `FAILED` – giao thất bại | → **Giao thất bại**; hàng hoàn về kho (cộng tồn kho), đơn MoMo được hoàn tiền |
3. Trang **Đơn vị vận chuyển – Cổng đối tác (giả lập)**: http://localhost:5173/carrier
   - Trang đóng vai hệ thống của ĐVVC, có các tab *Chờ lấy hàng / Đang vận chuyển / Đã giao / Giao thất bại*.
   - Mỗi nút bấm (*Đã lấy hàng*, *Đang vận chuyển*, *Giao thành công*, *Giao thất bại*) là ĐVVC **gửi webhook có chữ ký** về cửa hàng (`CarrierSimulatorService`), đi đúng đường webhook thật.
   - Tắt trang này bằng `SHIPPING_SIMULATOR_ENABLED=false`.
4. Khách thấy mục **Thông tin vận chuyển** (mã vận đơn, hành trình) trong chi tiết đơn. Admin thấy khối **Vận đơn** trong panel chi tiết hóa đơn.

## 6. Code ở đâu

| Phần | File |
|---|---|
| Máy trạng thái (ai được chuyển gì) | `backend/.../utils/OrderStatus.java` |
| Xác nhận / hủy (nhân viên) | `service/OrderService.java` → `updateOrderStatus`, `changeStatus` |
| Khách hủy, yêu cầu trả hàng | `OrderService.cancelByCustomer`, `requestReturn` |
| Duyệt / từ chối trả hàng | `OrderService.approveReturn`, `rejectReturn` |
| ĐVVC báo trạng thái | `ShippingService.handleWebhook` → `OrderService.applyCarrierStatus` |
| Kết quả thanh toán MoMo | `OrderService.handleMomoResult`; tạo giao dịch, chữ ký, hoàn tiền: `service/MomoService.java` |
| Tự hủy đơn quá hạn thanh toán | `OrderService.cancelExpiredPayments` (`@Scheduled`, mỗi 60 giây) |
| Chữ ký HMAC-SHA256 | `utils/HmacUtils.java` |
| API | `controller/OrderController.java`, `ShippingController.java`, `MomoController.java`, `CarrierSimulatorController.java` |
| Database | `db/migrations/V8__quy_trinh_don_hang.sql`: bảng `shipment`, `shipment_event`; cột mới của `orders` và `order_status_history` |
| Admin – khối "Xử lý đơn" | `frontend/src/components/admin/order/OrderProcessPanel.tsx`, `hooks/admin/useOrderActions.tsx` |
| Khách – chi tiết / danh sách đơn | `components/client/order/orderdetail/OrderInfo.tsx`, `components/client/order/OrderHistory.tsx`, `hooks/client/useCustomerOrderActions.tsx` |
| Trang giả lập bên thứ 3 | `pages/simulator/MomoSimulatorPage.tsx`, `pages/simulator/CarrierSimulatorPage.tsx` |
| Test | `OrderService_UpdateOrderStatusTest`, `OrderService_CustomerAndCarrierTest`, `OrderService_MomoPaymentTest`, `ShippingServiceTest`, `MomoServiceTest`, `OrderStatusTest`, `integration/OrderFlowIntegrationTest` (chạy cả vòng đời đơn trên database H2) |

**API chính**

| Phương thức | Đường dẫn | Ai gọi |
|---|---|---|
| `PUT` | `/api/order/{id}?status=1` hoặc `?status=4&reason=...` | Nhân viên (xác nhận / hủy) |
| `POST` | `/api/order/{id}/return/approve`, `/api/order/{id}/return/reject` | Nhân viên |
| `POST` | `/api/order/user/{userId}/{orderCode}/cancel`, `/api/order/user/{userId}/{orderCode}/return` | Khách (kiểm tra token đúng chủ đơn, sai → 403) |
| `POST` | `/api/shipping/orders/{orderId}` | Nhân viên tạo vận đơn |
| `POST` | `/api/shipping/webhook` | Đơn vị vận chuyển |
| `POST` | `/api/payment/momo/qr/{orderCode}` | Khách (tạo / tạo lại giao dịch MoMo) |
| `POST` | `/api/payment/momo/ipn`, `GET /api/payment/momo/redirect` | MoMo |
| `GET` / `POST` | `/api/payment/momo/simulator/{orderCode}` | Trang MoMo giả lập |
| `GET` / `POST` | `/api/carrier-sim/shipments`, `/api/carrier-sim/shipments/{trackingCode}/events` | Trang ĐVVC giả lập |

**Cấu hình** (`application-dev.properties`, đặt qua biến môi trường nếu cần đổi):

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `MOMO_MODE` | `simulator` | `simulator` hoặc `sandbox` |
| `PAYMENT_TIMEOUT_MINUTES` | `15` | Thời gian giữ đơn chờ thanh toán |
| `ORDER_RETURN_DAYS` | `7` | Số ngày được yêu cầu trả hàng sau khi nhận |
| `SHIPPING_WEBHOOK_SECRET` | `bookstore-shipping-webhook-secret` | Khóa ký webhook với ĐVVC |
| `SHIPPING_SIMULATOR_ENABLED` | `true` | Bật trang ĐVVC giả lập |

## 7. Kịch bản demo (khoảng 5 phút)

Mở 3 tab: **khách** (http://localhost:5173), **admin** (http://localhost:5173/admin/orders), **ĐVVC** (http://localhost:5173/carrier).

1. **Khách tự hủy:** khách đặt đơn COD → vào *Đơn hàng* → chi tiết → **Hủy đơn hàng** → chọn lý do. Admin thấy đơn "Đã hủy", người hủy: Khách hàng, kèm lý do; tồn kho cộng lại.
2. **MoMo:**
   - Khách đặt đơn chọn MoMo → trang *Cổng MoMo (giả lập)* → **Hủy giao dịch** → đơn vẫn "Chờ thanh toán", có đồng hồ đếm ngược.
   - Bấm **Thanh toán ngay** → **Xác nhận thanh toán** → trang "Đặt hàng thành công", đơn sang "Chờ xác nhận".
   - Lịch sử đơn ghi "Cổng thanh toán".
3. **Cửa hàng xử lý:**
   - Admin chọn đơn → **✓ Xác nhận đơn** → **🚚 Tạo vận đơn**. Đơn vẫn "Đã xác nhận", có mã vận đơn.
   - Chỉ ra: **không có nút chuyển "Đang giao" / "Giao thành công"**.
4. **ĐVVC báo trạng thái:**
   - Tab ĐVVC → **Đã lấy hàng** → admin: đơn "Đang giao", phiếu xuất kho tự lập.
   - Tab *Đang vận chuyển* → **Giao thành công** → đơn "Giao thành công"; lịch sử ghi "Đơn vị vận chuyển".
5. **Trả hàng:** khách → **Yêu cầu trả hàng** → admin thấy nhãn **↩ YC trả** → **Duyệt trả hàng** → đơn "Trả hàng", tồn kho cộng lại.
6. **Giao thất bại** (tùy chọn): làm bước 3–4 với đơn khác, bấm **Giao thất bại** (chọn lý do) → đơn "Giao thất bại", hàng hoàn kho.

## 8. Câu hỏi vấn đáp thường gặp

**Vì sao admin không có nút "Đang giao", "Giao thành công"?**
Hai trạng thái này là sự thật do đơn vị vận chuyển nắm (shipper đã lấy hàng chưa, đã giao chưa). Cho nhân viên tự bấm thì có thể bấm sai hoặc gian lận. Ví dụ báo "đã giao" để tính doanh thu trong khi khách chưa nhận. Hệ thống chỉ nhận hai trạng thái này từ webhook của ĐVVC; API cũng chặn (409), không chỉ ẩn nút.

**Làm sao biết webhook đúng là của ĐVVC, không phải ai đó giả mạo?**
Hai bên dùng chung một khóa bí mật. ĐVVC ký nội dung bằng HMAC-SHA256, server ký lại rồi so sánh. Sửa bất kỳ trường nào (ví dụ đổi trạng thái) thì chữ ký không khớp → 400. MoMo làm y như vậy.

**MoMo gọi IPN hai lần thì có trừ kho hai lần không?**
Không. Lần đầu đơn đã chuyển khỏi "Chờ thanh toán"; lần sau thấy đơn không còn chờ thanh toán nên bỏ qua.

**Khách trả tiền MoMo lúc đơn đã quá 15 phút và bị hủy thì sao?**
Hệ thống tự gọi hoàn tiền MoMo, ghi dòng hoàn tiền vào `payment`, trang kết quả báo "đã hoàn tiền".

**Đơn MoMo chờ thanh toán có giữ hàng trong kho không?**
Không trừ kho khi chưa trả tiền. Lúc thanh toán thành công mới trừ; nếu đúng lúc đó sách hết hàng thì hoàn tiền và hủy đơn.

**Sau khi xác nhận, khách muốn hủy thì sao?**
Khách không tự hủy được (giao diện báo liên hệ cửa hàng). Nhân viên vẫn hủy được cho tới khi ĐVVC lấy hàng; vận đơn chưa lấy sẽ bị hủy theo. Sau khi ĐVVC đã lấy hàng thì chỉ còn đường trả hàng sau khi nhận.

**Phiếu xuất kho bán hàng lập lúc nào?**
Lúc ĐVVC báo **đã lấy hàng**: lúc đó hàng mới thật sự rời kho.

## 9. Database (migration V8)

- `shipment`: 1 vận đơn / 1 hóa đơn. Gồm mã vận đơn (duy nhất), đơn vị vận chuyển, trạng thái, tiền thu hộ, nhân viên bàn giao, thời điểm tạo / lấy hàng / giao.
- `shipment_event`: hành trình vận đơn, mỗi lần ĐVVC báo là một dòng.
- `orders` thêm: `cancel_reason`, `cancelled_by`, `delivered_at`, `return_status` (REQUESTED / APPROVED / REJECTED), `return_reason`, `return_requested_at`.
- `order_status_history` thêm `actor` (CUSTOMER / STAFF / CARRIER / PAYMENT / SYSTEM).
- Dữ liệu cũ được bổ sung cho khớp quy trình mới:
  - đơn đã giao có vận đơn và hành trình;
  - bước "Đang giao" / "Giao thành công" trong lịch sử ghi là do ĐVVC;
  - đơn COD đã giao có dòng tiền thu hộ;
  - đơn trả hàng có lý do và trạng thái duyệt.

  Cuối file có các câu SQL đối chiếu, kết quả phải rỗng.
