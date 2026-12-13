-- V34 把旧单据数据按 order_type 拆到新表（保留原 id，便于流程/审计引用）
-- 顺序：头 → 修订 → 明细；金额从当前修订回填到头

-- ============ 采购：头 ============
insert into order_po_header (
    id, uuid, created_time, updated_time, deleted_time, is_deleted, created_id, updated_id, deleted_id,
    order_no, order_type, document_status, status, revision_no, applicant_id, applicant_name,
    dept_id, dept_name, current_revision_id, current_step, total_steps, current_node_code,
    current_approver_id, currency, amount_ex_tax, tax_amount, amount_total,
    submitted_at, finished_at, close_reason
)
select h.id, h.uuid, h.created_time, h.updated_time, h.deleted_time, h.is_deleted,
       h.created_id, h.updated_id, h.deleted_id,
       h.order_no, h.order_type, h.document_status, h.status,
       coalesce(rc.change_no, 0), h.applicant_id, h.applicant_name,
       h.dept_id, h.dept_name, null, h.current_step, h.total_steps, null,
       h.current_approver_id,
       coalesce(rc.currency, 'CNY'), coalesce(rc.amount_ex_tax, 0), coalesce(rc.tax_amount, 0),
       coalesce(rc.total_amount, 0), h.submitted_at, h.finished_at, null
from order_header h
left join order_header_change rc on rc.id = h.current_change_id
where h.order_type = 'PURCHASE'
order by h.id;

-- ============ 采购：修订 ============
insert into order_po_revision (
    id, uuid, created_time, updated_time, deleted_time, is_deleted, created_id, updated_id, deleted_id,
    header_id, revision_no, dept_id, dept_name, title, reason, invoice_no, invoice_date,
    currency, total_amount, amount_ex_tax, tax_amount, budget_id, cost_center, project_code,
    payment_method, urgency, attachment_count, related_order_no,
    vendor_id, vendor_name, purchase_mode, expect_arrival_date, contract_no, payment_terms,
    business_fields, is_synthetic, dataset_version, submitted_at
)
select c.id, c.uuid, c.created_time, c.updated_time, c.deleted_time, c.is_deleted,
       c.created_id, c.updated_id, c.deleted_id,
       c.order_id, c.change_no, c.dept_id, c.dept_name, c.title, c.reason, c.invoice_no, c.invoice_date,
       c.currency, c.total_amount, c.amount_ex_tax, c.tax_amount, c.budget_id, c.cost_center, c.project_code,
       c.payment_method, c.urgency, c.attachment_count, c.related_order_no,
       c.vendor_id, c.vendor_name, c.purchase_mode, c.expect_arrival_date, c.contract_no, c.payment_terms,
       c.business_fields, c.is_synthetic, c.dataset_version, c.submitted_at
from order_header_change c
join order_header h on h.id = c.order_id
where h.order_type = 'PURCHASE'
order by c.id;

-- ============ 采购：明细 ============
insert into order_po_line (
    id, uuid, created_time, updated_time, deleted_time, is_deleted, created_id, updated_id, deleted_id,
    header_id, revision_id, seq_no, item_type, item_name, description,
    quantity, unit, unit_price, spec, category_code, material_code, tax_rate,
    amount_ex_tax, tax_amount, discount_amount, amount, asset_flag, business_fields
)
select l.id, l.uuid, l.created_time, l.updated_time, l.deleted_time, l.is_deleted,
       l.created_id, l.updated_id, l.deleted_id,
       r.header_id, l.change_id, l.seq_no, l.item_type, l.item_name, l.description,
       l.quantity, l.unit, l.unit_price, l.spec, l.category_code, l.material_code, l.tax_rate,
       l.amount_ex_tax, l.tax_amount, l.discount_amount, l.amount, l.asset_flag, l.business_fields
from order_item l
join order_po_revision r on r.id = l.change_id
order by l.id;

-- ============ 报销：头 ============
insert into order_exp_header (
    id, uuid, created_time, updated_time, deleted_time, is_deleted, created_id, updated_id, deleted_id,
    order_no, order_type, document_status, status, revision_no, applicant_id, applicant_name,
    dept_id, dept_name, current_revision_id, current_step, total_steps, current_node_code,
    current_approver_id, currency, amount_ex_tax, tax_amount, amount_total,
    submitted_at, finished_at, close_reason
)
select h.id, h.uuid, h.created_time, h.updated_time, h.deleted_time, h.is_deleted,
       h.created_id, h.updated_id, h.deleted_id,
       h.order_no, h.order_type, h.document_status, h.status,
       coalesce(rc.change_no, 0), h.applicant_id, h.applicant_name,
       h.dept_id, h.dept_name, null, h.current_step, h.total_steps, null,
       h.current_approver_id,
       coalesce(rc.currency, 'CNY'), coalesce(rc.amount_ex_tax, 0), coalesce(rc.tax_amount, 0),
       coalesce(rc.total_amount, 0), h.submitted_at, h.finished_at, null
