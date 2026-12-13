-- 单据业务字段补齐：通用字段（T1）+ 类型专属字段（T2）
--
-- 背景：两张单据原先只有 标题/事由/发票号 与 名称/说明/数量/单价，审批侧缺少供应商、预算、
--       费用类别、税率、单位、到货日期等关键判据，Agent 与人工都无从判断业务合理性。
--
-- 原则：
--   1. 只加列、不改既有列语义，已发布的迁移不改；
--   2. 单据头内容属于修订快照，新列加在 order_header_change，不加 order_header；
--   3. 暂存（DRAFT）允许半成品，按单据类型的必填集合由服务层在提交时校验；
--      DB 只做「值域」与「金额自洽」约束，不做按类型的必填约束；
--   4. 真差异、低频字段仍走 business_fields jsonb，本迁移只收高频且需要校验/查询/展示的字段。

-- ============================================================
-- 一、order_header_change：单据头
-- ============================================================

-- T1 通用：两类单据都会用到的信息
alter table order_header_change
    add column dept_name          varchar(64),                 -- 申请部门名称快照（已有 dept_id，缺快照）
    add column budget_id          bigint,                       -- 预算归属 → approval_ref_budget.id
    add column cost_center        varchar(64),                  -- 成本中心/费用归口
    add column project_code       varchar(64),                  -- 项目号
    add column payment_method     varchar(32),                  -- 付款方式
    add column amount_ex_tax      numeric(18, 2) not null default 0,  -- 不含税金额（明细汇总）
    add column tax_amount         numeric(18, 2) not null default 0,  -- 税额（明细汇总）
    add column urgency            varchar(16)    not null default 'NORMAL', -- 紧急程度
    add column attachment_count   smallint       not null default 0,  -- 附件数量
    add column related_order_no   varchar(64);                  -- 关联单号（合同号/借款单号）

-- T2 采购专属
alter table order_header_change
    add column vendor_name         varchar(255),                -- 供应商名称快照（vendor_id 由 V16 加入）
    add column purchase_mode       varchar(32),                 -- 采购方式
    add column expect_arrival_date date,                        -- 期望到货日期
    add column contract_no         varchar(64),                 -- 合同号
    add column payment_terms       varchar(64);                 -- 付款账期，如「月结30天」

-- T2 费用报销专属
alter table order_header_change
    add column expense_category    varchar(32),                 -- 费用类别
    add column expense_date        date,                        -- 费用发生日期
    add column payee_name          varchar(64),                 -- 收款人
    add column payee_account       varchar(64),                 -- 收款账号（对外接口只返回脱敏值）
    add column reimbursement_type  varchar(16),                 -- 对公/对私
    add column loan_offset_amount  numeric(18, 2) not null default 0; -- 借款冲销金额

-- 存量行回填：历史单据没有税额概念，不含税金额等于总额、税额为 0。
-- 注意：check 约束对全表生效（含软删行），所以这里不能只回填 is_deleted = false 的行，
-- 否则软删行（amount_ex_tax 还是默认 0）会让后面的 ck_order_header_change_amount_total 建不起来。
update order_header_change
   set amount_ex_tax = total_amount,
       tax_amount    = 0;

-- 引用与值域约束
alter table order_header_change
    add constraint fk_order_header_change_budget_id
        foreign key (budget_id) references approval_ref_budget (id) on delete set null,
    add constraint ck_order_header_change_payment_method
        check (payment_method is null or payment_method in ('TRANSFER', 'CHECK', 'CASH', 'MONTHLY', 'PREPAY', 'OTHER')),
    add constraint ck_order_header_change_urgency
        check (urgency in ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
    add constraint ck_order_header_change_purchase_mode
        check (purchase_mode is null or purchase_mode in ('DIRECT', 'INQUIRY', 'TENDER', 'FRAMEWORK')),
    add constraint ck_order_header_change_expense_category
        check (expense_category is null or expense_category in ('TRAVEL', 'OFFICE', 'ENTERTAIN', 'TRANSPORT', 'OTHER')),
    add constraint ck_order_header_change_reimbursement_type
        check (reimbursement_type is null or reimbursement_type in ('PUBLIC', 'PRIVATE')),
    add constraint ck_order_header_change_amount_total
        check (amount_ex_tax + tax_amount = total_amount),
    add constraint ck_order_header_change_non_negative
        check (amount_ex_tax >= 0 and tax_amount >= 0
               and loan_offset_amount >= 0 and attachment_count >= 0);

-- 审批与报表会按供应商、预算、费用类别过滤
create index ix_order_header_change_budget on order_header_change (budget_id) where is_deleted = false;
create index ix_order_header_change_expense on order_header_change (expense_category, expense_date) where is_deleted = false;

-- ============================================================
-- 二、order_item：单据体
-- ============================================================

-- T1 通用
alter table order_item
    add column unit            varchar(16),                     -- 计量单位（原先只有数字，没有单位）
    add column spec            varchar(255),                    -- 规格型号
    add column category_code   varchar(64),                     -- 物料类目 / 费用科目
    add column tax_rate        numeric(6, 4) not null default 0,    -- 税率，0.13 表示 13%
    add column amount_ex_tax   numeric(18, 2) not null default 0,   -- 不含税金额 = 数量 × 不含税单价 - 折扣
    add column tax_amount      numeric(18, 2) not null default 0,   -- 税额 = 不含税金额 × 税率
    add column discount_amount numeric(18, 2) not null default 0;   -- 折扣金额（按不含税口径扣减）

-- T2 采购专属行字段
alter table order_item
    add column material_code   varchar(64),                     -- 物料编码
    add column asset_flag      boolean not null default false;  -- 是否固定资产

-- T2 费用报销专属行字段：一张报销单可以包含多天、多类费用
alter table order_item
    add column expense_date    date;                            -- 行级费用发生日期

-- 存量行回填：历史行没有折扣与税额，不含税金额等于行金额（同样覆盖软删行，理由同上）
update order_item
   set amount_ex_tax = amount,
       tax_amount    = 0;

alter table order_item
    add constraint ck_order_item_tax_rate
        check (tax_rate >= 0 and tax_rate < 1),
    add constraint ck_order_item_amount_total
        check (amount_ex_tax + tax_amount = amount),
    add constraint ck_order_item_non_negative
        check (amount >= 0 and amount_ex_tax >= 0 and tax_amount >= 0 and discount_amount >= 0);

create index ix_order_item_category on order_item (category_code) where is_deleted = false;

comment on column order_header_change.payee_account is '收款账号：接口一律脱敏返回，日志禁止记录';
comment on column order_header_change.vendor_name is '供应商名称快照：参考数据会改名/停用，审批留痕不能依赖 join';
comment on column order_item.tax_rate is '税率：0.13 表示 13%；unit_price 为不含税单价，tax_amount = amount_ex_tax × tax_rate，amount = amount_ex_tax + tax_amount';
