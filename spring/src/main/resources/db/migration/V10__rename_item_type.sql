-- V9 遗漏：明细类型列随实体改名为 item_type
alter table order_item rename column line_type to item_type;
