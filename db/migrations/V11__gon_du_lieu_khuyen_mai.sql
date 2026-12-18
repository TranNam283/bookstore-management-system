-- =====================================================================
-- V11: Thu gọn dữ liệu mẫu khuyến mãi còn 2 chương trình, mỗi chương trình đủ 3 phần
--   KM-GS2026  Giáng sinh an lành     01/12/2026 - 31/12/2026
--   KM-TET2027 Đón Tết Đinh Mùi 2027  01/01/2027 - 10/02/2027
--   Các chương trình khác bị xóa. Đơn hàng cũ đã dùng chúng giữ nguyên số tiền đã
--   giảm (discount_total, order_discount, voucher_discount, voucher_code), chỉ bỏ
--   liên kết tới quy tắc / voucher đã xóa.
-- Chạy sau V10 (chạy 1 lần):
--   mysql -u root -p bookstore_dev -e "source db/migrations/V11__gon_du_lieu_khuyen_mai.sql"
-- =====================================================================
SET NAMES utf8mb4;

SET @gs  = '5eed00a1-0000-4000-b000-000000000001'; -- KM-GS2026
SET @tet = '5eed00a1-0000-4000-9000-000000000003'; -- KM-TET2027
SET @manager = (SELECT `id` FROM `user` WHERE `email` = 'quanly@bookstore.vn');

START TRANSACTION;

-- 1. Bỏ liên kết đơn hàng cũ với quy tắc / voucher sắp xóa (số tiền trên đơn giữ nguyên)
UPDATE `orderdetail` d JOIN `promotion` p ON p.`id` = d.`promotion_id`
SET d.`promotion_id` = NULL
WHERE p.`program_id` NOT IN (@gs, @tet);

UPDATE `orders` o JOIN `promotion` p ON p.`id` = o.`order_promotion_id`
SET o.`order_promotion_id` = NULL
WHERE p.`program_id` NOT IN (@gs, @tet);

-- voucher_code vẫn giữ để hóa đơn cũ còn hiện mã đã dùng
UPDATE `orders` o JOIN `voucher` v ON v.`id` = o.`voucher_id`
SET o.`voucher_id` = NULL
WHERE v.`program_id` NOT IN (@gs, @tet);

DELETE u FROM `voucher_usage` u JOIN `voucher` v ON v.`id` = u.`voucher_id`
WHERE v.`program_id` NOT IN (@gs, @tet);

-- 2. Xóa các phần rồi xóa chương trình (promotion_category / promotion_book xóa theo, ON DELETE CASCADE)
DELETE FROM `voucher` WHERE `program_id` NOT IN (@gs, @tet);
DELETE FROM `promotion` WHERE `program_id` NOT IN (@gs, @tet);
DELETE FROM `promotion_program` WHERE `id` NOT IN (@gs, @tet);

-- 3. Thông tin 2 chương trình (Tết bắt đầu 01/01 để luôn có 1 chương trình đang chạy khi Giáng sinh kết thúc)
UPDATE `promotion_program`
SET `name` = 'Giáng sinh an lành',
    `description` = 'Giảm 20% sách Tiểu thuyết, Ngôn tình; giảm thêm cho đơn từ 300.000đ và tặng mã XMAS2026',
    `start_at` = '2026-12-01 00:00:00', `end_at` = '2026-12-31 23:59:59', `status` = 1
WHERE `id` = @gs;

UPDATE `promotion_program`
SET `name` = 'Đón Tết Đinh Mùi 2027',
    `description` = 'Giảm 30.000đ / cuốn cho 4 đầu sách bán chạy; giảm thêm cho đơn từ 400.000đ và lì xì mã LIXI2027',
    `start_at` = '2027-01-01 00:00:00', `end_at` = '2027-02-10 23:59:59', `status` = 1
WHERE `id` = @tet;

