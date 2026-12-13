package com.approval.approval.service;

import com.approval.approval.dto.OrderCreateRequest;
import com.approval.approval.dto.OrderItemRequest;
import com.approval.approval.entity.OrderHeader;
import com.approval.approval.entity.OrderHeaderChange;
import com.approval.approval.entity.OrderItem;
import com.approval.approval.mapper.OrderHeaderChangeMapper;
import com.approval.approval.mapper.OrderHeaderMapper;
import com.approval.approval.mapper.OrderItemMapper;
import com.approval.reference.entity.RefBudget;
import com.approval.reference.entity.RefVendor;
import com.approval.reference.mapper.RefBudgetMapper;
import com.approval.reference.mapper.RefVendorMapper;
import com.approval.common.BusinessException;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysUser;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 单据文档层：order_header / order_header_change / order_item 的唯一读写方。
 * 只负责单据事实，不感知流程实例；流程由 {@link com.approval.workflow.service.WorkflowRuntimeService} 处理。
 *
 * <p>金额口径（ERP 惯例）：单价为不含税单价，行不含税金额 = 数量 × 单价 - 折扣，
 * 行税额 = 不含税金额 × 税率，行价税合计 = 不含税 + 税额；单据头三列由明细汇总，不信任前端。
 */
@Service
@RequiredArgsConstructor
@Transactional
public class OrderDocumentService {

    static final String STATUS_PENDING = "PENDING";
    static final String STATUS_APPROVED = "APPROVED";
    static final String STATUS_REJECTED = "REJECTED";
    static final String STATUS_WITHDRAWN = "WITHDRAWN";
    static final String STATUS_DRAFT = "DRAFT";

    static final String DOC_DRAFT = "DRAFT";
    static final String DOC_SUBMITTED = "SUBMITTED";

    static final String ORDER_TYPE_PURCHASE = "PURCHASE";
    static final String ORDER_TYPE_EXPENSE = "EXPENSE_REIMBURSEMENT";

    private static final String URGENCY_DEFAULT = "NORMAL";
    private static final Set<String> URGENCIES = Set.of("LOW", "NORMAL", "HIGH", "URGENT");
    private static final Set<String> PAYMENT_METHODS =
            Set.of("TRANSFER", "CHECK", "CASH", "MONTHLY", "PREPAY", "OTHER");
    private static final Set<String> PURCHASE_MODES = Set.of("DIRECT", "INQUIRY", "TENDER", "FRAMEWORK");
    private static final Set<String> EXPENSE_CATEGORIES =
            Set.of("TRAVEL", "OFFICE", "ENTERTAIN", "TRANSPORT", "OTHER");
    private static final Set<String> REIMBURSEMENT_TYPES = Set.of("PUBLIC", "PRIVATE");

    private final OrderHeaderMapper orderMapper;
    private final OrderHeaderChangeMapper changeMapper;
    private final OrderItemMapper itemMapper;
    private final RefVendorMapper vendorMapper;
    private final RefBudgetMapper budgetMapper;

    @Transactional(readOnly = true)
    public OrderHeader require(Long id) {
        OrderHeader order = orderMapper.selectById(id);
        if (order == null) {
            throw BusinessException.notFound("单据不存在");
        }
        return order;
    }

    @Transactional(readOnly = true)
    public OrderHeader requirePending(Long id) {
        OrderHeader order = require(id);
        if (!STATUS_PENDING.equals(order.getStatus())) {
            throw new BusinessException("单据不在审批中");
        }
        return order;
    }

    @Transactional(readOnly = true)
    public OrderHeaderChange currentChange(OrderHeader order) {
        if (order.getCurrentChangeId() == null) {
            return null;
        }
        return changeMapper.selectById(order.getCurrentChangeId());
    }

    @Transactional(readOnly = true)
    public List<OrderItem> items(Long changeId) {
        return changeId == null ? List.of() : itemMapper.findByChange(changeId);
    }

