-- =====================================================================
-- V8: Quy trình đơn hàng giống sàn TMĐT thực tế
--   - Ai được chuyển trạng thái nào:
--       Khách hàng   : đặt hàng; tự hủy khi "Chờ thanh toán" / "Chờ xác nhận"; yêu cầu trả hàng
--       Cổng MoMo    : "Chờ thanh toán" -> "Chờ xác nhận" khi thanh toán thành công
--       Nhân viên    : xác nhận đơn, tạo vận đơn (bàn giao ĐVVC), hủy khi chưa giao, duyệt trả hàng
--       ĐVVC (bên 3) : báo "Đang giao" / "Giao thành công" / "Giao thất bại" qua webhook
--       Hệ thống     : tự hủy đơn MoMo quá hạn thanh toán
--   - Trạng thái mới: 6 = Giao thất bại (hàng hoàn về kho)
--   - orders: + cancel_reason, cancelled_by, delivered_at, return_status, return_reason,
--             return_requested_at
--   - order_status_history: + actor (ai chuyển trạng thái)
--   - Bảng mới: shipment (vận đơn), shipment_event (hành trình vận đơn)
--   - Dữ liệu cũ được điền lại cho khớp quy trình mới: vận đơn cho đơn đã giao, người thực hiện
--     trong lịch sử, lý do hủy, yêu cầu trả hàng, tiền COD đã thu hộ
-- Chạy sau V7 (chạy 1 lần):
--   mysql -u root -p bookstore_dev -e "source db/migrations/V8__quy_trinh_don_hang.sql"
-- =====================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------- 1. Cấu trúc

ALTER TABLE `orders`
  MODIFY COLUMN `status` INT NOT NULL
    COMMENT '-1 chờ thanh toán, 0 chờ xác nhận, 1 đã xác nhận, 2 đang giao, 3 giao thành công, 4 đã hủy, 5 trả hàng, 6 giao thất bại',
  ADD COLUMN `cancel_reason` VARCHAR(255) NULL COMMENT 'Lý do hủy đơn' AFTER `voucher_discount`,
  ADD COLUMN `cancelled_by` VARCHAR(20) NULL
    COMMENT 'Ai hủy: CUSTOMER / STAFF / PAYMENT / SYSTEM' AFTER `cancel_reason`,
  ADD COLUMN `delivered_at` DATETIME(6) NULL
    COMMENT 'Thời điểm giao thành công (mốc tính hạn trả hàng)' AFTER `cancelled_by`,
  ADD COLUMN `return_status` VARCHAR(20) NULL
    COMMENT 'Yêu cầu trả hàng: REQUESTED / APPROVED / REJECTED' AFTER `delivered_at`,
  ADD COLUMN `return_reason` VARCHAR(255) NULL COMMENT 'Lý do trả hàng' AFTER `return_status`,
  ADD COLUMN `return_requested_at` DATETIME(6) NULL
    COMMENT 'Thời điểm khách yêu cầu trả hàng' AFTER `return_reason`;

ALTER TABLE `order_status_history`
  ADD COLUMN `actor` VARCHAR(20) NULL
    COMMENT 'Người thực hiện: CUSTOMER / STAFF / CARRIER / PAYMENT / SYSTEM' AFTER `staff_id`;

