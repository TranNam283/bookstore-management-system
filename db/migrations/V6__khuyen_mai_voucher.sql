-- =====================================================================
-- V6: Khuyến mãi & Voucher
--   - promotion: chương trình khuyến mãi giảm giá sách (theo %, hoặc số tiền / cuốn),
--     áp dụng cho mọi sách (ALL), theo thể loại (CATEGORY) hoặc sách chỉ định (BOOK),
--     trong một khoảng thời gian
--   - promotion_category, promotion_book: bảng trung gian (quan hệ n - n)
--   - voucher: mã giảm giá khách nhập khi thanh toán (giảm trên cả hóa đơn),
--     có đơn tối thiểu, giới hạn tổng lượt dùng, số lần mỗi khách, thời hạn
--   - voucher_usage: lịch sử dùng mã (1 hóa đơn dùng tối đa 1 mã)
--   - orders: + voucher_id, voucher_code, voucher_discount
--     Tổng thanh toán = subtotal - discount_total - voucher_discount
--   - orderdetail: + promotion_id (dòng hàng được giảm theo chương trình nào)
-- Chạy sau V2..V5 (chạy 1 lần):
--   mysql -u root -p bookstore_dev -e "source db/migrations/V6__khuyen_mai_voucher.sql"
-- =====================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. Chương trình khuyến mãi
-- ---------------------------------------------------------------------
CREATE TABLE `promotion` (
  `id` VARCHAR(255) NOT NULL,
  `code` VARCHAR(30) NOT NULL,
  `name` VARCHAR(150) NOT NULL,
  `description` VARCHAR(500) NULL,
  `discount_type` VARCHAR(10) NOT NULL COMMENT 'PERCENT: giảm % giá bán; FIXED: giảm số tiền / cuốn',
  `discount_value` DOUBLE NOT NULL,
  `max_discount` DOUBLE NULL COMMENT 'Mức giảm tối đa / cuốn khi giảm theo %',
  `scope` VARCHAR(10) NOT NULL DEFAULT 'ALL' COMMENT 'ALL: mọi sách; CATEGORY: theo thể loại; BOOK: sách chỉ định',
  `start_at` DATETIME(6) NOT NULL,
  `end_at` DATETIME(6) NOT NULL,
  `status` INT NOT NULL DEFAULT 1 COMMENT '1 đang bật, 0 tạm dừng',
  `created_by` VARCHAR(255) NULL COMMENT 'Nhân viên tạo chương trình',
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_promotion_code` (`code`),
  KEY `idx_promotion_time` (`start_at`, `end_at`),
  KEY `fk_promotion_created_by` (`created_by`),
  CONSTRAINT `fk_promotion_created_by` FOREIGN KEY (`created_by`) REFERENCES `user` (`id`) ON DELETE SET NULL,
  CONSTRAINT `chk_promotion_value` CHECK (`discount_value` > 0),
  CONSTRAINT `chk_promotion_time` CHECK (`end_at` > `start_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Chương trình khuyến mãi';

CREATE TABLE `promotion_category` (
  `promotion_id` VARCHAR(255) NOT NULL,
  `category_id` VARCHAR(255) NOT NULL,
  PRIMARY KEY (`promotion_id`, `category_id`),
  KEY `fk_promotion_category_category` (`category_id`),
  CONSTRAINT `fk_promotion_category_promotion` FOREIGN KEY (`promotion_id`) REFERENCES `promotion` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_promotion_category_category` FOREIGN KEY (`category_id`) REFERENCES `category` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Thể loại được áp dụng khuyến mãi';

CREATE TABLE `promotion_book` (
  `promotion_id` VARCHAR(255) NOT NULL,
  `book_id` VARCHAR(255) NOT NULL,
  PRIMARY KEY (`promotion_id`, `book_id`),
  KEY `fk_promotion_book_book` (`book_id`),
  CONSTRAINT `fk_promotion_book_promotion` FOREIGN KEY (`promotion_id`) REFERENCES `promotion` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_promotion_book_book` FOREIGN KEY (`book_id`) REFERENCES `book` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Sách được áp dụng khuyến mãi';

-- ---------------------------------------------------------------------
-- 2. Voucher (mã giảm giá cho hóa đơn)
-- ---------------------------------------------------------------------
CREATE TABLE `voucher` (
  `id` VARCHAR(255) NOT NULL,
  `code` VARCHAR(30) NOT NULL COMMENT 'Mã khách nhập, viết hoa',
  `name` VARCHAR(150) NOT NULL,
  `description` VARCHAR(500) NULL,
  `discount_type` VARCHAR(10) NOT NULL COMMENT 'PERCENT: giảm % giá trị đơn; FIXED: giảm số tiền',
  `discount_value` DOUBLE NOT NULL,
  `max_discount` DOUBLE NULL COMMENT 'Giảm tối đa (khi giảm theo %)',
  `min_order_value` DOUBLE NOT NULL DEFAULT 0 COMMENT 'Giá trị đơn tối thiểu (sau khuyến mãi sản phẩm)',
  `usage_limit` INT NOT NULL COMMENT 'Tổng số lượt dùng tối đa',
  `used_count` INT NOT NULL DEFAULT 0 COMMENT 'Số lượt đã dùng',
  `per_user_limit` INT NOT NULL DEFAULT 1 COMMENT 'Số lần mỗi khách được dùng',
  `start_at` DATETIME(6) NOT NULL,
  `end_at` DATETIME(6) NOT NULL,
  `status` INT NOT NULL DEFAULT 1 COMMENT '1 đang bật, 0 tạm dừng',
  `created_by` VARCHAR(255) NULL,
  `created_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_voucher_code` (`code`),
  KEY `fk_voucher_created_by` (`created_by`),
  CONSTRAINT `fk_voucher_created_by` FOREIGN KEY (`created_by`) REFERENCES `user` (`id`) ON DELETE SET NULL,
  CONSTRAINT `chk_voucher_value` CHECK (`discount_value` > 0),
  CONSTRAINT `chk_voucher_usage` CHECK (`used_count` >= 0 AND `used_count` <= `usage_limit`),
  CONSTRAINT `chk_voucher_time` CHECK (`end_at` > `start_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Mã giảm giá';

CREATE TABLE `voucher_usage` (
  `id` VARCHAR(255) NOT NULL,
  `voucher_id` VARCHAR(255) NOT NULL,
  `order_id` VARCHAR(255) NOT NULL,
  `user_id` VARCHAR(255) NOT NULL,
  `discount_amount` DOUBLE NOT NULL COMMENT 'Số tiền được giảm',
  `used_at` DATETIME(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_voucher_usage_order` (`order_id`),
  KEY `idx_voucher_usage_voucher_user` (`voucher_id`, `user_id`),
  KEY `fk_voucher_usage_user` (`user_id`),
  CONSTRAINT `fk_voucher_usage_voucher` FOREIGN KEY (`voucher_id`) REFERENCES `voucher` (`id`),
  CONSTRAINT `fk_voucher_usage_order` FOREIGN KEY (`order_id`) REFERENCES `orders` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_voucher_usage_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Lịch sử dùng mã giảm giá';

-- ---------------------------------------------------------------------
-- 3. Hóa đơn: voucher trên đơn, chương trình khuyến mãi trên từng dòng
-- ---------------------------------------------------------------------
ALTER TABLE `orders`
  ADD COLUMN `voucher_id` VARCHAR(255) NULL COMMENT 'Voucher áp dụng' AFTER `confirmed_at`,
  ADD COLUMN `voucher_code` VARCHAR(30) NULL AFTER `voucher_id`,
  ADD COLUMN `voucher_discount` DOUBLE NOT NULL DEFAULT 0 COMMENT 'Tiền giảm bằng voucher' AFTER `voucher_code`,
  ADD KEY `fk_orders_voucher` (`voucher_id`),
  ADD CONSTRAINT `fk_orders_voucher` FOREIGN KEY (`voucher_id`) REFERENCES `voucher` (`id`) ON DELETE SET NULL;

ALTER TABLE `orderdetail`
  ADD COLUMN `promotion_id` VARCHAR(255) NULL COMMENT 'Chương trình khuyến mãi được áp dụng' AFTER `line_total`,
  ADD KEY `fk_orderdetail_promotion` (`promotion_id`),
  ADD CONSTRAINT `fk_orderdetail_promotion` FOREIGN KEY (`promotion_id`) REFERENCES `promotion` (`id`) ON DELETE SET NULL;

-- ---------------------------------------------------------------------
-- 4. Dữ liệu mẫu: 4 chương trình khuyến mãi (đã kết thúc / đang chạy / sắp diễn ra / tạm dừng)
-- ---------------------------------------------------------------------
SET @admin = '5eed00a1-0000-4000-8000-000000000010';

INSERT INTO `promotion` (`id`, `code`, `name`, `description`, `discount_type`, `discount_value`, `max_discount`, `scope`, `start_at`, `end_at`, `status`, `created_by`, `created_at`) VALUES
  ('5eed00a1-0000-4000-9000-000000000001', 'KM-QK2026', 'Mừng Quốc khánh 2/9',
   'Giảm 10% mọi đầu sách, tối đa 30.000đ / cuốn', 'PERCENT', 10, 30000, 'ALL',
   '2026-08-25 00:00:00', '2026-09-10 23:59:59', 1, @admin, '2026-08-20 09:00:00'),
  ('5eed00a1-0000-4000-9000-000000000002', 'KM-GS2026', 'Giáng sinh an lành',
   'Giảm 20% sách Tiểu thuyết và Ngôn tình, tối đa 50.000đ / cuốn', 'PERCENT', 20, 50000, 'CATEGORY',
   '2026-12-01 00:00:00', '2026-12-31 23:59:59', 1, @admin, '2026-11-25 09:00:00'),
  ('5eed00a1-0000-4000-9000-000000000003', 'KM-TET2027', 'Đón Tết Đinh Mùi 2027',
   'Giảm 30.000đ / cuốn cho 4 đầu sách bán chạy', 'FIXED', 30000, NULL, 'BOOK',
   '2027-01-20 00:00:00', '2027-02-10 23:59:59', 1, @admin, '2026-12-01 09:00:00'),
  ('5eed00a1-0000-4000-9000-000000000004', 'KM-THETHAO', 'Tuần lễ sách thể thao',
   'Giảm 15% sách Thể thao, tối đa 40.000đ / cuốn (đang tạm dừng)', 'PERCENT', 15, 40000, 'CATEGORY',
   '2026-11-25 00:00:00', '2026-12-20 23:59:59', 0, @admin, '2026-11-20 09:00:00');

INSERT INTO `promotion_category` (`promotion_id`, `category_id`)
SELECT '5eed00a1-0000-4000-9000-000000000002', c.`id` FROM `category` c WHERE TRIM(c.`name`) IN ('Tiểu thuyết', 'Ngôn tình')
UNION ALL
SELECT '5eed00a1-0000-4000-9000-000000000004', c.`id` FROM `category` c WHERE TRIM(c.`name`) = 'Thể thao';

INSERT INTO `promotion_book` (`promotion_id`, `book_id`)
SELECT '5eed00a1-0000-4000-9000-000000000003', b.`id` FROM `book` b
WHERE b.`title` LIKE 'Mẹ Làm Gì Có Ước Mơ%' OR b.`title` LIKE 'Sau Khi Tôi Chết%'
   OR b.`title` LIKE 'Tâm Lý Học Cho Lứa Tuổi 30%' OR b.`title` LIKE 'Putin%';

-- Chương trình đã kết thúc: áp lại cho các hóa đơn COD đặt trong thời gian khuyến mãi
-- (giảm / cuốn = MIN(10% giá, 30.000), chỉ khi lớn hơn giảm giá riêng của sách)
UPDATE `orderdetail` d
JOIN `orders` o ON o.`id` = d.`order_id`
SET d.`discount` = LEAST(ROUND(d.`price` * 10 / 100), 30000),
    d.`promotion_id` = '5eed00a1-0000-4000-9000-000000000001'
WHERE o.`paymethod` = 'cod'
  AND o.`created_at` BETWEEN '2026-08-25 00:00:00' AND '2026-09-10 23:59:59'
  AND LEAST(ROUND(d.`price` * 10 / 100), 30000) > d.`discount`;

UPDATE `orderdetail` d
SET d.`discount_amount` = d.`quantity` * d.`discount`,
    d.`line_total` = d.`subtotal` - d.`quantity` * d.`discount`
WHERE d.`promotion_id` IS NOT NULL;

-- ---------------------------------------------------------------------
-- 5. Dữ liệu mẫu: 5 voucher
-- ---------------------------------------------------------------------
INSERT INTO `voucher` (`id`, `code`, `name`, `description`, `discount_type`, `discount_value`, `max_discount`, `min_order_value`, `usage_limit`, `used_count`, `per_user_limit`, `start_at`, `end_at`, `status`, `created_by`, `created_at`) VALUES
  ('5eed00a1-0000-4000-a000-000000000001', 'WELCOME10', 'Chào bạn mới',
   'Giảm 10% (tối đa 30.000đ) cho đơn từ 100.000đ', 'PERCENT', 10, 30000, 100000, 500, 0, 1,
   '2025-01-01 00:00:00', '2027-12-31 23:59:59', 1, @admin, '2024-12-20 09:00:00'),
  ('5eed00a1-0000-4000-a000-000000000002', 'SALE50K', 'Giảm 50K đơn từ 300K',
   'Giảm 50.000đ cho đơn từ 300.000đ, mỗi khách dùng tối đa 2 lần', 'FIXED', 50000, NULL, 300000, 200, 0, 2,
   '2026-01-01 00:00:00', '2026-12-31 23:59:59', 1, @admin, '2025-12-20 09:00:00'),
  ('5eed00a1-0000-4000-a000-000000000003', 'BLACKFRIDAY', 'Black Friday 2026',
   'Giảm 15% (tối đa 100.000đ) cho đơn từ 200.000đ', 'PERCENT', 15, 100000, 200000, 100, 0, 1,
   '2026-11-20 00:00:00', '2026-11-30 23:59:59', 1, @admin, '2026-11-10 09:00:00'),
  ('5eed00a1-0000-4000-a000-000000000004', 'XMAS2026', 'Quà Giáng sinh',
   'Giảm 30.000đ cho đơn từ 150.000đ', 'FIXED', 30000, NULL, 150000, 50, 0, 1,
   '2026-12-15 00:00:00', '2026-12-31 23:59:59', 1, @admin, '2026-12-01 09:00:00'),
  ('5eed00a1-0000-4000-a000-000000000005', 'VIP100K', 'Tri ân khách VIP',
   'Giảm 100.000đ cho đơn từ 1.000.000đ (đang tạm dừng)', 'FIXED', 100000, NULL, 1000000, 20, 0, 1,
   '2026-01-01 00:00:00', '2027-06-30 23:59:59', 0, @admin, '2025-12-20 09:00:00');

-- Gắn voucher cho một số hóa đơn COD (không hủy) đúng điều kiện của từng mã.
-- Giá trị đơn để xét = tổng sau khuyến mãi sản phẩm.
CREATE TABLE `tmp_v6_order` AS
SELECT o.`id`, o.`user_id`, o.`created_at`,
       SUM(d.`subtotal`) - SUM(d.`discount_amount`) AS net
FROM `orders` o JOIN `orderdetail` d ON d.`order_id` = o.`id`
WHERE o.`paymethod` = 'cod' AND o.`status` IN (0, 1, 2, 3, 5)
GROUP BY o.`id`, o.`user_id`, o.`created_at`;

CREATE TABLE `tmp_v6_pick` (`order_id` VARCHAR(255) PRIMARY KEY, `voucher_id` VARCHAR(255), `discount` DOUBLE);

-- BLACKFRIDAY: đơn trong 20-30/11/2026, từ 200.000đ, mỗi khách 1 lần
INSERT INTO `tmp_v6_pick`
SELECT id, '5eed00a1-0000-4000-a000-000000000003', LEAST(ROUND(net * 15 / 100), 100000)
FROM (SELECT t.*, ROW_NUMBER() OVER (PARTITION BY t.`user_id` ORDER BY t.`created_at`) rn
      FROM `tmp_v6_order` t
      WHERE t.`created_at` BETWEEN '2026-11-20' AND '2026-11-30 23:59:59' AND t.net >= 200000) x
WHERE rn = 1;

-- WELCOME10: đơn đầu tiên từ 100.000đ của 6 khách, mỗi khách 1 lần
INSERT INTO `tmp_v6_pick`
SELECT id, '5eed00a1-0000-4000-a000-000000000001', LEAST(ROUND(net * 10 / 100), 30000)
FROM (SELECT t.*, ROW_NUMBER() OVER (PARTITION BY t.`user_id` ORDER BY t.`created_at`) rn
      FROM `tmp_v6_order` t WHERE t.net >= 100000) x
WHERE rn = 1 AND id NOT IN (SELECT `order_id` FROM `tmp_v6_pick`)
ORDER BY `created_at`
LIMIT 6;

-- SALE50K: đơn năm 2026 từ 300.000đ, mỗi khách tối đa 2 lần, lấy 8 đơn
INSERT INTO `tmp_v6_pick`
SELECT id, '5eed00a1-0000-4000-a000-000000000002', 50000
FROM (SELECT t.*, ROW_NUMBER() OVER (PARTITION BY t.`user_id` ORDER BY t.`created_at`) rn
      FROM `tmp_v6_order` t
      WHERE t.`created_at` BETWEEN '2026-01-01' AND '2026-11-19 23:59:59' AND t.net >= 300000
        AND t.`id` NOT IN (SELECT `order_id` FROM `tmp_v6_pick`)) x
WHERE rn <= 2
ORDER BY `created_at` DESC
LIMIT 8;

UPDATE `orders` o
JOIN `tmp_v6_pick` p ON p.`order_id` = o.`id`
JOIN `voucher` v ON v.`id` = p.`voucher_id`
SET o.`voucher_id` = v.`id`, o.`voucher_code` = v.`code`, o.`voucher_discount` = p.`discount`;

INSERT INTO `voucher_usage` (`id`, `voucher_id`, `order_id`, `user_id`, `discount_amount`, `used_at`)
SELECT UUID(), p.`voucher_id`, o.`id`, o.`user_id`, p.`discount`, o.`created_at`
FROM `tmp_v6_pick` p JOIN `orders` o ON o.`id` = p.`order_id`;

UPDATE `voucher` v
SET v.`used_count` = (SELECT COUNT(*) FROM `voucher_usage` u WHERE u.`voucher_id` = v.`id`);

DROP TABLE `tmp_v6_pick`;
DROP TABLE `tmp_v6_order`;

-- Tính lại tổng tiền hóa đơn: trước giảm, giảm theo sản phẩm, tổng thanh toán (trừ voucher)
UPDATE `orders` o
JOIN (SELECT `order_id`, SUM(`subtotal`) s, SUM(`discount_amount`) dc
      FROM `orderdetail` GROUP BY `order_id`) x ON x.`order_id` = o.`id`
SET o.`subtotal` = x.s,
    o.`discount_total` = x.dc,
    o.`total` = x.s - x.dc - o.`voucher_discount`;

-- Phiếu xuất bán: đơn giá xuất = đơn giá - giảm / cuốn của dòng hóa đơn
UPDATE `export_receipt_detail` ed
JOIN `export_receipt` e ON e.`id` = ed.`receipt_id` AND e.`type` = 'SALE'
JOIN `orderdetail` d ON d.`order_id` = e.`order_id` AND d.`book_id` = ed.`book_id`
SET ed.`unit_price` = d.`price` - d.`discount`,
    ed.`line_total` = d.`line_total`
WHERE d.`promotion_id` IS NOT NULL;

UPDATE `export_receipt` e
JOIN (SELECT `receipt_id`, SUM(`quantity`) q, SUM(`line_total`) t
      FROM `export_receipt_detail` GROUP BY `receipt_id`) x ON x.`receipt_id` = e.`id`
SET e.`total_quantity` = x.q, e.`total_amount` = x.t;

-- ---------------------------------------------------------------------
-- 6. Kiểm tra (các câu dưới đây phải trả về 0 dòng)
-- ---------------------------------------------------------------------
-- Tổng thanh toán = SUM(thành tiền từng dòng) - giảm voucher
SELECT o.`order_code`, o.`total`, SUM(d.`line_total`) - o.`voucher_discount` AS tinh_lai
FROM `orders` o JOIN `orderdetail` d ON d.`order_id` = o.`id`
GROUP BY o.`id`, o.`order_code`, o.`total`, o.`voucher_discount`
HAVING ABS(o.`total` - (SUM(d.`line_total`) - o.`voucher_discount`)) > 0.01;

-- Phiếu xuất bán khớp với dòng hóa đơn
SELECT e.`receipt_code`, ed.`book_id`
FROM `export_receipt` e
JOIN `export_receipt_detail` ed ON ed.`receipt_id` = e.`id`
JOIN `orderdetail` d ON d.`order_id` = e.`order_id` AND d.`book_id` = ed.`book_id`
WHERE e.`type` = 'SALE' AND ABS(ed.`line_total` - d.`line_total`) > 0.01;

-- Số lượt đã dùng = số dòng lịch sử dùng mã; không khách nào vượt số lần cho phép
SELECT v.`code`, v.`used_count`, COUNT(u.`id`) AS so_dong
FROM `voucher` v LEFT JOIN `voucher_usage` u ON u.`voucher_id` = v.`id`
GROUP BY v.`id`, v.`code`, v.`used_count`
HAVING v.`used_count` <> COUNT(u.`id`);

SELECT v.`code`, u.`user_id`, COUNT(*) AS so_lan
FROM `voucher_usage` u JOIN `voucher` v ON v.`id` = u.`voucher_id`
GROUP BY v.`id`, v.`code`, v.`per_user_limit`, u.`user_id`
HAVING COUNT(*) > v.`per_user_limit`;

-- Tóm tắt
SELECT v.`code`, v.`used_count`, v.`usage_limit`, COALESCE(SUM(u.`discount_amount`), 0) AS tong_giam
FROM `voucher` v LEFT JOIN `voucher_usage` u ON u.`voucher_id` = v.`id`
GROUP BY v.`id`, v.`code`, v.`used_count`, v.`usage_limit`
ORDER BY v.`code`;

SELECT p.`code`, COUNT(DISTINCT d.`order_id`) AS so_don, SUM(d.`quantity`) AS so_cuon,
       SUM(d.`discount_amount`) AS tong_giam
FROM `promotion` p LEFT JOIN `orderdetail` d ON d.`promotion_id` = p.`id`
GROUP BY p.`id`, p.`code`
ORDER BY p.`code`;