    @Transactional(readOnly = true)
    public Map<Long, OrderHeaderChange> latestChanges(List<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, OrderHeaderChange> result = new HashMap<>();
        changeMapper.selectList(Wrappers.lambdaQuery(OrderHeaderChange.class)
                        .in(OrderHeaderChange::getOrderId, orderIds)
                        .orderByDesc(OrderHeaderChange::getChangeNo))
                .forEach(change -> result.putIfAbsent(change.getOrderId(), change));
        return result;
    }

    /**
     * 直接提交：建单据头（PENDING/SUBMITTED）、首版修订与明细，返回带 currentChangeId 的单据头。
     */
    public OrderHeader createSubmitted(SysUser user, SysDepartment department, OrderCreateRequest body,
                                       int totalSteps, Long firstApproverId, OffsetDateTime now) {
        OrderHeader order = newHeader(user, department, body, STATUS_PENDING, DOC_SUBMITTED, now);
        order.setCurrentStep(1);
        order.setTotalSteps(totalSteps);
        order.setCurrentApproverId(firstApproverId);
        orderMapper.insert(order);

        CreatedChange created = createChange(order.getId(), department, body, now);
        order.setCurrentChangeId(created.change().getId());
        orderMapper.updateById(order);

        // 直接提交等同于「暂存 + 提交」，必须满足按类型的必填集合；事务内失败整单回滚
        validateForSubmit(order.getOrderType(), created.change(), created.items());
        return order;    }

    /**
     * 暂存：建单据头（DRAFT/DRAFT）与首版修订，不触达流程，也不做类型必填校验。
     */
    public OrderHeader createDraft(SysUser user, SysDepartment department, OrderCreateRequest body,
                                   OffsetDateTime now) {
        OrderHeader order = newHeader(user, department, body, STATUS_DRAFT, DOC_DRAFT, now);
        order.setCurrentStep(0);
        order.setTotalSteps(0);
        orderMapper.insert(order);

        CreatedChange created = createChange(order.getId(), department, body, now);
        order.setCurrentChangeId(created.change().getId());
        orderMapper.updateById(order);
        return order;
    }

    /**
     * 修改暂存：同步单据类型与当前修订内容，明细整版重建。
     */
    public void updateDraft(OrderHeader order, SysDepartment department, OrderCreateRequest body,
                            OffsetDateTime now) {
        order.setOrderType(body.orderType());
        orderMapper.updateById(order);

        OrderHeaderChange change = currentChange(order);
        if (change == null) {
            change = createChange(order.getId(), department, body, now).change();
            order.setCurrentChangeId(change.getId());
            orderMapper.updateById(order);
            return;
        }

        List<ItemDraft> drafts = normalizeItems(body);
        applyHeader(change, department, body, drafts, now);
        changeMapper.updateById(change);

        itemMapper.deleteByChangeId(change.getId());
        insertItems(change.getId(), body.orderType(), drafts);
    }

    /**
     * 暂存提交：只更新单据头的提交标记，流程实例由上层创建。
     */
    public void markSubmitted(OrderHeader order, int totalSteps, Long firstApproverId, OffsetDateTime now) {
        order.setStatus(STATUS_PENDING);
        order.setDocumentStatus(DOC_SUBMITTED);
        order.setCurrentStep(1);
        order.setTotalSteps(totalSteps);
        order.setCurrentApproverId(firstApproverId);
        order.setSubmittedAt(now);
        orderMapper.updateById(order);
    }

    public void update(OrderHeader order) {
        orderMapper.updateById(order);
    }