CREATE TABLE `shipment` (
  `id` VARCHAR(255) NOT NULL,
  `order_id` VARCHAR(255) NOT NULL COMMENT 'Hóa đơn được giao (1 hóa đơn - 1 vận đơn)',
  `carrier` VARCHAR(60) NOT NULL COMMENT 'Đơn vị vận chuyển',
  `tracking_code` VARCHAR(30) NOT NULL COMMENT 'Mã vận đơn do ĐVVC cấp',
  `status` VARCHAR(20) NOT NULL
    COMMENT 'READY_TO_PICK / PICKED_UP / DELIVERING / DELIVERED / FAILED / CANCELLED',
  `cod_amount` DOUBLE NOT NULL DEFAULT 0 COMMENT 'Tiền ĐVVC thu hộ khi giao (đơn COD)',
  `created_by` VARCHAR(255) NULL COMMENT 'Nhân viên tạo vận đơn (bàn giao hàng)',
  `created_at` DATETIME(6) NOT NULL,
  `picked_up_at` DATETIME(6) NULL COMMENT 'ĐVVC lấy hàng',
  `delivered_at` DATETIME(6) NULL COMMENT 'ĐVVC giao thành công',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_shipment_order` (`order_id`),
  UNIQUE KEY `uk_shipment_tracking` (`tracking_code`),
  KEY `idx_shipment_status` (`status`, `created_at`),
  KEY `fk_shipment_created_by` (`created_by`),
  CONSTRAINT `fk_shipment_order` FOREIGN KEY (`order_id`) REFERENCES `orders` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_shipment_created_by` FOREIGN KEY (`created_by`) REFERENCES `user` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Vận đơn giao cho đơn vị vận chuyển (bên thứ 3)';

CREATE TABLE `shipment_event` (
  `id` VARCHAR(255) NOT NULL,
  `shipment_id` VARCHAR(255) NOT NULL,
  `status` VARCHAR(20) NOT NULL,
  `description` VARCHAR(255) NULL,
  `location` VARCHAR(100) NULL,
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_shipment_event_shipment` (`shipment_id`, `created_at`),
  CONSTRAINT `fk_shipment_event_shipment` FOREIGN KEY (`shipment_id`) REFERENCES `shipment` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Hành trình vận đơn do ĐVVC báo về (webhook)';

-- ---------------------------------------------------------------- 2. Điền lại dữ liệu cũ

SET @carrier = 'Đơn vị vận chuyển (giả lập)';

-- 2.1 Vận đơn cho các đơn đã bàn giao vận chuyển (Đang giao / Giao thành công / Trả hàng).
--     Tạo vận đơn: giữa lúc xác nhận và lúc ĐVVC lấy hàng; người tạo = nhân viên đã bàn giao.
INSERT INTO `shipment` (`id`, `order_id`, `carrier`, `tracking_code`, `status`, `cod_amount`,
                        `created_by`, `created_at`, `picked_up_at`, `delivered_at`)
SELECT UUID(), x.order_id, @carrier,
       CONCAT('VC', DATE_FORMAT(x.created_at, '%y%m%d'), 100000 + (x.rn * 7919) % 900000),
       IF(x.order_status = 2, 'PICKED_UP', 'DELIVERED'),
       IF(x.paymethod = 'cod', x.total, 0),
       x.staff_id, x.created_at, x.picked_up_at, x.delivered_at
FROM (
  SELECT o.id AS order_id, o.status AS order_status, o.paymethod, o.total,
         h2.staff_id,
         TIMESTAMPADD(SECOND,
                      TIMESTAMPDIFF(SECOND, COALESCE(o.confirmed_at, h2.created_at), h2.created_at) DIV 2,
                      COALESCE(o.confirmed_at, h2.created_at)) AS created_at,
         h2.created_at AS picked_up_at,
         h3.created_at AS delivered_at,
         ROW_NUMBER() OVER (ORDER BY h2.created_at, o.id) AS rn
  FROM `orders` o
  JOIN `order_status_history` h2 ON h2.order_id = o.id AND h2.to_status = 2
  LEFT JOIN `order_status_history` h3 ON h3.order_id = o.id AND h3.to_status = 3
  WHERE o.status IN (2, 3, 5)
    AND NOT EXISTS (SELECT 1 FROM `shipment` s WHERE s.order_id = o.id)
) x;

-- 2.2 Hành trình vận đơn: tạo vận đơn -> ĐVVC lấy hàng -> giao thành công
INSERT INTO `shipment_event` (`id`, `shipment_id`, `status`, `description`, `location`, `created_at`)
SELECT UUID(), s.id, 'READY_TO_PICK',
       'Cửa hàng đã tạo vận đơn, chờ đơn vị vận chuyển đến lấy hàng', 'Kho cửa hàng', s.created_at
FROM `shipment` s
UNION ALL
SELECT UUID(), s.id, 'PICKED_UP', 'Đơn vị vận chuyển đã lấy hàng', 'Kho cửa hàng', s.picked_up_at
FROM `shipment` s WHERE s.picked_up_at IS NOT NULL
UNION ALL
SELECT UUID(), s.id, 'DELIVERED', 'Giao hàng thành công',
       LEFT(CONCAT(o.ward, ', ', o.city), 100), s.delivered_at
FROM `shipment` s JOIN `orders` o ON o.id = s.order_id
WHERE s.delivered_at IS NOT NULL;

-- 2.3 Lịch sử: thêm dòng "Tạo vận đơn" của nhân viên; "Đang giao" / "Giao thành công" do ĐVVC báo
INSERT INTO `order_status_history` (`id`, `order_id`, `from_status`, `to_status`, `staff_id`,
                                    `actor`, `note`, `created_at`)
SELECT UUID(), s.order_id, 1, 1, s.created_by, 'STAFF',
       CONCAT('Tạo vận đơn ', s.tracking_code, ' - bàn giao cho ', s.carrier), s.created_at
FROM `shipment` s;

UPDATE `order_status_history` h
JOIN `shipment` s ON s.order_id = h.order_id
SET h.actor = 'CARRIER', h.staff_id = NULL,
    h.note = CONCAT('Đơn vị vận chuyển đã lấy hàng (vận đơn ', s.tracking_code, ')')
WHERE h.to_status = 2;

UPDATE `order_status_history` h
JOIN `shipment` s ON s.order_id = h.order_id
SET h.actor = 'CARRIER', h.staff_id = NULL,
    h.note = CONCAT('Giao hàng thành công',
                    IF(s.cod_amount > 0,
                       CONCAT(' - đã thu hộ COD ', REPLACE(FORMAT(s.cod_amount, 0), ',', '.'), 'đ'), ''),
                    ' (vận đơn ', s.tracking_code, ')')
WHERE h.to_status = 3;

UPDATE `orders` o
JOIN `shipment` s ON s.order_id = o.id
SET o.delivered_at = s.delivered_at
WHERE o.status IN (3, 5) AND o.delivered_at IS NULL;

-- 2.4 Đơn COD giao thành công: ĐVVC đã thu hộ -> ghi nhận thanh toán (mã giao dịch = mã vận đơn)
INSERT INTO `payment` (`id`, `amount`, `created_at`, `paymethod`, `status`, `transaction_id`, `order_id`)
SELECT UUID(), o.total, s.delivered_at, 'cod', 1, s.tracking_code, o.id
FROM `orders` o JOIN `shipment` s ON s.order_id = o.id
WHERE o.paymethod = 'cod' AND o.status IN (3, 5) AND s.delivered_at IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `payment` p WHERE p.order_id = o.id AND p.status = 1);

-- 2.5 Trả hàng: khách yêu cầu (1 ngày sau khi nhận) -> nhân viên duyệt -> hoàn kho, hoàn tiền
UPDATE `orders` o
SET o.return_status = 'APPROVED',
    o.return_reason = ELT(1 + CRC32(o.id) % 3,
                          'Sách bị lỗi in, thiếu trang',
                          'Giao sai sách so với đơn đặt',
                          'Sách bị móp, rách bìa khi vận chuyển'),
    o.return_requested_at = o.delivered_at + INTERVAL 1 DAY
WHERE o.status = 5 AND o.return_status IS NULL AND o.delivered_at IS NOT NULL;

INSERT INTO `order_status_history` (`id`, `order_id`, `from_status`, `to_status`, `staff_id`,
                                    `actor`, `note`, `created_at`)
SELECT UUID(), o.id, 3, 3, NULL, 'CUSTOMER',
       CONCAT('Khách yêu cầu trả hàng: ', o.return_reason), o.return_requested_at
FROM `orders` o
WHERE o.status = 5 AND o.return_requested_at IS NOT NULL;

UPDATE `order_status_history` h
JOIN `orders` o ON o.id = h.order_id
SET h.actor = 'STAFF', h.note = CONCAT('Duyệt trả hàng: ', o.return_reason)
WHERE h.to_status = 5 AND o.return_reason IS NOT NULL;

-- đơn COD trả hàng: cửa hàng hoàn lại tiền khách đã trả cho shipper
INSERT INTO `payment` (`id`, `amount`, `created_at`, `paymethod`, `status`, `transaction_id`, `order_id`)
SELECT UUID(), p.amount, h.created_at, 'cod', 0, p.transaction_id, o.id
FROM `orders` o
JOIN `payment` p ON p.order_id = o.id AND p.status = 1 AND p.paymethod = 'cod'
JOIN `order_status_history` h ON h.order_id = o.id AND h.to_status = 5
WHERE o.status = 5
  AND NOT EXISTS (SELECT 1 FROM `payment` r WHERE r.order_id = o.id AND r.status = 0);

-- 2.6 Đơn đã hủy: ai hủy, lý do (không có nhân viên -> khách tự hủy khi chờ xác nhận)
UPDATE `orders` o
JOIN `order_status_history` h ON h.order_id = o.id AND h.to_status = 4
SET o.cancelled_by = IF(h.staff_id IS NULL, 'CUSTOMER', 'STAFF'),
    o.cancel_reason = IF(h.staff_id IS NULL,
                         ELT(1 + CRC32(o.id) % 4,
                             'Muốn thay đổi địa chỉ giao hàng',
                             'Muốn thay đổi sách trong đơn',
                             'Tìm thấy chỗ khác giá tốt hơn',
                             'Đổi ý, không muốn mua nữa'),
                         ELT(1 + CRC32(o.id) % 2,
                             'Không liên lạc được với khách hàng',
                             'Khách hẹn lại, không nhận hàng'))
WHERE o.status = 4 AND o.cancel_reason IS NULL;

UPDATE `order_status_history` h
JOIN `orders` o ON o.id = h.order_id
SET h.actor = o.cancelled_by,
    h.note = CONCAT(IF(o.cancelled_by = 'CUSTOMER', 'Khách hàng', 'Nhân viên'), ' hủy đơn: ',
                    o.cancel_reason)
WHERE h.to_status = 4 AND o.cancel_reason IS NOT NULL;

-- 2.7 Người thực hiện cho các dòng lịch sử còn lại
UPDATE `order_status_history`
SET `actor` = CASE
    WHEN `from_status` IS NULL THEN 'CUSTOMER'                 -- khách đặt hàng
    WHEN `from_status` = -1 AND `to_status` = 0 THEN 'PAYMENT' -- MoMo báo thanh toán thành công
    WHEN `to_status` IN (2, 3, 6) THEN 'CARRIER'
    ELSE 'STAFF' END
WHERE `actor` IS NULL;

-- ---------------------------------------------------------------- 3. Đối chiếu (kết quả phải rỗng)

-- đơn đã bàn giao vận chuyển mà không có vận đơn / vận đơn lệch trạng thái hóa đơn
SELECT o.order_code, o.status, s.status AS shipment_status
FROM `orders` o LEFT JOIN `shipment` s ON s.order_id = o.id
WHERE (o.status IN (2, 3, 5) AND s.id IS NULL)
   OR (o.status = 2 AND s.status NOT IN ('PICKED_UP', 'DELIVERING'))
   OR (o.status IN (3, 5) AND s.status <> 'DELIVERED');

-- đơn đã giao (thành công / trả hàng) chưa ghi nhận thanh toán
SELECT o.order_code, o.paymethod, o.status
FROM `orders` o
WHERE o.status IN (3, 5)
  AND NOT EXISTS (SELECT 1 FROM `payment` p WHERE p.order_id = o.id AND p.status = 1);

-- lịch sử chưa có người thực hiện
SELECT h.order_id, h.from_status, h.to_status FROM `order_status_history` h WHERE h.actor IS NULL;