from order_header h
left join order_header_change rc on rc.id = h.current_change_id
where h.order_type = 'EXPENSE_REIMBURSEMENT'
order by h.id;

-- ============ 报销：修订 ============
insert into order_exp_revision (
    id, uuid, created_time, updated_time, deleted_time, is_deleted, created_id, updated_id, deleted_id,
    header_id, revision_no, dept_id, dept_name, title, reason, invoice_no, invoice_date,
    currency, total_amount, amount_ex_tax, tax_amount, budget_id, cost_center, project_code,
    payment_method, urgency, attachment_count, related_order_no,
    expense_category, expense_date, payee_name, payee_account, reimbursement_type, loan_offset_amount,
    business_fields, is_synthetic, dataset_version, submitted_at
)
select c.id, c.uuid, c.created_time, c.updated_time, c.deleted_time, c.is_deleted,
       c.created_id, c.updated_id, c.deleted_id,
       c.order_id, c.change_no, c.dept_id, c.dept_name, c.title, c.reason, c.invoice_no, c.invoice_date,
       c.currency, c.total_amount, c.amount_ex_tax, c.tax_amount, c.budget_id, c.cost_center, c.project_code,
       c.payment_method, c.urgency, c.attachment_count, c.related_order_no,
       c.expense_category, c.expense_date, c.payee_name, c.payee_account, c.reimbursement_type, c.loan_offset_amount,
       c.business_fields, c.is_synthetic, c.dataset_version, c.submitted_at
from order_header_change c
join order_header h on h.id = c.order_id
where h.order_type = 'EXPENSE_REIMBURSEMENT'
order by c.id;

-- 修订写入后再回填当前修订（避免头 → 修订的外键顺序问题）
update order_po_header h
set current_revision_id = oh.current_change_id
from order_header oh
where oh.id = h.id and oh.order_type = 'PURCHASE';

update order_exp_header h
set current_revision_id = oh.current_change_id
from order_header oh
where oh.id = h.id and oh.order_type = 'EXPENSE_REIMBURSEMENT';

-- ============ 报销：明细 ============
insert into order_exp_line (
    id, uuid, created_time, updated_time, deleted_time, is_deleted, created_id, updated_id, deleted_id,
    header_id, revision_id, seq_no, item_type, item_name, description,
    quantity, unit, unit_price, category_code, expense_date, tax_rate,
    amount_ex_tax, tax_amount, discount_amount, amount, business_fields
)
select l.id, l.uuid, l.created_time, l.updated_time, l.deleted_time, l.is_deleted,
       l.created_id, l.updated_id, l.deleted_id,
       r.header_id, l.change_id, l.seq_no, l.item_type, l.item_name, l.description,
       l.quantity, l.unit, l.unit_price, l.category_code, l.expense_date, l.tax_rate,
       l.amount_ex_tax, l.tax_amount, l.discount_amount, l.amount, l.business_fields
from order_item l
join order_exp_revision r on r.id = l.change_id
order by l.id;

-- ============ 重置自增序列（显式插入过 id） ============
select setval(pg_get_serial_sequence('order_po_header', 'id'), greatest((select coalesce(max(id), 1) from order_po_header), 1));
select setval(pg_get_serial_sequence('order_po_revision', 'id'), greatest((select coalesce(max(id), 1) from order_po_revision), 1));
select setval(pg_get_serial_sequence('order_po_line', 'id'), greatest((select coalesce(max(id), 1) from order_po_line), 1));
select setval(pg_get_serial_sequence('order_exp_header', 'id'), greatest((select coalesce(max(id), 1) from order_exp_header), 1));
select setval(pg_get_serial_sequence('order_exp_revision', 'id'), greatest((select coalesce(max(id), 1) from order_exp_revision), 1));
select setval(pg_get_serial_sequence('order_exp_line', 'id'), greatest((select coalesce(max(id), 1) from order_exp_line), 1));
