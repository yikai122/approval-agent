-- V35 删除旧单据表（数据已迁入 order_po_* / order_exp_*）
-- 运行态对旧单据的外键由 cascade 一并移除，V37 会删除残留列
drop table if exists order_item cascade;
drop table if exists order_header_change cascade;
drop table if exists order_header cascade;
