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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 单据文档层单元测试：只 mock 三个 mapper，不依赖数据库。
 * 断言口径来自 docs/external/spring/order.md（表结构与三态映射）与 docs/api.md（单据接口）。
 */
@ExtendWith(MockitoExtension.class)
class OrderDocumentServiceTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-13T09:30:00+08:00");

    @Mock
    private OrderHeaderMapper orderMapper;
    @Mock
    private OrderHeaderChangeMapper changeMapper;
    @Mock
    private OrderItemMapper itemMapper;
    @Mock
    private com.approval.reference.mapper.RefVendorMapper vendorMapper;
    @Mock
    private com.approval.reference.mapper.RefBudgetMapper budgetMapper;

    @InjectMocks
    private OrderDocumentService documentService;

    // ---------------------------------------------------------------- createDraft

    @Test
    void createDraftWritesDraftHeaderFirstRevisionAndItems() {
        givenAutoIds();
        SysUser user = user(11L, "zhangsan", "张三", 5L);
        SysDepartment department = department(5L, "技术部");
        OrderCreateRequest body = body("草稿采购单", "PURCHASE",
                item("服务器", "2", "4300"), item("交换机", "1", "800"));

        OrderHeader order = documentService.createDraft(user, department, body, NOW);

        // order_header：DRAFT / DRAFT、step 归零、指向首版修订
        assertThat(order.getStatus()).isEqualTo("DRAFT");
        assertThat(order.getDocumentStatus()).isEqualTo("DRAFT");
        assertThat(order.getCurrentStep()).isZero();
        assertThat(order.getTotalSteps()).isZero();
        assertThat(order.getCurrentApproverId()).isNull();
        assertThat(order.getApplicantId()).isEqualTo(11L);
        assertThat(order.getApplicantName()).isEqualTo("张三");
        assertThat(order.getDeptId()).isEqualTo(5L);
        assertThat(order.getDeptName()).isEqualTo("技术部");
        assertThat(order.getSubmittedAt()).isEqualTo(NOW);
        // 单号由后端生成，形如 SO + yyyyMMddHHmmss + 4 位
        assertThat(order.getOrderNo()).startsWith("SO").hasSize(20);
        assertThat(order.getId()).isEqualTo(100L);
        assertThat(order.getCurrentChangeId()).isEqualTo(200L);

        // order_header_change：首版修订 changeNo=1，总额按明细求和
        ArgumentCaptor<OrderHeaderChange> changeCaptor = ArgumentCaptor.forClass(OrderHeaderChange.class);
        verify(changeMapper).insert(changeCaptor.capture());
        OrderHeaderChange change = changeCaptor.getValue();
        assertThat(change.getOrderId()).isEqualTo(100L);
        assertThat(change.getChangeNo()).isEqualTo(1);
        assertThat(change.getDeptId()).isEqualTo(5L);
        assertThat(change.getTitle()).isEqualTo("草稿采购单");
        assertThat(change.getInvoiceNo()).isEqualTo("FP20261213001");
        assertThat(change.getCurrency()).isEqualTo("CNY");
        assertThat(change.getIsSynthetic()).isTrue();
        assertThat(change.getSubmittedAt()).isEqualTo(NOW);
        assertThat(change.getTotalAmount()).isEqualByComparingTo("9400.00");

        // order_item：seqNo 从 1 起，行金额 = quantity × unitPrice
        List<OrderItem> items = insertedItems(2);
        assertThat(items).extracting(OrderItem::getSeqNo).containsExactly(1, 2);
        assertThat(items).extracting(OrderItem::getChangeId).containsOnly(200L);
        assertThat(items).extracting(OrderItem::getItemType).containsOnly("PURCHASE_ITEM");
        assertThat(items).extracting(OrderItem::getItemName).containsExactly("服务器", "交换机");
        assertThat(items.get(0).getAmount()).isEqualByComparingTo("8600.00");
        assertThat(items.get(1).getAmount()).isEqualByComparingTo("800.00");
        assertThat(items.get(0).getQuantity()).isEqualByComparingTo("2");
        assertThat(items.get(0).getUnitPrice()).isEqualByComparingTo("4300");

        // 单据头先落库拿到 id，再回填 current_change_id
        InOrder inOrder = inOrder(orderMapper, changeMapper);
        inOrder.verify(orderMapper).insert(any(OrderHeader.class));
        inOrder.verify(changeMapper).insert(any(OrderHeaderChange.class));
        inOrder.verify(orderMapper).updateById(order);
    }

    @Test
    void createDraftRoundsLineAmountAndTotalToTwoDecimals() {
        givenAutoIds();
        // 文档口径（order.md §4 第 2 条）：单价先按 numeric(18,2) 归一到 2 位小数，再乘数量得到行金额（HALF_UP）。
        // 35.335 → 归一 35.34 → 3 × 35.34 = 106.02；总额 = 8600.00 + 106.02 = 8706.02（不是 8706.01）。
        OrderCreateRequest body = body("耗材采购", "PURCHASE",
                item("服务器", "2", "4300"),          // 8600.00
                item("耗材", "3", "35.335"));         // 单价先归一 35.34 → 106.02

        OrderHeader order = documentService.createDraft(
                user(11L, "zhangsan", "张三", 5L), department(5L, "技术部"), body, NOW);

        ArgumentCaptor<OrderHeaderChange> changeCaptor = ArgumentCaptor.forClass(OrderHeaderChange.class);
        verify(changeMapper).insert(changeCaptor.capture());
        assertThat(changeCaptor.getValue().getTotalAmount())
                .isEqualByComparingTo(new BigDecimal("8706.02"))
                .isEqualTo(new BigDecimal("8706.02"));

        List<OrderItem> items = insertedItems(2);
        // 入库单价已归一，行金额与 quantity × 归一后单价自洽
        assertThat(items.get(1).getUnitPrice()).isEqualByComparingTo("35.34");
        assertThat(items.get(1).getAmount()).isEqualByComparingTo("106.02");
        assertThat(order.getId()).isEqualTo(100L);
    }

    // ------------------------------------------------------------ createSubmitted

    @Test
    void createSubmittedWritesPendingHeaderStepsAndFirstApprover() {
        givenAutoIds();
        OrderCreateRequest body = body("采购服务器", "PURCHASE",
                item("服务器", "2", "4300"), item("交换机", "1", "800"));

        OrderHeader order = documentService.createSubmitted(
                user(11L, "zhangsan", "张三", 5L), department(5L, "技术部"),
                body, 2, 21L, NOW);

        // 三态映射：提交时 document_status=SUBMITTED、审批结论 PENDING
        assertThat(order.getStatus()).isEqualTo("PENDING");
        assertThat(order.getDocumentStatus()).isEqualTo("SUBMITTED");
        assertThat(order.getCurrentStep()).isEqualTo(1);
        assertThat(order.getTotalSteps()).isEqualTo(2);
        assertThat(order.getCurrentApproverId()).isEqualTo(21L);
        assertThat(order.getSubmittedAt()).isEqualTo(NOW);
        assertThat(order.getCurrentChangeId()).isEqualTo(200L);

        // 提交同样生成首版修订与明细
        ArgumentCaptor<OrderHeaderChange> changeCaptor = ArgumentCaptor.forClass(OrderHeaderChange.class);
        verify(changeMapper).insert(changeCaptor.capture());
        assertThat(changeCaptor.getValue().getChangeNo()).isEqualTo(1);
        assertThat(changeCaptor.getValue().getTotalAmount()).isEqualByComparingTo("9400.00");

        List<OrderItem> items = insertedItems(2);
        assertThat(items).extracting(OrderItem::getSeqNo).containsExactly(1, 2);
        assertThat(items.get(0).getAmount()).isEqualByComparingTo("8600.00");
    }

    // ---------------------------------------------------------------- updateDraft

    /**
     * 收款账号是 PII：详情接口只返回脱敏值，编辑页回存时不能把脱敏串写回去、也不能清空原值。
     * 规则：请求里未提供 payeeAccount 时保留原值。
     */
    @Test
    void updateDraftKeepsPayeeAccountWhenRequestOmitsIt() {
        OrderHeader order = new OrderHeader();
        order.setId(10L);
        order.setOrderType("EXPENSE_REIMBURSEMENT");
        order.setStatus("DRAFT");
        order.setCurrentChangeId(20L);

        OrderHeaderChange change = new OrderHeaderChange();
        change.setId(20L);
        change.setOrderId(10L);
        change.setChangeNo(1);
        change.setTitle("报销草稿");
        change.setTotalAmount(new BigDecimal("35.50"));
        change.setPayeeAccount("6222020200112233445");
        when(changeMapper.selectById(20L)).thenReturn(change);

        OrderCreateRequest body = new OrderCreateRequest("报销草稿 v2", "EXPENSE_REIMBURSEMENT",
                null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                "TRAVEL", java.time.LocalDate.of(2026, 12, 10), "张三", null, null, null, null,
                List.of(item("打车", "1", "35.5")));
        documentService.updateDraft(order, department(5L, "技术部"), body, NOW);

        assertThat(change.getPayeeAccount())
                .as("未传收款账号时必须保留库里原值，不能被脱敏串或空值覆盖")
                .isEqualTo("6222020200112233445");
    }

    @Test
    void updateDraftRecomputesTotalAndReplacesAllItems() {
        OrderHeader order = new OrderHeader();
        order.setId(10L);
        order.setOrderType("PURCHASE");
        order.setStatus("DRAFT");
        order.setDocumentStatus("DRAFT");
        order.setCurrentChangeId(20L);

        OrderHeaderChange change = new OrderHeaderChange();
        change.setId(20L);
        change.setOrderId(10L);
        change.setChangeNo(1);
        change.setTitle("暂存采购单");
        change.setTotalAmount(new BigDecimal("9400.00"));
        when(changeMapper.selectById(20L)).thenReturn(change);

        // 旧明细 2 行，新明细 2 行：整版替换后仍应只有 2 行（不是 4 行），并重算总额
        OrderCreateRequest body = body("差旅报销 v2", "EXPENSE_REIMBURSEMENT",
                item("高铁票", "2", "553.5"), item("住宿", "3", "420"));
        documentService.updateDraft(order, department(5L, "技术部"), body, NOW);

        assertThat(order.getOrderType()).isEqualTo("EXPENSE_REIMBURSEMENT");
        assertThat(change.getTitle()).isEqualTo("差旅报销 v2");
        assertThat(change.getTotalAmount()).isEqualByComparingTo("2367.00"); // 1107.00 + 1260.00

        // 先物理删除旧行再插入：逻辑删除会撞 (change_id, seq_no) 唯一键
        InOrder inOrder = inOrder(itemMapper);
        inOrder.verify(itemMapper).deleteByChangeId(20L);
        inOrder.verify(itemMapper, times(2)).insert(any(OrderItem.class));
        verify(itemMapper, times(1)).deleteByChangeId(20L);
        verify(itemMapper, times(2)).insert(any(OrderItem.class));

        List<OrderItem> items = insertedItems(2);
        assertThat(items).extracting(OrderItem::getSeqNo).containsExactly(1, 2);
        assertThat(items).extracting(OrderItem::getItemType).containsOnly("EXPENSE_ITEM");
        assertThat(items.get(0).getAmount()).isEqualByComparingTo("1107.00");
        assertThat(items.get(1).getAmount()).isEqualByComparingTo("1260.00");

        // 修改暂存不新增修订，仍指向同一 change
        verify(changeMapper).updateById(change);
        verify(changeMapper, never()).insert(any(OrderHeaderChange.class));
        assertThat(order.getCurrentChangeId()).isEqualTo(20L);
    }

    // ------------------------------------------------------------- requirePending

    @Test
    void requirePendingReturnsOrderInPendingState() {
        OrderHeader pending = new OrderHeader();
        pending.setId(5L);
        pending.setStatus("PENDING");
        when(orderMapper.selectById(5L)).thenReturn(pending);

        assertThat(documentService.requirePending(5L)).isSameAs(pending);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DRAFT", "APPROVED", "REJECTED", "WITHDRAWN"})
    void requirePendingRejectsOrderOutsideApproval(String status) {
        OrderHeader order = new OrderHeader();
        order.setId(5L);
        order.setStatus(status);
        when(orderMapper.selectById(5L)).thenReturn(order);

        assertThatThrownBy(() -> documentService.requirePending(5L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("单据不在审批中");
    }

    @Test
    void requirePendingReportsMissingOrderAsNotFound() {
        when(orderMapper.selectById(5L)).thenReturn(null);

        assertThatThrownBy(() -> documentService.requirePending(5L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND))
                .hasMessageContaining("单据不存在");
    }

    // ---------------------------------------------------------------- 明细为空

    @Test
    void createDraftRejectsEmptyItems() {
        OrderCreateRequest body = body("空明细", "PURCHASE");

        assertThatThrownBy(() -> documentService.createDraft(
                user(11L, "zhangsan", "张三", 5L), department(5L, "技术部"), body, NOW))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("请至少填写一条明细");

        verify(itemMapper, never()).insert(any(OrderItem.class));
        verify(changeMapper, never()).insert(any(OrderHeaderChange.class));
    }

    @Test
    void createDraftRejectsNullItems() {
        OrderCreateRequest body = new OrderCreateRequest("空明细", "PURCHASE", null, null, null,
                null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null);

        assertThatThrownBy(() -> documentService.createDraft(
                user(11L, "zhangsan", "张三", 5L), department(5L, "技术部"), body, NOW))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("请至少填写一条明细");

        verify(itemMapper, never()).insert(any(OrderItem.class));
    }

    @Test
    void createSubmittedRejectsEmptyItems() {
        OrderCreateRequest body = body("空明细", "PURCHASE");

        assertThatThrownBy(() -> documentService.createSubmitted(
                user(11L, "zhangsan", "张三", 5L), department(5L, "技术部"), body, 2, 21L, NOW))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("请至少填写一条明细");

        verify(itemMapper, never()).insert(any(OrderItem.class));
        verify(changeMapper, never()).insert(any(OrderHeaderChange.class));
    }

    @Test
    void updateDraftRejectsEmptyItems() {
        OrderHeader order = new OrderHeader();
        order.setId(10L);
        order.setStatus("DRAFT");
        order.setCurrentChangeId(20L);
        OrderHeaderChange change = new OrderHeaderChange();
        change.setId(20L);
        change.setTotalAmount(new BigDecimal("9400.00"));
        when(changeMapper.selectById(20L)).thenReturn(change);

        assertThatThrownBy(() -> documentService.updateDraft(
                order, department(5L, "技术部"), body("空明细", "PURCHASE"), NOW))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("请至少填写一条明细");

        // 校验失败时不能把旧明细删掉
        verify(itemMapper, never()).deleteByChangeId(anyLong());
        verify(itemMapper, never()).insert(any(OrderItem.class));
        verify(changeMapper, never()).updateById(any(OrderHeaderChange.class));
        assertThat(change.getTotalAmount()).isEqualByComparingTo("9400.00");
    }

    // ------------------------------------------------------------------- 辅助

    /**
     * 模拟数据库自增主键：单号 100、修订 200、明细不关心 id。
     */
    private void givenAutoIds() {
        doAnswer(invocation -> {
            invocation.getArgument(0, OrderHeader.class).setId(100L);
            return 1;
        }).when(orderMapper).insert(any(OrderHeader.class));
        doAnswer(invocation -> {
            invocation.getArgument(0, OrderHeaderChange.class).setId(200L);
            return 1;
        }).when(changeMapper).insert(any(OrderHeaderChange.class));
    }

    private List<OrderItem> insertedItems(int expected) {
        ArgumentCaptor<OrderItem> captor = ArgumentCaptor.forClass(OrderItem.class);
        verify(itemMapper, times(expected)).insert(captor.capture());
        return captor.getAllValues();
    }

    private static OrderCreateRequest body(String title, String orderType, OrderItemRequest... items) {
        // V17 起：采购单提交要求期望到货日期，明细要求计量单位；这里统一给默认值
        return new OrderCreateRequest(title, orderType, "机房扩容", "FP20261213001", null,
                null, null, null, null, null, null, null, null,
                java.time.LocalDate.of(2026, 12, 31), null, null, null, null, null, null, null, null, null,
                List.of(items));
    }

    private static OrderItemRequest item(String name, String quantity, String unitPrice) {
        return new OrderItemRequest(name, null, new BigDecimal(quantity), new BigDecimal(unitPrice),
                "台", null, null, null, null, null, null, null);
    }

    private static SysUser user(long id, String username, String nickname, Long deptId) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setUsername(username);
        user.setNickname(nickname);
        user.setDeptId(deptId);
        return user;
    }

    private static SysDepartment department(long id, String name) {
        SysDepartment department = new SysDepartment();
        department.setId(id);
        department.setName(name);
        return department;
    }
}
