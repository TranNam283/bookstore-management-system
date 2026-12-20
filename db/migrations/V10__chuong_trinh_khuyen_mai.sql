-- =====================================================================
-- V10: Chương trình khuyến mãi gồm 3 phần
--   promotion_program (chương trình: mã, tên, thời gian, trạng thái)
--     1 - n promotion : quy tắc giảm theo sản phẩm (ALL / CATEGORY / BOOK)
--                       hoặc giảm theo hóa đơn (ORDER)
--     1 - n voucher   : mã giảm giá khách nhập khi thanh toán
--   Thời gian và trạng thái chuyển từ promotion / voucher lên chương trình.
--   Dữ liệu cũ: mỗi khuyến mãi / voucher thành 1 chương trình (giữ mã, tên, thời gian,
--   trạng thái); riêng "Giáng sinh an lành" gộp đủ 3 phần để demo.
-- Chạy sau V9 (chạy 1 lần):
--   mysql -u root -p bookstore_dev -e "source db/migrations/V10__chuong_trinh_khuyen_mai.sql"
-- =====================================================================
SET NAMES utf8mb4;

-- 1. Bảng chương trình khuyến mãi
CREATE TABLE `promotion_program` (
  `id` varchar(255) NOT NULL,
  `code` varchar(30) NOT NULL COMMENT 'Mã chương trình, viết hoa',
  `name` varchar(150) NOT NULL,
  `description` varchar(500) DEFAULT NULL,
  `start_at` datetime(6) NOT NULL,
  `end_at` datetime(6) NOT NULL,
  `status` int NOT NULL DEFAULT '1' COMMENT '1 đang bật, 0 tạm dừng',
  `created_by` varchar(255) DEFAULT NULL COMMENT 'Nhân viên tạo chương trình',
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_promotion_program_code` (`code`),
  KEY `idx_promotion_program_time` (`start_at`,`end_at`),
  KEY `fk_promotion_program_created_by` (`created_by`),
  CONSTRAINT `fk_promotion_program_created_by` FOREIGN KEY (`created_by`) REFERENCES `user` (`id`) ON DELETE SET NULL,
  CONSTRAINT `chk_promotion_program_time` CHECK ((`end_at` > `start_at`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Chương trình khuyến mãi (gồm giảm theo sản phẩm, theo hóa đơn, voucher)';

-- 2. Quy tắc giảm / voucher thuộc chương trình (tạm cho NULL để chuyển dữ liệu)
ALTER TABLE `promotion` ADD COLUMN `program_id` varchar(255) NULL AFTER `id`;
ALTER TABLE `voucher` ADD COLUMN `program_id` varchar(255) NULL AFTER `id`;

-- 3. Chương trình mẫu gồm đủ 3 phần: Giáng sinh an lành
--    giảm 20% sách Tiểu thuyết, Ngôn tình + 2 mức giảm theo hóa đơn + voucher XMAS2026
SET @xmas = '5eed00a1-0000-4000-b000-000000000001';

INSERT INTO `promotion_program`
  (`id`, `code`, `name`, `description`, `start_at`, `end_at`, `status`, `created_by`, `created_at`)
SELECT @xmas, p.`code`, p.`name`,
       'Giảm giá sách theo thể loại, giảm thêm cho đơn từ 300.000đ và tặng mã XMAS2026',
       '2026-12-01 00:00:00', '2026-12-31 23:59:59', 1, p.`created_by`, p.`created_at`
FROM `promotion` p
WHERE p.`id` = '5eed00a1-0000-4000-9000-000000000002';

UPDATE `promotion` p
JOIN `promotion_program` g ON g.`id` = @xmas
SET p.`program_id` = g.`id`
WHERE p.`id` IN ('5eed00a1-0000-4000-9000-000000000002',
                 '5eed00a1-0000-4000-9000-000000000005',
                 '5eed00a1-0000-4000-9000-000000000006');

UPDATE `voucher` v
JOIN `promotion_program` g ON g.`id` = @xmas
SET v.`program_id` = g.`id`
WHERE v.`id` = '5eed00a1-0000-4000-a000-000000000004';

-- 4. Các khuyến mãi / voucher còn lại: mỗi cái thành 1 chương trình (cùng id, mã, tên, thời gian)
INSERT INTO `promotion_program`
  (`id`, `code`, `name`, `description`, `start_at`, `end_at`, `status`, `created_by`, `created_at`)
SELECT p.`id`, p.`code`, p.`name`, p.`description`, p.`start_at`, p.`end_at`, p.`status`,
       p.`created_by`, p.`created_at`
FROM `promotion` p
WHERE p.`program_id` IS NULL;

UPDATE `promotion` SET `program_id` = `id` WHERE `program_id` IS NULL;

--    mã voucher trùng mã chương trình đã có thì thêm tiền tố VC-
INSERT INTO `promotion_program`
  (`id`, `code`, `name`, `description`, `start_at`, `end_at`, `status`, `created_by`, `created_at`)
SELECT v.`id`,
       IF(EXISTS (SELECT 1 FROM `promotion_program` x WHERE x.`code` = v.`code`),
          LEFT(CONCAT('VC-', v.`code`), 30), v.`code`),
       v.`name`, v.`description`, v.`start_at`, v.`end_at`, v.`status`,
       v.`created_by`, v.`created_at`
FROM `voucher` v
WHERE v.`program_id` IS NULL;

UPDATE `voucher` SET `program_id` = `id` WHERE `program_id` IS NULL;

-- 5. Khóa ngoại tới chương trình; bỏ các cột đã chuyển lên chương trình
ALTER TABLE `promotion` DROP CHECK `chk_promotion_time`;
ALTER TABLE `promotion`
  MODIFY COLUMN `program_id` varchar(255) NOT NULL COMMENT 'Chương trình chứa quy tắc này',
  ADD KEY `fk_promotion_program` (`program_id`),
  ADD CONSTRAINT `fk_promotion_program` FOREIGN KEY (`program_id`) REFERENCES `promotion_program` (`id`),
  DROP INDEX `uk_promotion_code`,
  DROP INDEX `idx_promotion_time`,
  DROP COLUMN `code`,
  DROP COLUMN `name`,
  DROP COLUMN `description`,
  DROP COLUMN `start_at`,
  DROP COLUMN `end_at`,
  DROP COLUMN `status`,
  MODIFY COLUMN `created_by` varchar(255) DEFAULT NULL COMMENT 'Nhân viên thêm quy tắc',
  COMMENT = 'Quy tắc giảm của chương trình: theo sản phẩm (ALL / CATEGORY / BOOK) hoặc theo hóa đơn (ORDER)';

ALTER TABLE `voucher` DROP CHECK `chk_voucher_time`;
ALTER TABLE `voucher`
  MODIFY COLUMN `program_id` varchar(255) NOT NULL COMMENT 'Chương trình chứa voucher này',
  ADD KEY `fk_voucher_program` (`program_id`),
  ADD CONSTRAINT `fk_voucher_program` FOREIGN KEY (`program_id`) REFERENCES `promotion_program` (`id`),
  DROP COLUMN `start_at`,
  DROP COLUMN `end_at`,
  DROP COLUMN `status`,
  COMMENT = 'Mã giảm giá thuộc chương trình khuyến mãi';

-- 6. Đối chiếu
-- 6a. Chương trình không có phần nào (rỗng là đúng)
SELECT g.`code`, g.`name`
FROM `promotion_program` g
WHERE NOT EXISTS (SELECT 1 FROM `promotion` p WHERE p.`program_id` = g.`id`)
  AND NOT EXISTS (SELECT 1 FROM `voucher` v WHERE v.`program_id` = g.`id`);

-- 6b. Mỗi chương trình gồm bao nhiêu phần
SELECT g.`code`, g.`name`, g.`start_at`, g.`end_at`, g.`status`,
       (SELECT COUNT(*) FROM `promotion` p WHERE p.`program_id` = g.`id` AND p.`scope` <> 'ORDER') AS giam_san_pham,
       (SELECT COUNT(*) FROM `promotion` p WHERE p.`program_id` = g.`id` AND p.`scope` = 'ORDER') AS giam_hoa_don,
       (SELECT COUNT(*) FROM `voucher` v WHERE v.`program_id` = g.`id`) AS voucher
FROM `promotion_program` g
ORDER BY g.`start_at`;