    /**
     * 提交前的按类型必填校验：暂存允许半成品，提交必须齐。
     * 供应商不在必填集合内（参考数据可能尚未导入），但一旦填写就必须是有效引用。
     */
    public void validateForSubmit(String orderType, OrderHeaderChange change, List<OrderItem> items) {
        if (change == null) {
            throw new BusinessException("单据缺少内容");
        }
        if (items.isEmpty()) {
            throw new BusinessException("请至少填写一条明细");
        }
        if (ORDER_TYPE_PURCHASE.equals(orderType)) {
            if (change.getExpectArrivalDate() == null) {
                throw new BusinessException("请填写期望到货日期");
            }
            for (OrderItem item : items) {
                if (!StringUtils.hasText(item.getUnit())) {
                    throw new BusinessException("明细「" + item.getItemName() + "」请填写计量单位");
                }
            }
        } else if (ORDER_TYPE_EXPENSE.equals(orderType)) {
            if (!StringUtils.hasText(change.getExpenseCategory())) {
                throw new BusinessException("请选择费用类别");
            }
            if (change.getExpenseDate() == null) {
                throw new BusinessException("请填写费用发生日期");
            }
            if (!StringUtils.hasText(change.getPayeeName())) {
                throw new BusinessException("请填写收款人");
            }
        }
        BigDecimal loanOffset = change.getLoanOffsetAmount() == null
                ? BigDecimal.ZERO : change.getLoanOffsetAmount();
        if (loanOffset.compareTo(change.getTotalAmount()) > 0) {
            throw new BusinessException("借款冲销金额不能大于单据总额");
        }
    }

    /**
     * 显式清空当前审批人：updateById 会忽略 null 字段，必须用条件更新写 NULL。
     */
    public void clearCurrentApprover(Long orderId) {
        orderMapper.update(null, Wrappers.<OrderHeader>lambdaUpdate()
                .eq(OrderHeader::getId, orderId)
                .set(OrderHeader::getCurrentApproverId, null));
    }

    /**
     * 删除单据及其全部修订与明细；运行态数据由上层先清理。
     */
    public void delete(Long orderId) {
        List<OrderHeaderChange> changes = changeMapper.selectList(
                Wrappers.lambdaQuery(OrderHeaderChange.class).eq(OrderHeaderChange::getOrderId, orderId));
        for (OrderHeaderChange change : changes) {
            itemMapper.deleteByChangeId(change.getId());
        }
        changeMapper.delete(Wrappers.lambdaQuery(OrderHeaderChange.class)
                .eq(OrderHeaderChange::getOrderId, orderId));
        orderMapper.deleteById(orderId);
    }

    private OrderHeader newHeader(SysUser user, SysDepartment department, OrderCreateRequest body,
                                  String status, String documentStatus, OffsetDateTime now) {
        OrderHeader order = new OrderHeader();
        order.setOrderNo(nextOrderNo());
        order.setOrderType(body.orderType());
        order.setDocumentStatus(documentStatus);
        order.setStatus(status);
        order.setApplicantId(user.getId());
        order.setApplicantName(displayName(user));
        order.setDeptId(department == null ? null : department.getId());
        order.setDeptName(department == null ? null : department.getName());
        order.setSubmittedAt(now);
        return order;
    }

    private CreatedChange createChange(Long orderId, SysDepartment department,
                                       OrderCreateRequest body, OffsetDateTime now) {
        List<ItemDraft> drafts = normalizeItems(body);
        OrderHeaderChange change = new OrderHeaderChange();
        change.setOrderId(orderId);
        change.setChangeNo(1);
        applyHeader(change, department, body, drafts, now);
        change.setIsSynthetic(true);
        changeMapper.insert(change);
        List<OrderItem> items = insertItems(change.getId(), body.orderType(), drafts);
        return new CreatedChange(change, items);
    }

