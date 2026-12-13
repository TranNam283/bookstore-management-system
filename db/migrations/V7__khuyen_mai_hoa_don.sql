-- =====================================================================
-- V7: Khuyến mãi theo hóa đơn
--   - promotion.scope thêm ORDER: giảm trên cả hóa đơn khi giá trị đơn (sau khuyến mãi
--     sản phẩm) đạt min_order_value; tự áp dụng, khách không cần nhập mã
--   - orders: + order_promotion_id, order_discount
--     Tổng thanh toán = subtotal - discount_total - order_discount - voucher_discount
-- Chạy sau V6 (chạy 1 lần):
--   mysql -u root -p bookstore_dev -e "source db/migrations/V7__khuyen_mai_hoa_don.sql"
-- =====================================================================
SET NAMES utf8mb4;

ALTER TABLE `promotion`
  ADD COLUMN `min_order_value` DOUBLE NOT NULL DEFAULT 0
    COMMENT 'Giá trị đơn tối thiểu (chỉ dùng cho scope = ORDER)' AFTER `max_discount`,
  MODIFY COLUMN `scope` VARCHAR(10) NOT NULL DEFAULT 'ALL'
    COMMENT 'ALL: mọi sách; CATEGORY: theo thể loại; BOOK: sách chỉ định; ORDER: theo hóa đơn';

ALTER TABLE `orders`
  ADD COLUMN `order_promotion_id` VARCHAR(255) NULL
    COMMENT 'Khuyến mãi theo hóa đơn được áp dụng' AFTER `confirmed_at`,
  ADD COLUMN `order_discount` DOUBLE NOT NULL DEFAULT 0
    COMMENT 'Tiền giảm theo khuyến mãi hóa đơn' AFTER `order_promotion_id`,
  ADD KEY `fk_orders_order_promotion` (`order_promotion_id`),
  ADD CONSTRAINT `fk_orders_order_promotion` FOREIGN KEY (`order_promotion_id`)
    REFERENCES `promotion` (`id`) ON DELETE SET NULL;

-- Dữ liệu mẫu: 2 chương trình khuyến mãi theo hóa đơn
SET @admin = '5eed00a1-0000-4000-8000-000000000010';

INSERT INTO `promotion` (`id`, `code`, `name`, `description`, `discount_type`, `discount_value`, `max_discount`, `min_order_value`, `scope`, `start_at`, `end_at`, `status`, `created_by`, `created_at`) VALUES
  ('5eed00a1-0000-4000-9000-000000000005', 'HD-300K', 'Đơn từ 300.000đ giảm 20.000đ',
   NULL, 'FIXED', 20000, NULL, 300000, 'ORDER',
   '2026-12-01 00:00:00', '2026-12-31 23:59:59', 1, @admin, '2026-11-28 09:00:00'),
  ('5eed00a1-0000-4000-9000-000000000006', 'HD-500K', 'Đơn từ 500.000đ giảm 5%',
   NULL, 'PERCENT', 5, 50000, 500000, 'ORDER',
   '2026-12-01 00:00:00', '2026-12-31 23:59:59', 1, @admin, '2026-11-28 09:00:00');
