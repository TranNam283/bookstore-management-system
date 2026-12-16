-- =====================================================================================
-- V9 - Bỏ đơn vị vận chuyển (shipper bên thứ 3) cho gọn
-- Chạy SAU V8. Nhân viên tự chuyển từng bước trên trang Hóa đơn:
--   Đã xác nhận -> [Giao hàng] -> Đang giao -> [Giao thành công] / [Giao thất bại]
--   - Bỏ bảng shipment, shipment_event (vận đơn, hành trình vận đơn)
--   - Lịch sử hóa đơn: các bước trước đây ghi "Đơn vị vận chuyển" -> ghi là nhân viên
--     (nhân viên xác nhận đơn), bỏ các dòng "Tạo vận đơn"
--   - Giao dịch tiền mặt COD: mã giao dịch = mã hóa đơn (trước là mã vận đơn)
-- =====================================================================================
SET NAMES utf8mb4;

-- 1. Lịch sử hóa đơn
UPDATE `order_status_history` h
JOIN `orders` o ON o.`id` = h.`order_id`
SET h.`actor` = 'STAFF',
    h.`staff_id` = COALESCE(h.`staff_id`, o.`staff_id`),
    h.`note` = CASE h.`to_status`
                 WHEN 2 THEN 'Bắt đầu giao hàng'
                 WHEN 3 THEN 'Giao hàng thành công'
                 ELSE REPLACE(h.`note`, ', hoàn hàng về cửa hàng', '')
               END
WHERE h.`actor` = 'CARRIER';

DELETE FROM `order_status_history`
WHERE `from_status` = 1 AND `to_status` = 1 AND `note` LIKE 'Tạo vận đơn%';

ALTER TABLE `order_status_history`
  MODIFY COLUMN `actor` VARCHAR(20) NULL
    COMMENT 'Người thực hiện: CUSTOMER / STAFF / PAYMENT / SYSTEM';

-- 2. Tiền mặt COD đã thu / đã hoàn: mã giao dịch là mã hóa đơn
UPDATE `payment` p
JOIN `orders` o ON o.`id` = p.`order_id`
SET p.`transaction_id` = o.`order_code`
WHERE p.`paymethod` = 'cod';

-- 3. Bỏ vận đơn
DROP TABLE IF EXISTS `shipment_event`;
DROP TABLE IF EXISTS `shipment`;

-- Đối chiếu (kết quả phải rỗng / bằng 0)
SELECT COUNT(*) AS `con_dong_CARRIER` FROM `order_status_history` WHERE `actor` = 'CARRIER';
SELECT COUNT(*) AS `con_dong_tao_van_don` FROM `order_status_history` WHERE `note` LIKE 'Tạo vận đơn%';
SELECT COUNT(*) AS `bang_van_don_con_lai` FROM information_schema.TABLES
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('shipment', 'shipment_event');
