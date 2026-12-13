package com.approval;

import com.approval.approval.dto.OrderCreateRequest;
import com.approval.approval.dto.OrderItemRequest;
import com.approval.approval.entity.OrderHeader;
import com.approval.approval.entity.WorkEffort;
import com.approval.approval.entity.WorkEffortPartyAssignment;
import com.approval.approval.mapper.WorkEffortPartyAssignmentMapper;
import com.approval.approval.service.OrderDocumentService;
import com.approval.common.BusinessException;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysUser;
import com.approval.workflow.service.WorkflowDefinitionService.ResolvedFlow;
import com.approval.workflow.service.WorkflowDefinitionService.ResolvedNode;
import com.approval.workflow.service.WorkflowRuntimeService;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * 单据文档层 + 工作流运行层的真实 SQL 测试（H2 / PostgreSQL 模式，独立内存库）。
 * 单元测试用 mock 校验分支，这里校验落库形态与状态机在真实 SQL 下的结果。
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        // 独立内存库：避免与其他测试共用 approval 库时重复执行 schema.sql
        "spring.datasource.url=jdbc:h2:mem:zz_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
class OrderRuntimePersistenceTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-13T09:30:00+08:00");

    @Autowired
    private OrderDocumentService documentService;

    @Autowired
    private WorkflowRuntimeService runtime;

    @Autowired
    private WorkEffortPartyAssignmentMapper assignmentMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanTables() {
        jdbc.update("delete from work_effort_status");
        jdbc.update("delete from work_effort_party_assignment");
        jdbc.update("delete from work_effort_node");
        jdbc.update("delete from work_effort");
        jdbc.update("delete from order_item");
        jdbc.update("delete from order_header_change");
        jdbc.update("delete from order_header");
    }

    // ------------------------------------------------------- 单据文档层真实落库

    @Test
    void draftIsPersistedWithFirstRevisionAndItems() {
        OrderHeader order = documentService.createDraft(
                applicant(), department(),
                body("草稿采购单", "PURCHASE",
                        item("服务器", "2", "4300"), item("交换机", "1", "800")),
                NOW);

        Map<String, Object> header = jdbc.queryForMap("""
                select order_no, order_type, document_status, status, current_step, total_steps,
                       current_change_id, applicant_id, applicant_name, dept_id, dept_name, submitted_at
                  from order_header where id = ?
                """, order.getId());
        assertThat(header.get("order_no")).asString().startsWith("SO").hasSize(20);
        assertThat(header.get("order_type")).isEqualTo("PURCHASE");
        // 三态映射：草稿 document_status=DRAFT、审批结论仍 PENDING 口径下的 DRAFT 单据生命周期
        assertThat(header.get("document_status")).isEqualTo("DRAFT");
        assertThat(header.get("status")).isEqualTo("DRAFT");
        assertThat(intValue(header.get("current_step"))).isZero();
        assertThat(intValue(header.get("total_steps"))).isZero();
        assertThat(header.get("current_change_id")).isNotNull();
        assertThat(longValue(header.get("current_change_id")))
                .isEqualTo(order.getCurrentChangeId());
        assertThat(longValue(header.get("applicant_id"))).isEqualTo(11L);
        assertThat(header.get("applicant_name")).isEqualTo("张三");
        assertThat(longValue(header.get("dept_id"))).isEqualTo(5L);
        assertThat(header.get("dept_name")).isEqualTo("技术部");
        assertThat(header.get("submitted_at")).isNotNull();

        Map<String, Object> change = jdbc.queryForMap("""
                select id, order_id, change_no, dept_id, title, invoice_no, currency,
                       total_amount, reason, is_synthetic, submitted_at
                  from order_header_change where order_id = ?
                """, order.getId());
        assertThat(intValue(change.get("change_no"))).isEqualTo(1);
        assertThat(longValue(change.get("order_id"))).isEqualTo(order.getId());
        assertThat(longValue(change.get("dept_id"))).isEqualTo(5L);
        assertThat(change.get("title")).isEqualTo("草稿采购单");
        assertThat(change.get("invoice_no")).isEqualTo("FP20261213001");
        assertThat(change.get("currency")).isEqualTo("CNY");
        assertThat(change.get("is_synthetic")).isEqualTo(true);
        assertThat(change.get("submitted_at")).isNotNull();
        assertThat((BigDecimal) change.get("total_amount")).isEqualByComparingTo("9400.00");

        List<Map<String, Object>> items = jdbc.queryForList("""
                select seq_no, change_id, item_type, item_name, quantity, unit_price, amount
                  from order_item where change_id = ? order by seq_no
                """, longValue(change.get("id")));
        assertThat(items).hasSize(2);
        assertThat(intValue(items.get(0).get("seq_no"))).isEqualTo(1);
        assertThat(longValue(items.get(0).get("change_id"))).isEqualTo(longValue(change.get("id")));
        assertThat(items.get(0).get("item_type")).isEqualTo("PURCHASE_ITEM");
        assertThat(items.get(0).get("item_name")).isEqualTo("服务器");
        assertThat((BigDecimal) items.get(0).get("quantity")).isEqualByComparingTo("2");
        assertThat((BigDecimal) items.get(0).get("unit_price")).isEqualByComparingTo("4300");
        assertThat((BigDecimal) items.get(0).get("amount")).isEqualByComparingTo("8600.00");
        assertThat(intValue(items.get(1).get("seq_no"))).isEqualTo(2);
        assertThat((BigDecimal) items.get(1).get("amount")).isEqualByComparingTo("800.00");
    }

    @Test
    void draftUpdateReplacesItemsAndRecomputesTotal() {
        OrderHeader order = documentService.createDraft(
                applicant(), department(),
                body("暂存采购单", "PURCHASE",
                        item("服务器", "2", "4300"), item("交换机", "1", "800")),
                NOW);
        assertThat(jdbc.queryForObject("select count(*) from order_item where change_id = ?",
                Integer.class, order.getCurrentChangeId())).isEqualTo(2);

        documentService.updateDraft(order, department(),
                body("差旅报销 v2", "EXPENSE_REIMBURSEMENT",
                        item("高铁票", "2", "553.5"), item("住宿", "3", "420")),
                NOW.plusHours(1));

        // 修改暂存只更新当前修订，不新增修订
        assertThat(jdbc.queryForObject("select count(*) from order_header_change where order_id = ?",
                Integer.class, order.getId())).isEqualTo(1);
        Map<String, Object> change = jdbc.queryForMap(
                "select id, title, total_amount from order_header_change where order_id = ?",
                order.getId());
        assertThat(change.get("title")).isEqualTo("差旅报销 v2");
        assertThat((BigDecimal) change.get("total_amount")).isEqualByComparingTo("2367.00");

        // 旧明细被整版替换（不是追加），否则会撞 (change_id, seq_no) 唯一键
        List<Map<String, Object>> items = jdbc.queryForList(
                "select seq_no, item_type, item_name, amount from order_item "
                        + "where change_id = ? order by seq_no", order.getCurrentChangeId());
        assertThat(items).hasSize(2);
        assertThat(intValue(items.get(0).get("seq_no"))).isEqualTo(1);
        assertThat(items.get(0).get("item_name")).isEqualTo("高铁票");
        assertThat(items.get(0).get("item_type")).isEqualTo("EXPENSE_ITEM");
        assertThat(intValue(items.get(1).get("seq_no"))).isEqualTo(2);
        assertThat(items.get(1).get("item_name")).isEqualTo("住宿");

        Map<String, Object> header = jdbc.queryForMap(
                "select order_type, document_status, status from order_header where id = ?",
                order.getId());
        assertThat(header.get("order_type")).isEqualTo("EXPENSE_REIMBURSEMENT");
        assertThat(header.get("document_status")).isEqualTo("DRAFT");
        assertThat(header.get("status")).isEqualTo("DRAFT");
    }

    /**
     * 文档口径（order.md §2.3 / §4 第 2 条）：unit_price / amount 都是 numeric(18,2)，金额由后端按明细重算，
     * 且单价先归一到 2 位小数再乘数量。入参单价超过 2 位（如 35.335 → 35.34）时，
     * 行金额必须等于 quantity × 入库单价（106.02），总额等于各行金额之和（8706.02）。
     */
    @Test
    void unitPriceAndAmountStayConsistentWhenInputExceedsTwoDecimals() {
        OrderHeader order = documentService.createDraft(applicant(), department(),
                body("耗材采购", "PURCHASE",
                        item("服务器", "2", "4300"), item("耗材", "3", "35.335")),
                NOW);

        Map<String, Object> change = jdbc.queryForMap(
                "select id, total_amount from order_header_change where order_id = ?", order.getId());
        List<Map<String, Object>> items = jdbc.queryForList(
                "select seq_no, quantity, unit_price, amount from order_item "
                        + "where change_id = ? order by seq_no", longValue(change.get("id")));
        assertThat(items).hasSize(2);

        BigDecimal expectedFirst = expectedAmount(items.get(0));
        BigDecimal expectedSecond = expectedAmount(items.get(1));
        BigDecimal expectedTotal = expectedFirst.add(expectedSecond).setScale(2, RoundingMode.HALF_UP);

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat((BigDecimal) items.get(1).get("unit_price"))
                .as("unit_price 按 numeric(18,2) 入库")
                .isEqualByComparingTo("35.34");
        softly.assertThat((BigDecimal) items.get(1).get("amount"))
                .as("行金额应等于 quantity × 入库 unit_price = %s", expectedSecond.toPlainString())
                .isEqualByComparingTo(expectedSecond);
        softly.assertThat((BigDecimal) change.get("total_amount"))
                .as("总额应等于各行金额之和 = %s", expectedTotal.toPlainString())
                .isEqualByComparingTo(expectedTotal);
        softly.assertAll();
    }

    /**
     * 正常两位小数单价下，行金额与总额口径必须自洽（回归保护，预期为绿）。
     */
    @Test
    void unitPriceAndAmountStayConsistentForTwoDecimalInput() {
        OrderHeader order = documentService.createDraft(applicant(), department(),
                body("差旅报销", "EXPENSE_REIMBURSEMENT",
                        item("高铁票", "2", "553.5"), item("住宿", "3", "420")),
                NOW);

        Map<String, Object> change = jdbc.queryForMap(
                "select id, total_amount from order_header_change where order_id = ?", order.getId());
        List<Map<String, Object>> items = jdbc.queryForList(
                "select seq_no, quantity, unit_price, amount from order_item "
                        + "where change_id = ? order by seq_no", longValue(change.get("id")));

        assertThat((BigDecimal) items.get(0).get("unit_price")).isEqualByComparingTo("553.50");
        assertThat((BigDecimal) items.get(0).get("amount")).isEqualByComparingTo("1107.00");
        assertThat((BigDecimal) items.get(1).get("amount")).isEqualByComparingTo("1260.00");
        assertThat((BigDecimal) change.get("total_amount")).isEqualByComparingTo("2367.00");
    }

    // ---------------------------------------------------- 工作流运行层真实落库

    @Test
    void startPersistsInstanceNodesAndTasks() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);

        Map<String, Object> header = jdbc.queryForMap("""
                select document_status, status, current_step, total_steps, current_approver_id
                  from order_header where id = ?
                """, order.getId());
        assertThat(header.get("document_status")).isEqualTo("SUBMITTED");
        assertThat(header.get("status")).isEqualTo("PENDING");
        assertThat(intValue(header.get("current_step"))).isEqualTo(1);
        assertThat(intValue(header.get("total_steps"))).isEqualTo(2);
        assertThat(longValue(header.get("current_approver_id"))).isEqualTo(21L);

        Map<String, Object> effort = jdbc.queryForMap("""
                select id, order_id, flow_code, flow_version_no, current_state, current_change_id,
                       current_node_instance_id, current_node_code, round_no, state_version,
                       started_at, closed_at, terminal_reason
                  from work_effort where order_id = ?
                """, order.getId());
        assertThat(effort.get("current_state")).isEqualTo("PENDING");
        assertThat(effort.get("flow_code")).isEqualTo("PURCHASE_DEFAULT");
        assertThat(intValue(effort.get("flow_version_no"))).isEqualTo(1);
        assertThat(longValue(effort.get("current_change_id"))).isEqualTo(order.getCurrentChangeId());
        assertThat(effort.get("current_node_code")).isEqualTo("DEPT_MANAGER");
        assertThat(intValue(effort.get("round_no"))).isEqualTo(1);
        assertThat(intValue(effort.get("state_version"))).isZero();
        assertThat(effort.get("started_at")).isNotNull();
        assertThat(effort.get("closed_at")).isNull();
        assertThat(longValue(effort.get("current_node_instance_id")))
                .isEqualTo(started.firstNode().getId());
        long effortId = longValue(effort.get("id"));
        assertThat(effortId).isEqualTo(started.effort().getId());

        List<Map<String, Object>> nodes = jdbc.queryForList("""
                select id, node_code, node_name, node_type, node_order, change_id, round_no,
                       completion_mode, state, started_at, finished_at
                  from work_effort_node where instance_id = ? order by node_order, id
                """, effortId);
        assertThat(nodes).hasSize(2);
        assertThat(nodes.get(0).get("node_code")).isEqualTo("DEPT_MANAGER");
        assertThat(nodes.get(0).get("node_type")).isEqualTo("MANUAL_APPROVAL");
        assertThat(nodes.get(0).get("completion_mode")).isEqualTo("ANY");
        assertThat(intValue(nodes.get(0).get("node_order"))).isEqualTo(1);
        assertThat(longValue(nodes.get(0).get("change_id"))).isEqualTo(order.getCurrentChangeId());
        assertThat(nodes.get(0).get("state")).isEqualTo("RUNNING");
        assertThat(nodes.get(0).get("started_at")).isNotNull();
        assertThat(nodes.get(0).get("finished_at")).isNull();
        assertThat(nodes.get(1).get("node_code")).isEqualTo("ADMIN");
        assertThat(nodes.get(1).get("state")).isEqualTo("WAITING");
        assertThat(nodes.get(1).get("started_at")).isNull();

        List<Map<String, Object>> tasks = jdbc.queryForList("""
                select node_instance_id, change_id, creation_reason, handoff_summary,
                       round_no, assignee_user_id, assignee_name, status, action_version
                  from work_effort_party_assignment where instance_id = ? order by id
                """, effortId);
        assertThat(tasks).hasSize(2);
        assertThat(longValue(tasks.get(0).get("node_instance_id")))
                .isEqualTo(longValue(nodes.get(0).get("id")));
        assertThat(longValue(tasks.get(0).get("assignee_user_id"))).isEqualTo(21L);
        assertThat(tasks.get(0).get("assignee_name")).isEqualTo("主管");
        assertThat(tasks.get(0).get("creation_reason")).isEqualTo("BASELINE_FALLBACK");
        assertThat(tasks.get(0).get("handoff_summary")).isEqualTo("部门主管→管理员两级审批");
        assertThat(tasks.get(0).get("status")).isEqualTo("PENDING");
        assertThat(intValue(tasks.get(0).get("action_version"))).isZero();
        assertThat(longValue(tasks.get(1).get("assignee_user_id"))).isEqualTo(31L);
        assertThat(tasks.get(1).get("assignee_name")).isEqualTo("admin");
        assertThat(tasks.get(1).get("status")).isEqualTo("PENDING");

        // stepNo 从 1 开始
        assertThat(runtime.stepNo(effortId, longValue(nodes.get(0).get("id")))).isEqualTo(1);
        assertThat(runtime.stepNo(effortId, longValue(nodes.get(1).get("id")))).isEqualTo(2);
    }

    /**
     * 文档口径（workflow-runtime.md §2.2）：work_effort_node.flow_version_id / node_definition_id 均"非空"，
     * 前者是"实例锁定流程版本"的落地点；后者应指向来源 workflow_activity.id。
     */
    @Test
    void nodeInstancesCarryLockedFlowVersionAndDefinitionId() {
        long processId = jdbc.queryForObject("""
                select p.id from workflow_process p
                  join workflow_package k on k.id = p.flow_id
                 where k.code = 'PURCHASE_DEFAULT' and p.status = 'PUBLISHED'
                """, Long.class);
        int versionNo = jdbc.queryForObject(
                "select version_no from workflow_process where id = ?", Integer.class, processId);
        long managerActivityId = activityId(processId, "DEPT_MANAGER");
        long adminActivityId = activityId(processId, "ADMIN");

        OrderHeader order = submittedOrder();
        ResolvedFlow flow = new ResolvedFlow(processId, "PURCHASE_DEFAULT", versionNo, "{}", List.of(
                new ResolvedNode("DEPT_MANAGER", "部门主管", managerActivityId,
                        List.of(user(21L, "manager", "主管"))),
                new ResolvedNode("ADMIN", "系统管理员", adminActivityId,
                        List.of(user(31L, "admin", null)))));
        WorkflowRuntimeService.StartResult started = runtime.start(
                order.getId(), order.getCurrentChangeId(), flow, "部门主管→管理员两级审批", NOW);

        List<Map<String, Object>> nodes = jdbc.queryForList("""
                select node_code, flow_version_id, flow_version_no, node_definition_id
                  from work_effort_node where instance_id = ? order by node_order
                """, started.effort().getId());

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(nodes.get(0).get("flow_version_id"))
                .as("DEPT_MANAGER.flow_version_id 应等于锁定的流程版本 %s", processId)
                .isEqualTo(processId);
        softly.assertThat(nodes.get(0).get("node_definition_id"))
                .as("DEPT_MANAGER.node_definition_id 应等于 workflow_activity.id=%s", managerActivityId)
                .isEqualTo(managerActivityId);
        softly.assertThat(nodes.get(1).get("flow_version_id"))
                .as("ADMIN.flow_version_id 应等于锁定的流程版本 %s", processId)
                .isEqualTo(processId);
        softly.assertThat(nodes.get(1).get("node_definition_id"))
                .as("ADMIN.node_definition_id 应等于 workflow_activity.id=%s", adminActivityId)
                .isEqualTo(adminActivityId);
        softly.assertAll();
    }

    @Test
    void approveAdvancesThenCloseWritesTerminalState() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);
        long effortId = started.effort().getId();

        WorkflowRuntimeService.Advance advance =
                runtime.approve(started.effort(), 21L, "同意", NOW.plusMinutes(5));

        assertThat(advance.nextNode()).isNotNull();
        assertThat(advance.nextNode().getNodeCode()).isEqualTo("ADMIN");
        assertThat(advance.stepNo()).isEqualTo(2);

        Map<String, Object> effort = jdbc.queryForMap("""
                select current_node_instance_id, current_node_code, current_state
                  from work_effort where id = ?
                """, effortId);
        assertThat(effort.get("current_node_code")).isEqualTo("ADMIN");
        assertThat(longValue(effort.get("current_node_instance_id")))
                .isEqualTo(advance.nextNode().getId());
        assertThat(effort.get("current_state")).isEqualTo("PENDING");

        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select id, node_code, state, started_at, finished_at from work_effort_node "
                        + "where instance_id = ? order by node_order", effortId);
        assertThat(nodes.get(0).get("state")).isEqualTo("COMPLETED");
        assertThat(nodes.get(0).get("finished_at")).isNotNull();
        assertThat(nodes.get(1).get("state")).isEqualTo("RUNNING");
        assertThat(nodes.get(1).get("started_at")).isNotNull();

        List<Map<String, Object>> tasks = jdbc.queryForList(
                "select node_instance_id, status, completed_at from work_effort_party_assignment "
                        + "where instance_id = ? order by id", effortId);
        assertThat(tasks.get(0).get("status"))
                .as("人工同意写 APPROVED（§3.2），DONE 只用于兄弟任务收尾")
                .isEqualTo("APPROVED");
        assertThat(tasks.get(0).get("completed_at")).isNotNull();
        assertThat(tasks.get(1).get("status")).isEqualTo("PENDING");

        // 末节点通过：没有下一个节点，实例由调用方关闭
        WorkflowRuntimeService.Advance last =
                runtime.approve(started.effort(), 31L, "批准", NOW.plusMinutes(10));
        assertThat(last.nextNode()).isNull();

        runtime.close(started.effort(), "APPROVED", "FINAL_APPROVED", NOW.plusMinutes(10));

        Map<String, Object> closed = jdbc.queryForMap("""
                select current_state, terminal_reason, closed_at from work_effort where id = ?
                """, effortId);
        assertThat(closed.get("current_state")).isEqualTo("APPROVED");
        assertThat(closed.get("terminal_reason")).isEqualTo("FINAL_APPROVED");
        assertThat(closed.get("closed_at")).isNotNull();

        List<Map<String, Object>> actions = jdbc.queryForList("""
                select action_type, actor_type, operator_user_id, change_id, opinion, idempotency_key
                  from work_effort_status where instance_id = ? order by id
                """, effortId);
        assertThat(actions).hasSize(2);
        assertThat(actions).extracting(row -> row.get("action_type")).containsOnly("APPROVE");
        assertThat(actions).extracting(row -> row.get("actor_type")).containsOnly("USER");
        assertThat(actions).extracting(row -> longValue(row.get("operator_user_id")))
                .containsExactly(21L, 31L);
        assertThat(actions).extracting(row -> longValue(row.get("change_id")))
                .containsOnly(order.getCurrentChangeId());
        assertThat(actions).extracting(row -> row.get("idempotency_key"))
                .doesNotContainNull().doesNotHaveDuplicates();
    }

    @Test
    void rejectFailsNodeAndSkipsRemainingNodes() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);
        long effortId = started.effort().getId();

        runtime.reject(started.effort(), 21L, "金额超标", NOW.plusMinutes(5));
        runtime.close(started.effort(), "REJECTED", "FINAL_REJECTED", NOW.plusMinutes(5));

        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select node_code, state, finished_at from work_effort_node "
                        + "where instance_id = ? order by node_order", effortId);
        assertThat(nodes.get(0).get("state")).isEqualTo("FAILED");
        assertThat(nodes.get(0).get("finished_at")).isNotNull();
        assertThat(nodes.get(1).get("state")).isEqualTo("SKIPPED");
        assertThat(nodes.get(1).get("finished_at")).isNotNull();

        List<Map<String, Object>> tasks = jdbc.queryForList(
                "select status, completed_at from work_effort_party_assignment "
                        + "where instance_id = ? order by id", effortId);
        assertThat(tasks.get(0).get("status"))
                .as("人工拒绝写 REJECTED（§3.2）")
                .isEqualTo("REJECTED");
        assertThat(tasks.get(0).get("completed_at")).isNotNull();

        Map<String, Object> effort = jdbc.queryForMap(
                "select current_state, terminal_reason, closed_at from work_effort where id = ?",
                effortId);
        assertThat(effort.get("current_state")).isEqualTo("REJECTED");
        assertThat(effort.get("terminal_reason")).isEqualTo("FINAL_REJECTED");
        assertThat(effort.get("closed_at")).isNotNull();

        List<Map<String, Object>> actions = jdbc.queryForList(
                "select action_type, opinion, from_state, to_state from work_effort_status "
                        + "where instance_id = ?", effortId);
        assertThat(actions).hasSize(1);
        assertThat(actions.get(0).get("action_type")).isEqualTo("REJECT");
        assertThat(actions.get(0).get("opinion")).isEqualTo("金额超标");
        assertThat(actions.get(0).get("to_state")).isEqualTo("REJECTED");
    }

    /**
     * 文档口径（workflow-runtime.md §2.1「终态实例不可被普通任务操作继续修改」+ §3.2 任务收尾）：
     * reject 且调用方 close 之后实例进入 REJECTED，未处理任务必须被关闭。
     * 不断言具体 close_reason 值：文档枚举未覆盖"驳回导致后续节点任务关闭"的情形。
     */
    @Test
    void rejectLeavesNoDanglingPendingTaskOnInstance() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);

        runtime.reject(started.effort(), 21L, "金额超标", NOW.plusMinutes(5));
        runtime.close(started.effort(), "REJECTED", "FINAL_REJECTED", NOW.plusMinutes(5));

        List<Map<String, Object>> tasks = jdbc.queryForList("""
                select id, node_instance_id, status, close_reason, completed_at
                  from work_effort_party_assignment where instance_id = ? order by id
                """, started.effort().getId());
        List<Map<String, Object>> closed = tasks.stream()
                .filter(task -> "CLOSED".equals(task.get("status")))
                .toList();

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(tasks).as("实例下应保留全部任务").hasSize(2);
        softly.assertThat(tasks).extracting(task -> task.get("status"))
                .as("终态实例不得残留 PENDING 任务")
                .doesNotContain("PENDING");
        softly.assertThat(closed)
                .as("未被操作的任务应被关闭（CLOSED），只有被操作的那条是 DONE")
                .isNotEmpty();
        closed.forEach(task -> {
            softly.assertThat(task.get("close_reason")).as("关闭任务必须有 close_reason").isNotNull();
            softly.assertThat(task.get("completed_at")).as("关闭任务必须有 completed_at").isNotNull();
        });
        softly.assertAll();
    }

    @Test
    void withdrawClosesUnhandledTasksWithInstanceCanceled() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);
        long effortId = started.effort().getId();

        runtime.withdraw(started.effort(), 11L, NOW.plusMinutes(5));
        runtime.close(started.effort(), "CANCELED", "APPLICANT_CANCELED", NOW.plusMinutes(5));

        List<Map<String, Object>> tasks = jdbc.queryForList(
                "select status, close_reason, completed_at from work_effort_party_assignment "
                        + "where instance_id = ? order by id", effortId);
        assertThat(tasks).hasSize(2);
        assertThat(tasks).extracting(row -> row.get("status")).containsOnly("CLOSED");
        assertThat(tasks).extracting(row -> row.get("close_reason"))
                .containsOnly("INSTANCE_CANCELED");
        assertThat(tasks).extracting(row -> row.get("completed_at")).doesNotContainNull();

        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select state, finished_at from work_effort_node where instance_id = ?",
                effortId);
        // 撤回后未完成节点必须收尾，不能再停在 WAITING / RUNNING
        assertThat(nodes).extracting(row -> row.get("state"))
                .doesNotContain("WAITING", "RUNNING");
        assertThat(nodes).extracting(row -> row.get("finished_at")).doesNotContainNull();

        Map<String, Object> effort = jdbc.queryForMap(
                "select current_state, terminal_reason, closed_at from work_effort where id = ?",
                effortId);
        assertThat(effort.get("current_state")).isEqualTo("CANCELED");
        assertThat(effort.get("terminal_reason")).isEqualTo("APPLICANT_CANCELED");
        assertThat(effort.get("closed_at")).isNotNull();

        List<Map<String, Object>> actions = jdbc.queryForList(
                "select action_type, to_state from work_effort_status where instance_id = ?",
                effortId);
        assertThat(actions).hasSize(1);
        assertThat(actions.get(0).get("action_type")).isEqualTo("WITHDRAW");
        assertThat(actions.get(0).get("to_state")).isEqualTo("WITHDRAWN");
    }

    @Test
    void nonAssigneeCannotApproveAndStateStaysUntouched() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);

        assertThatThrownBy(() -> runtime.approve(started.effort(), 999L, "同意", NOW.plusMinutes(1)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN))
                .hasMessageContaining("不是由你审批");

        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select state from work_effort_node where instance_id = ? order by node_order",
                started.effort().getId());
        assertThat(nodes.get(0).get("state")).isEqualTo("RUNNING");
        assertThat(nodes.get(1).get("state")).isEqualTo("WAITING");

        List<Map<String, Object>> tasks = jdbc.queryForList(
                "select status from work_effort_party_assignment where instance_id = ?",
                started.effort().getId());
        assertThat(tasks).extracting(row -> row.get("status")).containsOnly("PENDING");
        assertThat(jdbc.queryForObject("select count(*) from work_effort_status where instance_id = ?",
                Integer.class, started.effort().getId())).isZero();
    }

    // ------------------------------------------------------- 并发控制（§5）

    /**
     * 文档口径（workflow-runtime.md §5「同节点多人任务只有一个生效」）：
     * 两个线程同时对当前节点任务 approve，任务靠 action_version 条件更新、实例靠 state_version 条件更新，
     * 因此必须恰好 1 次成功、1 次业务异常，任务/节点/流水只推进一次。
     * 写法说明：每线程各自 runtime.require 加载实例并以独立事务调用 approve（CountDownLatch 对齐起跑）；
     * 已用一次性探针确认 H2（MVStore）对同一行条件更新返回 1/0，不会抛锁超时。
     */
    @Test
    void onlyOneOfTwoConcurrentApprovalsTakesEffect() throws Exception {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);
        long effortId = started.effort().getId();
        long orderId = order.getId();

        int threads = 2;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<Throwable>> futures = new ArrayList<>();
        List<Throwable> outcomes = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        // 每个线程各自加载实例，避免共享同一个实体对象造成数据竞争
                        WorkEffort fresh = runtime.require(orderId);
                        runtime.approve(fresh, 21L, "同意", NOW.plusMinutes(1));
                        return null;
                    } catch (Throwable error) {
                        return error;
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<Throwable> future : futures) {
                outcomes.add(future.get(60, TimeUnit.SECONDS));
            }
        } finally {
            start.countDown();
            pool.shutdownNow();
        }

        long successes = outcomes.stream().filter(Objects::isNull).count();
        List<Throwable> failures = outcomes.stream().filter(Objects::nonNull).toList();

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(successes)
                .as("同一任务只允许一次有效操作：恰好 1 次成功")
                .isEqualTo(1);
        softly.assertThat(failures)
                .as("另一个并发请求必须被拒绝")
                .hasSize(1);
        softly.assertThat(failures)
                .as("拒绝方式应为业务异常（并发冲突）")
                .allMatch(error -> error instanceof BusinessException);

        List<Map<String, Object>> tasks = jdbc.queryForList(
                "select status, action_version from work_effort_party_assignment "
                        + "where instance_id = ? order by id", effortId);
        softly.assertThat(tasks.get(0).get("status"))
                .as("当前节点任务最终状态").isEqualTo("APPROVED");
        softly.assertThat(intValue(tasks.get(0).get("action_version")))
                .as("action_version 只递增一次").isEqualTo(1);
        softly.assertThat(tasks.get(1).get("status"))
                .as("下一节点任务不应被改写").isEqualTo("PENDING");

        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select state from work_effort_node where instance_id = ? order by node_order",
                effortId);
        softly.assertThat(nodes.get(0).get("state"))
                .as("当前节点状态").isEqualTo("COMPLETED");
        softly.assertThat(nodes.get(1).get("state"))
                .as("下一个节点状态").isEqualTo("RUNNING");

        softly.assertThat(jdbc.queryForObject(
                        "select count(*) from work_effort_status "
                                + "where instance_id = ? and action_type = 'APPROVE'",
                        Integer.class, effortId))
                .as("该动作只应有 1 条流水")
                .isEqualTo(1);
        softly.assertAll();
    }

    // --------------------------------------------------------- 审批超时（§3.1）

    /**
     * 文档口径（workflow-runtime.md §2.1 / §3.1 / §3.2 / §3.3）：
     * deadline_at 到期后实例写 TERMINATED + APPROVAL_TIMEOUT 并写 closed_at，
     * 未处理任务写 CLOSED + close_reason=INSTANCE_TERMINATED，未完成节点写 CLOSED，
     * 且不得产生 APPROVE 流水；审批动作必须被业务异常拒绝（不新增 TIMED_OUT 状态）。
     */
    @Test
    void expiredDeadlineTerminatesInstanceOnApprove() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);
        long effortId = started.effort().getId();
        jdbc.update("update work_effort set deadline_at = ? where id = ?",
                NOW.minusHours(1), effortId);

        WorkEffort fresh = runtime.require(order.getId());
        assertThat(fresh.getDeadlineAt()).isBefore(NOW);

        Throwable thrown = catchThrowable(() -> runtime.approve(fresh, 21L, "同意", NOW));

        Map<String, Object> effort = jdbc.queryForMap(
                "select current_state, terminal_reason, closed_at from work_effort where id = ?",
                effortId);
        List<Map<String, Object>> tasks = jdbc.queryForList(
                "select status, close_reason, completed_at from work_effort_party_assignment "
                        + "where instance_id = ? order by id", effortId);
        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select state from work_effort_node where instance_id = ? order by node_order",
                effortId);
        List<Map<String, Object>> closed = tasks.stream()
                .filter(task -> "CLOSED".equals(task.get("status")))
                .toList();

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(thrown)
                .as("超时实例的审批动作必须抛业务异常")
                .isInstanceOf(BusinessException.class);
        softly.assertThat(effort.get("current_state"))
                .as("实例应进入终止态").isEqualTo("TERMINATED");
        softly.assertThat(effort.get("terminal_reason"))
                .as("终止原因应为审批超时").isEqualTo("APPROVAL_TIMEOUT");
        softly.assertThat(effort.get("closed_at"))
                .as("终止态必须写 closed_at").isNotNull();
        softly.assertThat(tasks)
                .extracting(task -> task.get("status"))
                .as("超时后不得残留 PENDING 任务")
                .doesNotContain("PENDING");
        softly.assertThat(closed)
                .as("未处理任务应被关闭为 CLOSED")
                .isNotEmpty();
        closed.forEach(task -> {
            softly.assertThat(task.get("close_reason"))
                    .as("超时关闭任务的 close_reason").isEqualTo("INSTANCE_TERMINATED");
            softly.assertThat(task.get("completed_at"))
                    .as("超时关闭任务的 completed_at").isNotNull();
        });
        softly.assertThat(nodes)
                .extracting(node -> node.get("state"))
                .as("未完成节点应统一写 CLOSED（§3.3）")
                .containsOnly("CLOSED");
        softly.assertThat(jdbc.queryForObject(
                        "select count(*) from work_effort_status "
                                + "where instance_id = ? and action_type = 'APPROVE'",
                        Integer.class, effortId))
                .as("超时终止不得产生 APPROVE 流水")
                .isZero();
        softly.assertAll();
    }

    /**
     * 未到期实例不受超时逻辑影响：审批照常推进（回归保护）。
     */
    @Test
    void futureDeadlineDoesNotTerminateInstance() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);
        long effortId = started.effort().getId();
        jdbc.update("update work_effort set deadline_at = ? where id = ?",
                NOW.plusHours(2), effortId);

        WorkEffort fresh = runtime.require(order.getId());
        WorkflowRuntimeService.Advance advance =
                runtime.approve(fresh, 21L, "同意", NOW.plusMinutes(1));

        assertThat(advance.nextNode()).isNotNull();
        assertThat(advance.nextNode().getNodeCode()).isEqualTo("ADMIN");
        Map<String, Object> effort = jdbc.queryForMap(
                "select current_state, terminal_reason, closed_at from work_effort where id = ?",
                effortId);
        assertThat(effort.get("current_state")).isEqualTo("PENDING");
        assertThat(effort.get("terminal_reason")).isNull();
        assertThat(effort.get("closed_at")).isNull();

        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select state from work_effort_node where instance_id = ? order by node_order",
                effortId);
        assertThat(nodes.get(0).get("state")).isEqualTo("COMPLETED");
        assertThat(nodes.get(1).get("state")).isEqualTo("RUNNING");
        assertThat(jdbc.queryForObject(
                "select count(*) from work_effort_status "
                        + "where instance_id = ? and action_type = 'APPROVE'",
                Integer.class, effortId)).isEqualTo(1);
    }

    // ------------------------------------------------------- 任务终态语义（§3.2）

    /**
     * 文档口径（workflow-runtime.md §3.2）：人工同意写 {@code APPROVED}。
     * "已办"口径（{@code work_effort_party_assignment} 中 status in (DONE, CLOSED)）必须把 APPROVED 也覆盖，
     * 否则同意过的单据会从"已办"里消失 —— 本用例预期为红。
     */
    @Test
    void approvedTaskStillAppearsInDoneQuery() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);
        runtime.approve(started.effort(), 21L, "同意", NOW.plusMinutes(1));

        List<WorkEffortPartyAssignment> done = assignmentMapper.findByAssigneeDone(21L);

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(done)
                .as("已办查询应包含刚同意的那条任务")
                .isNotEmpty();
        softly.assertThat(done)
                .extracting(WorkEffortPartyAssignment::getStatus)
                .as("已办任务状态应为 APPROVED（§3.2）")
                .contains("APPROVED");
        softly.assertThat(runtime.doneEffortIds(21L))
                .as("已办实例列表应包含该实例")
                .contains(started.effort().getId());
        softly.assertAll();
    }

    /**
     * 文档口径（workflow-runtime.md §3.2）：同节点 ANY，任意一人有效操作后节点只推进一次；
     * 同意后同节点其余任务写 DONE + SIBLING_COMPLETED，并写 completed_at。
     * 本用例直接在同一个 node_instance_id 上插入第二条 PENDING 任务来构造"同节点多人"。
     */
    @Test
    void sameNodeSiblingIsDoneWhenOneApproves() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);
        long effortId = started.effort().getId();
        long nodeId = firstNodeId(effortId);
        insertSiblingTask(effortId, nodeId, order.getCurrentChangeId(), 22L, "复核人");

        runtime.approve(runtime.require(order.getId()), 21L, "同意", NOW.plusMinutes(1));

        List<Map<String, Object>> tasks = jdbc.queryForList(
                "select assignee_user_id, status, close_reason, completed_at "
                        + "from work_effort_party_assignment "
                        + "where instance_id = ? and node_instance_id = ? order by assignee_user_id",
                effortId, nodeId);
        assertThat(tasks).hasSize(2);
        Map<String, Object> acted = tasks.get(0);      // 21 = 操作人
        Map<String, Object> sibling = tasks.get(1);    // 22 = 同节点兄弟

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(longValue(acted.get("assignee_user_id"))).isEqualTo(21L);
        softly.assertThat(acted.get("status"))
                .as("操作人的任务应写 APPROVED").isEqualTo("APPROVED");
        softly.assertThat(acted.get("completed_at")).isNotNull();

        softly.assertThat(sibling.get("status"))
                .as("同节点其余任务应写 DONE（§3.2）").isEqualTo("DONE");
        softly.assertThat(sibling.get("close_reason"))
                .as("DONE 必须写 close_reason=SIBLING_COMPLETED").isEqualTo("SIBLING_COMPLETED");
        softly.assertThat(sibling.get("completed_at"))
                .as("DONE 必须写 completed_at").isNotNull();

        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select state from work_effort_node where instance_id = ? order by node_order",
                effortId);
        softly.assertThat(nodes.get(0).get("state"))
                .as("节点只推进一次：当前节点 COMPLETED").isEqualTo("COMPLETED");
        softly.assertThat(nodes.get(1).get("state"))
                .as("下一个节点应被激活为 RUNNING").isEqualTo("RUNNING");
        softly.assertThat(jdbc.queryForObject(
                        "select count(*) from work_effort_status "
                                + "where instance_id = ? and action_type = 'APPROVE'",
                        Integer.class, effortId))
                .as("该动作只应有 1 条流水").isEqualTo(1);
        softly.assertAll();
    }

    /**
     * 文档口径（workflow-runtime.md §3.2）：同节点拒绝后，其余任务写 CLOSED + SIBLING_REJECTED，
     * 并写 completed_at；已被关闭的兄弟任务不得再被审批。
     */
    @Test
    void sameNodeSiblingIsClosedWhenOneRejects() {
        OrderHeader order = submittedOrder();
        WorkflowRuntimeService.StartResult started = startTwoNodeFlow(order, NOW);
        long effortId = started.effort().getId();
        long nodeId = firstNodeId(effortId);
        insertSiblingTask(effortId, nodeId, order.getCurrentChangeId(), 22L, "复核人");

        runtime.reject(runtime.require(order.getId()), 21L, "金额超标", NOW.plusMinutes(1));

        List<Map<String, Object>> tasks = jdbc.queryForList(
                "select assignee_user_id, status, close_reason, completed_at "
                        + "from work_effort_party_assignment "
                        + "where instance_id = ? and node_instance_id = ? order by assignee_user_id",
                effortId, nodeId);
        assertThat(tasks).hasSize(2);
        Map<String, Object> acted = tasks.get(0);
        Map<String, Object> sibling = tasks.get(1);

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(acted.get("status"))
                .as("操作人的任务应写 REJECTED").isEqualTo("REJECTED");
        softly.assertThat(acted.get("completed_at")).isNotNull();
        softly.assertThat(sibling.get("status"))
                .as("同节点其余任务应写 CLOSED").isEqualTo("CLOSED");
        softly.assertThat(sibling.get("close_reason"))
                .as("CLOSED 必须写 close_reason=SIBLING_REJECTED").isEqualTo("SIBLING_REJECTED");
        softly.assertThat(sibling.get("completed_at"))
                .as("CLOSED 必须写 completed_at").isNotNull();

        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select state from work_effort_node where instance_id = ? order by node_order",
                effortId);
        softly.assertThat(nodes.get(0).get("state")).isEqualTo("FAILED");
        softly.assertThat(nodes.get(1).get("state")).isEqualTo("SKIPPED");
        softly.assertThat(jdbc.queryForObject(
                        "select count(*) from work_effort_status "
                                + "where instance_id = ? and action_type = 'REJECT'",
                        Integer.class, effortId))
                .as("该动作只应有 1 条流水").isEqualTo(1);
        softly.assertAll();

        // 兄弟任务已被关闭，第二个人再来审批必须失败，且不改变任务状态
        assertThatThrownBy(() -> runtime.approve(runtime.require(order.getId()), 22L, "同意",
                NOW.plusMinutes(2)))
                .isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject(
                "select status from work_effort_party_assignment where node_instance_id = ? "
                        + "and assignee_user_id = 22", String.class, nodeId))
                .isEqualTo("CLOSED");
    }

    // ------------------------------------------------------------------- 辅助

    private long firstNodeId(long effortId) {
        return jdbc.queryForObject(
                "select id from work_effort_node where instance_id = ? order by node_order limit 1",
                Long.class, effortId);
    }

    private void insertSiblingTask(long effortId, long nodeId, long changeId,
                                   long assigneeId, String assigneeName) {
        jdbc.update("""
                insert into work_effort_party_assignment
                    (instance_id, node_instance_id, change_id, creation_reason, handoff_summary,
                     assignee_user_id, assignee_name, status, action_version)
                values (?, ?, ?, 'BASELINE_FALLBACK', '同节点复核', ?, ?, 'PENDING', 0)
                """, effortId, nodeId, changeId, assigneeId, assigneeName);
    }

    private OrderHeader submittedOrder() {
        return documentService.createSubmitted(applicant(), department(),
                body("采购服务器", "PURCHASE",
                        item("服务器", "2", "4300"), item("交换机", "1", "800")),
                2, 21L, NOW);
    }

    private WorkflowRuntimeService.StartResult startTwoNodeFlow(OrderHeader order, OffsetDateTime now) {
        ResolvedFlow flow = new ResolvedFlow(77L, "PURCHASE_DEFAULT", 1, "{}", List.of(
                new ResolvedNode("DEPT_MANAGER", "部门主管", 101L, List.of(user(21L, "manager", "主管"))),
                new ResolvedNode("ADMIN", "系统管理员", 102L, List.of(user(31L, "admin", null)))));
        return runtime.start(order.getId(), order.getCurrentChangeId(), flow,
                "部门主管→管理员两级审批", now);
    }

    private static OrderCreateRequest body(String title, String orderType, OrderItemRequest... items) {
        // V17 起：采购单提交要求期望到货日期，明细要求计量单位；这里统一给默认值
        return new OrderCreateRequest(title, orderType, "机房扩容", "FP20261213001", null,
                null, null, null, null, null, null, null, null,
                LocalDate.of(2026, 12, 31), null, null, null, null, null, null, null, null, null,
                List.of(items));
    }

    private static OrderItemRequest item(String name, String quantity, String unitPrice) {
        return new OrderItemRequest(name, null, new BigDecimal(quantity), new BigDecimal(unitPrice),
                "台", null, null, null, null, null, null, null);
    }

    private static SysUser applicant() {
        return user(11L, "zhangsan", "张三");
    }

    private static SysUser user(long id, String username, String nickname) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setUsername(username);
        user.setNickname(nickname);
        user.setDeptId(5L);
        user.setStatus(0);
        return user;
    }

    private static SysDepartment department() {
        SysDepartment department = new SysDepartment();
        department.setId(5L);
        department.setCode("TECH");
        department.setName("技术部");
        return department;
    }

    private static long longValue(Object value) {
        return ((Number) value).longValue();
    }

    private static int intValue(Object value) {
        return ((Number) value).intValue();
    }

    private long activityId(long processId, String nodeCode) {
        return jdbc.queryForObject(
                "select id from workflow_activity where flow_version_id = ? and node_code = ?",
                Long.class, processId, nodeCode);
    }

    /**
     * 文档口径的行金额：quantity × 入库 unit_price，四舍五入 2 位（order.md §2.3 / §4）。
     */
    private static BigDecimal expectedAmount(Map<String, Object> item) {
        BigDecimal quantity = (BigDecimal) item.get("quantity");
        BigDecimal unitPrice = (BigDecimal) item.get("unit_price");
        return quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
    }
}