-- 4. Các phần của Giáng sinh: đưa về mức chuẩn (máy nào lỡ sửa thử cũng giống nhau)
--    ① 20% (tối đa 50.000đ) / cuốn sách Tiểu thuyết, Ngôn tình
UPDATE `promotion` SET `discount_type` = 'PERCENT', `discount_value` = 20, `max_discount` = 50000, `min_order_value` = 0
WHERE `id` = '5eed00a1-0000-4000-9000-000000000002';
--    ② đơn từ 300.000đ giảm 20.000đ; đơn từ 500.000đ giảm 5% (tối đa 50.000đ)
UPDATE `promotion` SET `discount_type` = 'FIXED', `discount_value` = 20000, `max_discount` = NULL, `min_order_value` = 300000
WHERE `id` = '5eed00a1-0000-4000-9000-000000000005';
UPDATE `promotion` SET `discount_type` = 'PERCENT', `discount_value` = 5, `max_discount` = 50000, `min_order_value` = 500000
WHERE `id` = '5eed00a1-0000-4000-9000-000000000006';
--    ③ XMAS2026 giảm 30.000đ cho đơn từ 150.000đ
UPDATE `voucher`
SET `name` = 'Quà Giáng sinh', `description` = 'Giảm 30.000đ cho đơn từ 150.000đ',
    `discount_type` = 'FIXED', `discount_value` = 30000, `max_discount` = NULL, `min_order_value` = 150000,
    `usage_limit` = 50, `per_user_limit` = 1
WHERE `id` = '5eed00a1-0000-4000-a000-000000000004';

-- 5. Tết: ① giảm 30.000đ / cuốn cho đúng 4 sách bán chạy; thêm ② giảm theo hóa đơn và ③ voucher
UPDATE `promotion` SET `scope` = 'BOOK', `discount_type` = 'FIXED', `discount_value` = 30000, `max_discount` = NULL, `min_order_value` = 0
WHERE `id` = '5eed00a1-0000-4000-9000-000000000003';
DELETE FROM `promotion_book`
WHERE `promotion_id` = '5eed00a1-0000-4000-9000-000000000003'
  AND `book_id` NOT IN ('28bf23d3-aa3f-4ed2-9947-8bd9e80be6a8',  -- Putin - Logic Của Quyền Lực
                        'aa4a3c6e-3fc2-48c4-89d0-3a2351f8f66b',  -- Sau Khi Tôi Chết, Anh Ấy Không Cưới Thêm Ai Nữa
                        'bec5b538-0bc2-4ae3-aa65-deb202e75e9a',  -- Tâm Lý Học Cho Lứa Tuổi 30
                        'c1dc457a-2ecf-43a3-87cc-96a0fc8095c9'); -- Mẹ Làm Gì Có Ước Mơ

INSERT INTO `promotion`
  (`id`, `program_id`, `discount_type`, `discount_value`, `max_discount`, `min_order_value`, `scope`, `created_by`, `created_at`)
VALUES
  ('5eed00a1-0000-4000-9000-000000000007', @tet, 'FIXED', 40000, NULL, 400000, 'ORDER', @manager, '2026-12-01 09:00:00');

INSERT INTO `voucher`
  (`id`, `program_id`, `code`, `name`, `description`, `discount_type`, `discount_value`, `max_discount`,
   `min_order_value`, `usage_limit`, `used_count`, `per_user_limit`, `created_by`, `created_at`)
VALUES
  ('5eed00a1-0000-4000-a000-000000000006', @tet, 'LIXI2027', 'Lì xì đầu năm', 'Giảm 10% (tối đa 50.000đ) cho đơn từ 200.000đ',
   'PERCENT', 10, 50000, 200000, 200, 0, 1, @manager, '2026-12-01 09:00:00');

COMMIT;

-- 6. Đối chiếu
-- 6a. Còn đúng 2 chương trình, mỗi chương trình đủ 3 phần
SELECT g.`code`, g.`name`, g.`start_at`, g.`end_at`, g.`status`,
       (SELECT COUNT(*) FROM `promotion` p WHERE p.`program_id` = g.`id` AND p.`scope` <> 'ORDER') AS giam_san_pham,
       (SELECT COUNT(*) FROM `promotion` p WHERE p.`program_id` = g.`id` AND p.`scope` = 'ORDER') AS giam_hoa_don,
       (SELECT COUNT(*) FROM `voucher` v WHERE v.`program_id` = g.`id`) AS voucher
FROM `promotion_program` g
ORDER BY g.`start_at`;

-- 6b. Lượt đã dùng của voucher khớp lịch sử dùng mã (rỗng là đúng)
SELECT v.`code`, v.`used_count`, COUNT(u.`id`) AS so_lan_dung
FROM `voucher` v LEFT JOIN `voucher_usage` u ON u.`voucher_id` = v.`id`
GROUP BY v.`id`, v.`code`, v.`used_count`
HAVING v.`used_count` <> COUNT(u.`id`);