    /**
     * 把请求写入修订头（新建与改暂存共用）。金额与快照都在这里统一落值。
     */
    private void applyHeader(OrderHeaderChange change, SysDepartment department,
                             OrderCreateRequest body, List<ItemDraft> drafts, OffsetDateTime now) {
        change.setDeptId(department == null ? null : department.getId());
        change.setDeptName(department == null ? null : department.getName());
        change.setTitle(body.title());
        change.setInvoiceNo(body.invoiceNo());
        change.setInvoiceDate(body.invoiceDate());
        change.setReason(body.reason());
        change.setCurrency("CNY");

        // 通用字段
        change.setBudgetId(requireBudget(body.budgetId()));
        change.setCostCenter(trimToNull(body.costCenter()));
        change.setProjectCode(trimToNull(body.projectCode()));
        change.setPaymentMethod(enumValue(body.paymentMethod(), PAYMENT_METHODS, "付款方式"));
        change.setUrgency(enumValue(body.urgency(), URGENCIES, "紧急程度"));
        change.setAttachmentCount(body.attachmentCount() == null ? 0 : body.attachmentCount());
        if (change.getAttachmentCount() < 0) {
            throw new BusinessException("附件数量不能为负数");
        }
        change.setRelatedOrderNo(trimToNull(body.relatedOrderNo()));

        // 采购专属：供应商名称是快照，只按 id 由服务端解析，不接受前端传入
        change.setVendorId(body.vendorId());
        change.setVendorName(resolveVendorName(body.vendorId()));
        change.setPurchaseMode(enumValue(body.purchaseMode(), PURCHASE_MODES, "采购方式"));
        change.setExpectArrivalDate(body.expectArrivalDate());
        change.setContractNo(trimToNull(body.contractNo()));
        change.setPaymentTerms(trimToNull(body.paymentTerms()));

        // 费用报销专属
        change.setExpenseCategory(enumValue(body.expenseCategory(), EXPENSE_CATEGORIES, "费用类别"));
        change.setExpenseDate(body.expenseDate());
        change.setPayeeName(trimToNull(body.payeeName()));
        // 收款账号是 PII：详情接口只返回脱敏值。请求未提供（或回传的是脱敏串）时保留库里原值，
        // 否则编辑一次就会把完整账号清空或覆盖成「****1234」。
        String payeeAccount = trimToNull(body.payeeAccount());
        if (payeeAccount != null && !payeeAccount.startsWith("****")) {
            change.setPayeeAccount(payeeAccount);
        }
        change.setReimbursementType(enumValue(body.reimbursementType(), REIMBURSEMENT_TYPES, "报销类型"));
        BigDecimal loanOffset = body.loanOffsetAmount() == null
                ? BigDecimal.ZERO : body.loanOffsetAmount().setScale(2, RoundingMode.HALF_UP);
        if (loanOffset.signum() < 0) {
            throw new BusinessException("借款冲销金额不能为负数");
        }
        change.setLoanOffsetAmount(loanOffset);

        change.setAmountExTax(sum(drafts, ItemDraft::amountExTax));
        change.setTaxAmount(sum(drafts, ItemDraft::taxAmount));
        change.setTotalAmount(sum(drafts, ItemDraft::amount));
        change.setSubmittedAt(now);
    }

    private List<OrderItem> insertItems(Long changeId, String orderType, List<ItemDraft> drafts) {
        int seqNo = 1;
        List<OrderItem> inserted = new ArrayList<>();
        for (ItemDraft draft : drafts) {
            OrderItem item = new OrderItem();
            item.setChangeId(changeId);
            item.setSeqNo(seqNo++);
            item.setItemType(ORDER_TYPE_PURCHASE.equals(orderType) ? "PURCHASE_ITEM" : "EXPENSE_ITEM");
            item.setItemName(draft.itemName());
            item.setDescription(draft.description());
            item.setQuantity(draft.quantity());
            item.setUnitPrice(draft.unitPrice());
            item.setUnit(draft.unit());
            item.setSpec(draft.spec());
            item.setCategoryCode(draft.categoryCode());
            item.setMaterialCode(draft.materialCode());
            item.setTaxRate(draft.taxRate());
            item.setDiscountAmount(draft.discount());
            item.setAmountExTax(draft.amountExTax());
            item.setTaxAmount(draft.taxAmount());
            item.setAmount(draft.amount());
            item.setAssetFlag(Boolean.TRUE.equals(draft.assetFlag()));
            item.setExpenseDate(draft.expenseDate());
            itemMapper.insert(item);
            inserted.add(item);
        }
        return inserted;
    }

