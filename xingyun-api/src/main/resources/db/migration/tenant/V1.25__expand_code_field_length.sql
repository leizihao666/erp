-- 扩大商品相关表的 code 字段长度，支持 AI 自动生成的较长编号
ALTER TABLE `base_data_product` MODIFY COLUMN `code` varchar(50) NULL DEFAULT NULL COMMENT '商品编号';
ALTER TABLE `base_data_product_sku` MODIFY COLUMN `code` varchar(50) NOT NULL COMMENT 'SKU编号';
ALTER TABLE `base_data_product_sku_code` MODIFY COLUMN `code` varchar(50) NOT NULL COMMENT '编号';
ALTER TABLE `base_data_product_brand` MODIFY COLUMN `code` varchar(50) NOT NULL COMMENT '编号';
ALTER TABLE `base_data_product_category` MODIFY COLUMN `code` varchar(50) NOT NULL COMMENT '编号';
