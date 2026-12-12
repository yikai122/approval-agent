package com.approval.approval.service;

import com.approval.approval.dto.OrderCreateRequest;
import com.approval.approval.dto.OrderItemRequest;
import com.approval.approval.entity.OrderHeader;
import com.approval.approval.entity.OrderHeaderChange;
import com.approval.approval.entity.OrderItem;
import com.approval.approval.mapper.OrderHeaderChangeMapper;
import com.approval.approval.mapper.OrderHeaderMapper;
import com.approval.approval.mapper.OrderItemMapper;
import com.approval.common.BusinessException;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysUser;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 单据文档层：order_header / order_header_change / order_item 的唯一读写方。
 * 只负责单据事实，不感知流程实例；流程由 {@link com.approval.workflow.service.WorkflowRuntimeService} 处理。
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

    private final OrderHeaderMapper orderMapper;
    private final OrderHeaderChangeMapper changeMapper;
    private final OrderItemMapper itemMapper;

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

        OrderHeaderChange change = createChange(order.getId(), department, body, now);
        order.setCurrentChangeId(change.getId());
        orderMapper.updateById(order);
        return order;
    }

    /**
     * 暂存：建单据头（DRAFT/DRAFT）与首版修订，不触达流程。
     */
    public OrderHeader createDraft(SysUser user, SysDepartment department, OrderCreateRequest body,
                                   OffsetDateTime now) {
        OrderHeader order = newHeader(user, department, body, STATUS_DRAFT, DOC_DRAFT, now);
        order.setCurrentStep(0);
        order.setTotalSteps(0);
        orderMapper.insert(order);

        OrderHeaderChange change = createChange(order.getId(), department, body, now);
        order.setCurrentChangeId(change.getId());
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
            change = createChange(order.getId(), department, body, now);
            order.setCurrentChangeId(change.getId());
            orderMapper.updateById(order);
            return;
        }

        List<ItemDraft> drafts = normalizeItems(body);
        change.setTitle(body.title());
        change.setReason(body.reason());
        change.setInvoiceNo(body.invoiceNo());
        change.setTotalAmount(total(drafts));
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

    private OrderHeaderChange createChange(Long orderId, SysDepartment department,
                                          OrderCreateRequest body, OffsetDateTime now) {
        List<ItemDraft> drafts = normalizeItems(body);
        OrderHeaderChange change = new OrderHeaderChange();
        change.setOrderId(orderId);
        change.setChangeNo(1);
        change.setDeptId(department == null ? null : department.getId());
        change.setTitle(body.title());
        change.setInvoiceNo(body.invoiceNo());
        change.setCurrency("CNY");
        change.setTotalAmount(total(drafts));
        change.setReason(body.reason());
        change.setIsSynthetic(true);
        change.setSubmittedAt(now);
        changeMapper.insert(change);
        insertItems(change.getId(), body.orderType(), drafts);
        return change;
    }

    private void insertItems(Long changeId, String orderType, List<ItemDraft> drafts) {
        int seqNo = 1;
        for (ItemDraft draft : drafts) {
            OrderItem item = new OrderItem();
            item.setChangeId(changeId);
            item.setSeqNo(seqNo++);
            item.setItemType("PURCHASE".equals(orderType) ? "PURCHASE_ITEM" : "EXPENSE_ITEM");
            item.setItemName(draft.itemName());
            item.setDescription(draft.description());
            item.setQuantity(draft.quantity());
            item.setUnitPrice(draft.unitPrice());
            item.setAmount(draft.amount());
            itemMapper.insert(item);
        }
    }

    private List<ItemDraft> normalizeItems(OrderCreateRequest body) {
        if (body.items() == null || body.items().isEmpty()) {
            throw new BusinessException("请至少填写一条明细");
        }
        List<ItemDraft> drafts = new ArrayList<>();
        for (OrderItemRequest item : body.items()) {
            // 单价按列精度（numeric(18,2)）归一再算金额，避免入库单价与金额不一致
            BigDecimal unitPrice = item.unitPrice() == null
                    ? BigDecimal.ZERO
                    : item.unitPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal amount = item.quantity().multiply(unitPrice)
                    .setScale(2, RoundingMode.HALF_UP);
            drafts.add(new ItemDraft(item.itemName(), item.description(),
                    item.quantity(), unitPrice, amount));
        }
        return drafts;
    }

    private BigDecimal total(List<ItemDraft> drafts) {
        return drafts.stream().map(ItemDraft::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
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
                             BigDecimal unitPrice, BigDecimal amount) {
    }
}