    private List<ItemDraft> normalizeItems(OrderCreateRequest body) {
        if (body.items() == null || body.items().isEmpty()) {
            throw new BusinessException("请至少填写一条明细");
        }
        List<ItemDraft> drafts = new ArrayList<>();
        for (OrderItemRequest item : body.items()) {
            // 单价按列精度（numeric(18,2)）归一再算金额，避免入库单价与金额口径不一致
            BigDecimal unitPrice = item.unitPrice() == null
                    ? BigDecimal.ZERO
                    : item.unitPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal gross = item.quantity().multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);

            BigDecimal discount = item.discountAmount() == null
                    ? BigDecimal.ZERO
                    : item.discountAmount().setScale(2, RoundingMode.HALF_UP);
            if (discount.signum() < 0) {
                throw new BusinessException("「" + item.itemName() + "」的折扣金额不能为负数");
            }
            if (discount.compareTo(gross) > 0) {
                throw new BusinessException("「" + item.itemName() + "」的折扣金额不能大于金额");
            }

            BigDecimal taxRate = item.taxRate() == null
                    ? BigDecimal.ZERO
                    : item.taxRate().setScale(4, RoundingMode.HALF_UP);
            if (taxRate.signum() < 0 || taxRate.compareTo(BigDecimal.ONE) >= 0) {
                throw new BusinessException("「" + item.itemName() + "」的税率必须在 0 到 1 之间");
            }

            // 不含税金额先扣折扣，税额按不含税金额计算，价税合计 = 两者相加（保证 amount 自洽）
            BigDecimal amountExTax = gross.subtract(discount);
            BigDecimal taxAmount = amountExTax.multiply(taxRate).setScale(2, RoundingMode.HALF_UP);
            BigDecimal amount = amountExTax.add(taxAmount);

            drafts.add(new ItemDraft(
                    item.itemName(),
                    item.description(),
                    item.quantity(),
                    unitPrice,
                    trimToNull(item.unit()),
                    trimToNull(item.spec()),
                    trimToNull(item.categoryCode()),
                    trimToNull(item.materialCode()),
                    taxRate,
                    discount,
                    item.assetFlag(),
                    item.expenseDate(),
                    amountExTax,
                    taxAmount,
                    amount));
        }
        return drafts;
    }

    private BigDecimal sum(List<ItemDraft> drafts,
                           java.util.function.Function<ItemDraft, BigDecimal> getter) {
        return drafts.stream().map(getter)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 供应商引用校验并返回名称快照：参考数据会改名/停用，单据必须留存当时的名字。
     */
    private String resolveVendorName(Long vendorId) {
        if (vendorId == null) {
            return null;
        }
        RefVendor vendor = vendorMapper.selectById(vendorId);
        if (vendor == null || !Integer.valueOf(0).equals(vendor.getStatus())) {
            throw new BusinessException("供应商不存在或已停用");
        }
        return vendor.getName();
    }

    private Long requireBudget(Long budgetId) {
        if (budgetId == null) {
            return null;
        }
        RefBudget budget = budgetMapper.selectById(budgetId);
        if (budget == null || !Integer.valueOf(0).equals(budget.getStatus())) {
            throw new BusinessException("预算不存在或已停用");
        }
        return budgetId;
    }

    private String enumValue(String value, Set<String> allowed, String label) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String normalized = value.trim().toUpperCase();
        if (!allowed.contains(normalized)) {
            throw new BusinessException(label + "不合法：" + value);
        }
        return normalized;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String nextOrderNo() {
        return "SO" + OffsetDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + java.util.UUID.randomUUID().toString().substring(0, 4).toUpperCase();
    }

    private String displayName(SysUser user) {
        return user.getNickname() == null || user.getNickname().isBlank()
                ? user.getUsername() : user.getNickname();
    }

    private record ItemDraft(String itemName, String description, BigDecimal quantity,
                             BigDecimal unitPrice, String unit, String spec, String categoryCode,
                             String materialCode, BigDecimal taxRate, BigDecimal discount,
                             Boolean assetFlag, LocalDate expenseDate, BigDecimal amountExTax,
                             BigDecimal taxAmount, BigDecimal amount) {
    }

    /**
     * 新建修订时一并返回刚插入的明细，避免再查一次库（也便于单元测试）。
     */
    private record CreatedChange(OrderHeaderChange change, List<OrderItem> items) {
    }
}
