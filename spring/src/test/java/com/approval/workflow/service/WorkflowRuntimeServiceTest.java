package com.approval.workflow.service;

import com.approval.approval.entity.WorkEffort;
import com.approval.approval.entity.WorkEffortNode;
import com.approval.approval.entity.WorkEffortPartyAssignment;
import com.approval.approval.entity.WorkEffortStatus;
import com.approval.approval.mapper.WorkEffortMapper;
import com.approval.approval.mapper.WorkEffortNodeMapper;
import com.approval.approval.mapper.WorkEffortPartyAssignmentMapper;
import com.approval.approval.mapper.WorkEffortStatusMapper;
import com.approval.workflow.mapper.WorkflowTransitionMapper;
import com.approval.common.BusinessException;
import com.approval.workflow.entity.WorkflowTransition;
import com.approval.system.entity.SysUser;
import com.approval.workflow.service.WorkflowDefinitionService.ResolvedFlow;
import com.approval.workflow.service.WorkflowDefinitionService.ResolvedNode;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 工作流运行层单元测试：mock 4 个运行层 mapper。
 * 断言口径来自 docs/external/spring/workflow-runtime.md 第 2/3 节状态机（含 §5 并发控制）。
 */
@ExtendWith(MockitoExtension.class)
class WorkflowRuntimeServiceTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-13T10:15:30+08:00");

    /**
     * 生产实现用 {@code Wrappers.lambdaUpdate()} 构造条件更新（见 §5）。
     * 单元测试没有 MyBatis 启动过程，Lambda 解析需要先注册 TableInfo，
     * 否则会抛 "MybatisPlus can not find lambda cache for this entity"。
     */
    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        TableInfoHelper.initTableInfo(assistant, WorkEffort.class);
        TableInfoHelper.initTableInfo(assistant, WorkEffortNode.class);
        TableInfoHelper.initTableInfo(assistant, WorkEffortPartyAssignment.class);
        TableInfoHelper.initTableInfo(assistant, WorkEffortStatus.class);
    }

    @Mock
    private WorkEffortMapper effortMapper;
    @Mock
    private WorkEffortNodeMapper nodeMapper;
    @Mock
    private WorkEffortPartyAssignmentMapper assignmentMapper;
    @Mock
    private WorkEffortStatusMapper statusMapper;
    @Mock
    private WorkflowTransitionMapper transitionMapper;

    @InjectMocks
    private WorkflowRuntimeService runtime;

    @org.junit.jupiter.api.BeforeEach
    void stubTransitions() {
        // 未配置流转时退回顺序推进，保持既有行为
        lenient().when(transitionMapper.findByFrom(any(), any())).thenReturn(List.of());
    }

    // --------------------------------------------------------------------- start

    @Test
    void startCreatesInstanceNodesAndTasksFromResolvedChain() {
        givenAutoIds();
        ResolvedFlow flow = twoNodeFlow();

        WorkflowRuntimeService.StartResult started = runtime.start(
                1L, 55L, flow, "部门主管→管理员两级审批", NOW);
        WorkEffort effort = started.effort();

        // 实例：PENDING、锁定流程版本、指向当前节点实例
        assertThat(effort.getId()).isEqualTo(500L);
        assertThat(effort.getOrderId()).isEqualTo(1L);
        assertThat(effort.getCurrentState()).isEqualTo("PENDING");
        assertThat(effort.getCurrentChangeId()).isEqualTo(55L);
        assertThat(effort.getFlowVersionId()).isEqualTo(77L);
        assertThat(effort.getFlowCode()).isEqualTo("PURCHASE_DEFAULT");
        assertThat(effort.getFlowVersionNo()).isEqualTo(1);
        assertThat(effort.getFlowDefinitionSnapshot()).isEqualTo("{}");
        assertThat(effort.getRoundNo()).isEqualTo(1);
        assertThat(effort.getStateVersion()).isZero();
        assertThat(effort.getStartedAt()).isEqualTo(NOW);
        assertThat(effort.getClosedAt()).isNull();
        assertThat(effort.getTerminalReason()).isNull();
        verify(effortMapper).insert(effort);
        verify(effortMapper).updateById(effort);

        // 节点实例：首节点 RUNNING 且有 startedAt，后续节点 WAITING 且未开始
        ArgumentCaptor<WorkEffortNode> nodeCaptor = ArgumentCaptor.forClass(WorkEffortNode.class);
        verify(nodeMapper, times(2)).insert(nodeCaptor.capture());
        List<WorkEffortNode> createdNodes = nodeCaptor.getAllValues();
        WorkEffortNode first = createdNodes.get(0);
        WorkEffortNode second = createdNodes.get(1);

        assertThat(started.firstNode()).isSameAs(first);
        assertThat(first.getId()).isEqualTo(1001L);
        assertThat(first.getInstanceId()).isEqualTo(500L);
        assertThat(first.getChangeId()).isEqualTo(55L);
        assertThat(first.getNodeCode()).isEqualTo("DEPT_MANAGER");
        assertThat(first.getNodeName()).isEqualTo("部门主管");
        assertThat(first.getNodeType()).isEqualTo("MANUAL_APPROVAL");
        assertThat(first.getNodeOrder()).isEqualTo(1);
        assertThat(first.getRoundNo()).isEqualTo(1);
        assertThat(first.getCompletionMode()).isEqualTo("ANY");
        assertThat(first.getState()).isEqualTo("RUNNING");
        assertThat(first.getStartedAt()).isEqualTo(NOW);
        assertThat(first.getFinishedAt()).isNull();

        assertThat(second.getId()).isEqualTo(1002L);
        assertThat(second.getNodeCode()).isEqualTo("ADMIN");
        assertThat(second.getNodeOrder()).isEqualTo(2);
        assertThat(second.getState()).isEqualTo("WAITING");
        assertThat(second.getStartedAt()).isNull();
        assertThat(second.getFinishedAt()).isNull();

        assertThat(effort.getCurrentNodeInstanceId()).isEqualTo(first.getId());
        assertThat(effort.getCurrentNodeCode()).isEqualTo("DEPT_MANAGER");

        // 人工任务：每个节点一条，指向具体用户（不是部门/角色）
        ArgumentCaptor<WorkEffortPartyAssignment> taskCaptor =
                ArgumentCaptor.forClass(WorkEffortPartyAssignment.class);
        verify(assignmentMapper, times(2)).insert(taskCaptor.capture());
        List<WorkEffortPartyAssignment> createdTasks = taskCaptor.getAllValues();
        WorkEffortPartyAssignment firstTask = createdTasks.get(0);
        WorkEffortPartyAssignment secondTask = createdTasks.get(1);

        assertThat(firstTask.getInstanceId()).isEqualTo(500L);
        assertThat(firstTask.getNodeInstanceId()).isEqualTo(first.getId());
        assertThat(firstTask.getChangeId()).isEqualTo(55L);
        assertThat(firstTask.getAssigneeUserId()).isEqualTo(21L);
        assertThat(firstTask.getAssigneeName()).isEqualTo("主管");
        assertThat(firstTask.getStatus()).isEqualTo("PENDING");
        assertThat(firstTask.getCreationReason()).isEqualTo("BASELINE_FALLBACK");
        assertThat(firstTask.getHandoffSummary()).isEqualTo("部门主管→管理员两级审批");
        assertThat(firstTask.getRoundNo()).isEqualTo(1);
        assertThat(firstTask.getActionVersion()).isZero();
        assertThat(firstTask.getCompletedAt()).isNull();

        assertThat(secondTask.getNodeInstanceId()).isEqualTo(second.getId());
        assertThat(secondTask.getAssigneeUserId()).isEqualTo(31L);
        // 无 nickname 时快照回落 username
        assertThat(secondTask.getAssigneeName()).isEqualTo("admin");
        assertThat(secondTask.getStatus()).isEqualTo("PENDING");

        // stepNo 从 1 开始计数
        when(nodeMapper.findByInstance(500L)).thenReturn(createdNodes);
        assertThat(runtime.stepNo(500L, first.getId())).isEqualTo(1);
        assertThat(runtime.stepNo(500L, second.getId())).isEqualTo(2);
    }

    /**
     * 文档口径（workflow-runtime.md §2.2）：节点实例的 flow_version_id / node_definition_id 均为非空，
     * flow_version_id 是"实例锁定流程版本"的落地点；§2.1 还要求发起后不得切换。
     */
    @Test
    void startWritesFlowVersionAndNodeDefinitionOnEachNode() {
        givenAutoIds();

        WorkflowRuntimeService.StartResult started = runtime.start(
                1L, 55L, twoNodeFlow(), "部门主管→管理员两级审批", NOW);

        ArgumentCaptor<WorkEffortNode> captor = ArgumentCaptor.forClass(WorkEffortNode.class);
        verify(nodeMapper, times(2)).insert(captor.capture());
        List<WorkEffortNode> createdNodes = captor.getAllValues();

        SoftAssertions softly = new SoftAssertions();
        for (WorkEffortNode node : createdNodes) {
            softly.assertThat(node.getFlowVersionId())
                    .as("%s 应锁定流程版本（§2.2 非空）", node.getNodeCode())
                    .isEqualTo(77L);
            softly.assertThat(node.getNodeDefinitionId())
                    .as("%s 应指向来源节点定义 workflow_activity.id（§2.2 非空）", node.getNodeCode())
                    .isNotNull();
        }
        softly.assertAll();
        assertThat(started.firstNode().getNodeCode()).isEqualTo("DEPT_MANAGER");
    }

    // ------------------------------------------------------------------- approve

    @Test
    void approveCompletesTaskAndActivatesNextWaitingNode() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        WorkEffortPartyAssignment task = task(7001L, 1001L, 21L, "PENDING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task);

        WorkflowRuntimeService.Advance advance = runtime.approve(effort, 21L, "同意", NOW);

        assertThat(advance.nextNode()).isSameAs(second);
        assertThat(advance.stepNo()).isEqualTo(2);

        // 当前任务写入 APPROVED（§3.2：人工同意写 APPROVED，DONE 只用于兄弟任务收尾），当前节点 COMPLETED
        assertThat(task.getStatus()).isEqualTo("APPROVED");
        assertThat(task.getCompletedAt()).isEqualTo(NOW);
        assertThat(task.getActionVersion()).isEqualTo(1);
        assertThat(first.getState()).isEqualTo("COMPLETED");
        assertThat(first.getFinishedAt()).isEqualTo(NOW);

        // 下一个 WAITING 节点置 RUNNING 并成为当前节点，实例 state_version 递增一次
        assertThat(second.getState()).isEqualTo("RUNNING");
        assertThat(second.getStartedAt()).isEqualTo(NOW);
        assertThat(second.getFinishedAt()).isNull();
        assertThat(effort.getCurrentNodeInstanceId()).isEqualTo(1002L);
        assertThat(effort.getCurrentNodeCode()).isEqualTo("ADMIN");
        assertThat(effort.getStateVersion()).isEqualTo(1);

        // 操作只追加，不改历史
        WorkEffortStatus record = recordedAction();
        assertThat(record.getInstanceId()).isEqualTo(500L);
        assertThat(record.getNodeInstanceId()).isEqualTo(1001L);
        assertThat(record.getTaskId()).isEqualTo(7001L);
        assertThat(record.getChangeId()).isEqualTo(55L);
        assertThat(record.getActorType()).isEqualTo("USER");
        assertThat(record.getOperatorUserId()).isEqualTo(21L);
        assertThat(record.getActionType()).isEqualTo("APPROVE");
        assertThat(record.getOpinion()).isEqualTo("同意");
        assertThat(record.getIdempotencyKey()).isNotBlank();
    }

    @Test
    void approveAtLastNodeReturnsNullNextNode() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "ADMIN", "系统管理员", 1, "RUNNING");
        WorkEffortPartyAssignment task = task(7001L, 1001L, 31L, "PENDING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first));
        when(assignmentMapper.findPending(1001L, 31L)).thenReturn(task);

        WorkflowRuntimeService.Advance advance = runtime.approve(effort, 31L, "批准", NOW);

        assertThat(advance.nextNode()).isNull();
        assertThat(first.getState()).isEqualTo("COMPLETED");
        assertThat(first.getFinishedAt()).isEqualTo(NOW);
        assertThat(task.getStatus()).isEqualTo("APPROVED");
        // 末节点通过后不移动当前节点指针、不动实例版本，实例由调用方关闭
        assertThat(effort.getCurrentNodeInstanceId()).isEqualTo(1001L);
        assertThat(effort.getStateVersion()).isNull();
        assertThat(recordedAction().getActionType()).isEqualTo("APPROVE");
    }

    // -------------------------------------------------------------------- reject

    @Test
    void rejectFailsNodeAndSkipsRemainingNodes() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        WorkEffortNode third = node(1003L, "FINANCE", "财务", 3, "WAITING");
        WorkEffortPartyAssignment task = task(7001L, 1001L, 21L, "PENDING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second, third));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task);

        runtime.reject(effort, 21L, "金额超标", NOW);

        // 人工拒绝写 REJECTED（§3.2），不是 DONE
        assertThat(task.getStatus()).isEqualTo("REJECTED");
        assertThat(task.getCompletedAt()).isEqualTo(NOW);
        assertThat(first.getState()).isEqualTo("FAILED");
        assertThat(first.getFinishedAt()).isEqualTo(NOW);
        // 未执行的节点跳过，不留下 WAITING/RUNNING
        assertThat(second.getState()).isEqualTo("SKIPPED");
        assertThat(second.getFinishedAt()).isNotNull();
        assertThat(third.getState()).isEqualTo("SKIPPED");
        assertThat(third.getFinishedAt()).isNotNull();

        WorkEffortStatus record = recordedAction();
        assertThat(record.getActionType()).isEqualTo("REJECT");
        assertThat(record.getOpinion()).isEqualTo("金额超标");
        assertThat(record.getFromState()).isEqualTo("PENDING");
        assertThat(record.getToState()).isEqualTo("REJECTED");
    }

    // ------------------------------------------------------------------ withdraw

    @Test
    void withdrawClosesUnhandledTasksWithInstanceCanceled() {
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        WorkEffortPartyAssignment pendingFirst = task(7001L, 1001L, 21L, "PENDING");
        WorkEffortPartyAssignment pendingSecond = task(7002L, 1002L, 31L, "PENDING");
        WorkEffortPartyAssignment alreadyDone = task(7003L, 1001L, 41L, "DONE");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second));
        when(assignmentMapper.findByInstance(500L))
                .thenReturn(List.of(pendingFirst, pendingSecond, alreadyDone));

        runtime.withdraw(effort, 11L, NOW);

        assertThat(pendingFirst.getStatus()).isEqualTo("CLOSED");
        assertThat(pendingFirst.getCloseReason()).isEqualTo("INSTANCE_CANCELED");
        assertThat(pendingFirst.getCompletedAt()).isNotNull();
        assertThat(pendingSecond.getStatus()).isEqualTo("CLOSED");
        assertThat(pendingSecond.getCloseReason()).isEqualTo("INSTANCE_CANCELED");
        assertThat(pendingSecond.getCompletedAt()).isNotNull();
        // 已处理的任务不能被改写
        assertThat(alreadyDone.getStatus()).isEqualTo("DONE");
        assertThat(alreadyDone.getCloseReason()).isNull();

        // 实例撤回后不得再留下可推进的节点（workflow-runtime.md 3.3：未完成节点必须收尾）
        assertThat(List.of(first.getState(), second.getState()))
                .doesNotContain("WAITING", "RUNNING");

        // 撤回本身不关闭实例，由调用方写终态
        assertThat(effort.getCurrentState()).isEqualTo("PENDING");
        WorkEffortStatus record = recordedAction();
        assertThat(record.getActionType()).isEqualTo("WITHDRAW");
        assertThat(record.getNodeInstanceId()).isEqualTo(1001L);
        assertThat(record.getTaskId()).isNull();
        assertThat(record.getToState()).isEqualTo("WITHDRAWN");
    }

    /**
     * 文档口径（workflow-runtime.md §3.3）："实例被撤回、删除或终止时未完成节点写 CLOSED"。
     * reject 用例里的 SKIPPED 断言按文档 §3.3 前半句保持不动。
     */
    @Test
    void withdrawClosesUnfinishedNodes() {
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        first.setStartedAt(NOW);
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        WorkEffortNode third = node(1003L, "FINANCE", "财务", 3, "WAITING");
        WorkEffortPartyAssignment pendingTask = task(7001L, 1001L, 21L, "PENDING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second, third));
        when(assignmentMapper.findByInstance(500L)).thenReturn(List.of(pendingTask));

        runtime.withdraw(effort, 11L, NOW.plusMinutes(1));

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(first.getState())
                .as("已开始的首节点撤回后应为 CLOSED（§3.3）").isEqualTo("CLOSED");
        softly.assertThat(second.getState())
                .as("未开始的后续节点撤回后应为 CLOSED（§3.3）").isEqualTo("CLOSED");
        softly.assertThat(third.getState())
                .as("未开始的后续节点撤回后应为 CLOSED（§3.3）").isEqualTo("CLOSED");
        softly.assertThat(first.getFinishedAt())
                .as("首节点收尾时间").isNotNull();
        softly.assertThat(second.getFinishedAt())
                .as("后续节点收尾时间").isNotNull();
        softly.assertThat(third.getFinishedAt())
                .as("后续节点收尾时间").isNotNull();
        // 已开始节点的 started_at 保持原值；未开始的节点没有开始时间
        softly.assertThat(first.getStartedAt())
                .as("撤回不得改写已开始节点的 started_at").isEqualTo(NOW);
        softly.assertThat(second.getStartedAt()).isNull();
        softly.assertThat(third.getStartedAt()).isNull();
        softly.assertAll();
    }

    // ------------------------------------------------------- requirePendingTask

    @Test
    void requirePendingTaskRejectsNonAssignee() {
        WorkEffortNode node = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        when(assignmentMapper.findPending(1001L, 999L)).thenReturn(null);

        assertThatThrownBy(() -> runtime.requirePendingTask(node, 999L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(business.getCode()).isEqualTo(403);
                })
                .hasMessageContaining("不是由你审批");
    }

    @Test
    void requirePendingTaskReturnsTaskOfCurrentAssignee() {
        WorkEffortNode node = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortPartyAssignment task = task(7001L, 1001L, 21L, "PENDING");
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task);

        assertThat(runtime.requirePendingTask(node, 21L)).isSameAs(task);
    }

    @Test
    void approveRejectsNonAssigneeWithoutTouchingState() {
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(assignmentMapper.findPending(1001L, 999L)).thenReturn(null);

        assertThatThrownBy(() -> runtime.approve(effort, 999L, "同意", NOW))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不是由你审批");

        assertThat(first.getState()).isEqualTo("RUNNING");
        verify(assignmentMapper, never()).updateById(any(WorkEffortPartyAssignment.class));
        verify(nodeMapper, never()).updateById(any(WorkEffortNode.class));
        verify(effortMapper, never()).updateById(any(WorkEffort.class));
        verify(statusMapper, never()).insert(any(WorkEffortStatus.class));
    }

    // --------------------------------------------------------------------- close

    @ParameterizedTest
    @CsvSource({
            "APPROVED, FINAL_APPROVED",
            "REJECTED, FINAL_REJECTED",
            "CANCELED, APPLICANT_CANCELED"
    })
    void closeWritesTerminalStateReasonAndClosedAt(String state, String terminalReason) {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);

        runtime.close(effort, state, terminalReason, NOW);

        assertThat(effort.getCurrentState()).isEqualTo(state);
        assertThat(effort.getTerminalReason()).isEqualTo(terminalReason);
        assertThat(effort.getClosedAt()).isEqualTo(NOW);
        assertThat(effort.getStateVersion()).isEqualTo(1);
    }

    // --------------------------------------------------------------- 并发控制（§5）

    /**
     * 文档口径（workflow-runtime.md §5）：任务用 action_version 条件更新（where action_version = ?），
     * 影响 0 行说明已被他人抢先，必须抛业务异常且不得继续推进节点/实例。
     * Mockito 对未打桩的 int 方法默认返回 0，正好模拟"条件更新影响 0 行"。
     */
    @Test
    void approveFailsWhenTaskConditionalUpdateAffectsNoRow() {
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        // 冲突时应在推进到"找下一个节点"之前中止；用 lenient 桩容忍实现提前返回
        lenient().when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task(7001L, 1001L, 21L, "PENDING"));

        Throwable thrown = catchThrowable(() -> runtime.approve(effort, 21L, "同意", NOW));

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(thrown)
                .as("任务条件更新影响 0 行（被他人抢先）时必须抛业务异常")
                .isInstanceOf(BusinessException.class);
        softly.assertThat(updateCalls(nodeMapper))
                .as("冲突后不得推进节点（update/updateById 调用次数）")
                .isZero();
        softly.assertThat(updateCalls(effortMapper))
                .as("冲突后不得推进实例（update/updateById 调用次数）")
                .isZero();
        softly.assertAll();
    }

    /**
     * 正常路径：条件更新命中 1 行时操作成功，任务完成且 action_version 递增。
     * 对 update/updateById 两种写法都打桩（条件更新语义不绑定具体 mapper 方法）。
     */
    @Test
    void approveSucceedsWhenConditionalUpdatesAffectOneRow() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        WorkEffortPartyAssignment task = task(7001L, 1001L, 21L, "PENDING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task);

        WorkflowRuntimeService.Advance advance = runtime.approve(effort, 21L, "同意", NOW);

        assertThat(advance.nextNode()).isSameAs(second);
        assertThat(task.getStatus()).isEqualTo("APPROVED");
        // 条件更新成功后 +1（实体自增；若改为 SQL 自增 action_version = action_version + 1，
        // 实体值可能保持 0，此处应改为校验更新语句）
        assertThat(task.getActionVersion()).isEqualTo(1);
        assertThat(task.getCompletedAt()).isEqualTo(NOW);
        assertThat(first.getState()).isEqualTo("COMPLETED");
        assertThat(second.getState()).isEqualTo("RUNNING");
    }

    /**
     * 文档口径（workflow-runtime.md §5）：实例用 state_version 条件更新；
     * 影响 0 行说明实例已被并发推进，必须抛业务异常。
     */
    @Test
    void closeFailsWhenInstanceConditionalUpdateAffectsNoRow() {
        WorkEffort effort = effort(500L, 1001L);
        effort.setStateVersion(3);

        Throwable thrown = catchThrowable(
                () -> runtime.close(effort, "APPROVED", "FINAL_APPROVED", NOW));

        assertThat(thrown)
                .as("实例 state_version 条件更新影响 0 行时必须抛业务异常")
                .isInstanceOf(BusinessException.class);
    }

    /**
     * 推进实例当前节点指针同样受 state_version 保护：条件更新影响 0 行时必须抛业务异常，
     * 不能把指针改到下一个节点。
     */
    @Test
    void approveFailsWhenInstancePointerConditionalUpdateAffectsNoRow() {
        givenAllConditionalUpdatesSucceed();
        givenInstanceConditionalUpdatesFail();
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task(7001L, 1001L, 21L, "PENDING"));

        Throwable thrown = catchThrowable(() -> runtime.approve(effort, 21L, "同意", NOW));

        assertThat(thrown)
                .as("实例 state_version 条件更新影响 0 行时必须抛业务异常")
                .isInstanceOf(BusinessException.class);
    }

    // ----------------------------------------------------------- 审批超时（§3.1）

    /**
     * 文档口径（workflow-runtime.md §2.1 / §3.1）：deadline_at 为审批截止时间，
     * 到期时应写 current_state=TERMINATED、terminal_reason=APPROVAL_TIMEOUT（不新增 TIMED_OUT），
     * 已过期实例不得再被正常审批推进。
     * 所有桩都 lenient：实现可以在加载节点/任务之前就判定超时。
     */
    @Test
    void approveFailsWhenDeadlineExpired() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        effort.setDeadlineAt(NOW.minusMinutes(1));
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        WorkEffortPartyAssignment task = task(7001L, 1001L, 21L, "PENDING");
        lenient().when(nodeMapper.selectById(1001L)).thenReturn(first);
        lenient().when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second));
        lenient().when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task);

        Throwable thrown = catchThrowable(() -> runtime.approve(effort, 21L, "同意", NOW));

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(thrown)
                .as("deadline_at 已过期时审批动作必须被业务异常拒绝")
                .isInstanceOf(BusinessException.class);
        softly.assertThat(task.getStatus())
                .as("超时后不得把任务写成人工同意/拒绝终态")
                .isNotIn("APPROVED", "REJECTED");
        softly.assertThat(first.getState())
                .as("超时后不得把当前节点标记完成")
                .isNotEqualTo("COMPLETED");
        softly.assertThat(second.getState())
                .as("超时后不得推进到下一个节点")
                .isNotEqualTo("RUNNING");
        softly.assertThat(insertedActions())
                .extracting(WorkEffortStatus::getActionType)
                .as("超时终止不得产生 APPROVE 流水")
                .doesNotContain("APPROVE");
        softly.assertAll();
    }

    /**
     * 未到期（deadline_at 在未来）时审批必须正常推进，作为超时判定的回归保护。
     */
    @Test
    void approveSucceedsBeforeDeadline() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        effort.setDeadlineAt(NOW.plusHours(2));
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        WorkEffortPartyAssignment task = task(7001L, 1001L, 21L, "PENDING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task);

        WorkflowRuntimeService.Advance advance = runtime.approve(effort, 21L, "同意", NOW);

        assertThat(advance.nextNode()).isSameAs(second);
        assertThat(task.getStatus()).isEqualTo("APPROVED");
        assertThat(task.getActionVersion()).isEqualTo(1);
        assertThat(first.getState()).isEqualTo("COMPLETED");
        assertThat(second.getState()).isEqualTo("RUNNING");
        // 未到期不应把实例写为终止态
        assertThat(effort.getCurrentState()).isEqualTo("PENDING");
        assertThat(insertedActions())
                .extracting(WorkEffortStatus::getActionType)
                .contains("APPROVE");
    }

    // ------------------------------------------------------- 任务终态语义（§3.2）

    /**
     * 文档口径（workflow-runtime.md §3.2）：人工同意写入任务状态 {@code APPROVED}
     * （{@code DONE} 只用于同节点其余任务的收尾），并写 completed_at、action_version +1。
     */
    @Test
    void approveWritesApprovedStatusOnActedTask() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        WorkEffortPartyAssignment task = task(7001L, 1001L, 21L, "PENDING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task);

        runtime.approve(effort, 21L, "同意", NOW);

        assertThat(task.getStatus())
                .as("人工同意必须写 APPROVED 而不是 DONE")
                .isEqualTo("APPROVED");
        assertThat(task.getCompletedAt()).isEqualTo(NOW);
        assertThat(task.getActionVersion()).isEqualTo(1);
        assertThat(insertedActions())
                .extracting(WorkEffortStatus::getActionType)
                .contains("APPROVE");
    }

    /**
     * 文档口径（workflow-runtime.md §3.2）：人工拒绝写入任务状态 {@code REJECTED}，并写 completed_at。
     */
    @Test
    void rejectWritesRejectedStatusOnActedTask() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        WorkEffortNode second = node(1002L, "ADMIN", "系统管理员", 2, "WAITING");
        WorkEffortPartyAssignment task = task(7001L, 1001L, 21L, "PENDING");
        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, second));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task);

        runtime.reject(effort, 21L, "金额超标", NOW);

        assertThat(task.getStatus())
                .as("人工拒绝必须写 REJECTED 而不是 DONE")
                .isEqualTo("REJECTED");
        assertThat(task.getCompletedAt()).isEqualTo(NOW);
        assertThat(insertedActions())
                .extracting(WorkEffortStatus::getActionType)
                .contains("REJECT");
    }

    // --------------------------------------------------------------------- 辅助

    private void givenAutoIds() {
        AtomicLong nodeIds = new AtomicLong(1000L);
        AtomicLong taskIds = new AtomicLong(7000L);
        doAnswer(invocation -> {
            invocation.getArgument(0, WorkEffort.class).setId(500L);
            return 1;
        }).when(effortMapper).insert(any(WorkEffort.class));
        doAnswer(invocation -> {
            invocation.getArgument(0, WorkEffortNode.class).setId(nodeIds.incrementAndGet());
            return 1;
        }).when(nodeMapper).insert(any(WorkEffortNode.class));
        doAnswer(invocation -> {
            invocation.getArgument(0, WorkEffortPartyAssignment.class).setId(taskIds.incrementAndGet());
            return 1;
        }).when(assignmentMapper).insert(any(WorkEffortPartyAssignment.class));
    }

    private WorkEffortStatus recordedAction() {
        ArgumentCaptor<WorkEffortStatus> captor = ArgumentCaptor.forClass(WorkEffortStatus.class);
        verify(statusMapper).insert(captor.capture());
        return captor.getValue();
    }

    /**
     * 已写入的操作流水（按调用记录取，不依赖具体方法名匹配器）。
     */
    private List<WorkEffortStatus> insertedActions() {
        return mockingDetails(statusMapper).getInvocations().stream()
                .filter(invocation -> "insert".equals(invocation.getMethod().getName()))
                .map(invocation -> invocation.getArgument(0))
                .filter(WorkEffortStatus.class::isInstance)
                .map(WorkEffortStatus.class::cast)
                .toList();
    }

    /**
     * 让所有"条件更新"都命中 1 行。生产实现用 update(null, LambdaUpdateWrapper) 做条件更新
     * （entity 为 null、字段走 set），这里同时照顾 update(null, wrapper) 与 updateById(entity)/
     * update(entity, wrapper) 三种写法，使成功路径断言不绑定具体 mapper 方法；lenient 避免被判无用桩。
     */
    private void givenAllConditionalUpdatesSucceed() {
        lenient().when(assignmentMapper.update(isNull(), any())).thenReturn(1);
        lenient().when(effortMapper.update(isNull(), any())).thenReturn(1);
        lenient().when(assignmentMapper.updateById(any(WorkEffortPartyAssignment.class))).thenReturn(1);
        lenient().when(assignmentMapper.update(any(WorkEffortPartyAssignment.class), any(Wrapper.class)))
                .thenReturn(1);
        lenient().when(nodeMapper.updateById(any(WorkEffortNode.class))).thenReturn(1);
        lenient().when(nodeMapper.update(any(WorkEffortNode.class), any(Wrapper.class))).thenReturn(1);
        lenient().when(effortMapper.updateById(any(WorkEffort.class))).thenReturn(1);
        lenient().when(effortMapper.update(any(WorkEffort.class), any(Wrapper.class))).thenReturn(1);
        lenient().when(statusMapper.insert(any(WorkEffortStatus.class))).thenReturn(1);
    }

    /**
     * 让实例的条件更新影响 0 行（模拟 state_version 已被并发推进）。
     */
    private void givenInstanceConditionalUpdatesFail() {
        lenient().when(effortMapper.update(isNull(), any())).thenReturn(0);
        lenient().when(effortMapper.updateById(any(WorkEffort.class))).thenReturn(0);
        lenient().when(effortMapper.update(any(WorkEffort.class), any(Wrapper.class))).thenReturn(0);
    }

    /**
     * 统计某个 mapper 上的写操作调用次数（update / updateById），用于断言"冲突后不得继续推进"。
     */
    private long updateCalls(Object mapper) {
        return mockingDetails(mapper).getInvocations().stream()
                .filter(invocation -> "updateById".equals(invocation.getMethod().getName())
                        || "update".equals(invocation.getMethod().getName()))
                .count();
    }

    private static ResolvedFlow twoNodeFlow() {
        return new ResolvedFlow(77L, "PURCHASE_DEFAULT", 1, "{}", List.of(
                new ResolvedNode("DEPT_MANAGER", "部门主管", 101L, List.of(approver(21L, "manager", "主管"))),
                new ResolvedNode("ADMIN", "系统管理员", 102L, List.of(approver(31L, "admin", null)))));
    }

    private static SysUser approver(long id, String username, String nickname) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setUsername(username);
        user.setNickname(nickname);
        user.setStatus(0);
        return user;
    }

    // ------------------------------------------------------- transition routing

    @Test
    void approveFollowsConfiguredTransitionByCondition() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        effort.setFlowVersionId(77L);

        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        first.setNodeDefinitionId(101L);
        WorkEffortNode finance = node(1002L, "FINANCE", "财务审批", 2, "WAITING");
        finance.setNodeDefinitionId(102L);
        WorkEffortNode manager = node(1003L, "GM", "总经理", 3, "WAITING");
        manager.setNodeDefinitionId(103L);

        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first, finance, manager));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task(7001L, 1001L, 21L, "PENDING"));
        when(transitionMapper.findByFrom(77L, 101L)).thenReturn(List.of(
                transition(301L, 101L, 103L,
                        "{\"field\":\"total_amount\",\"op\":\"gt\",\"value\":5000}", 0),
                transition(302L, 101L, 102L, null, 1)));

        WorkflowRuntimeService.Advance advance = runtime.approve(
                effort, 21L, "同意", Map.of("total_amount", 6000), NOW);

        assertThat(advance.nextNode()).isSameAs(manager);
        assertThat(manager.getState()).isEqualTo("RUNNING");
        assertThat(finance.getState()).isEqualTo("WAITING");
    }

    @Test
    void approveBlocksWhenNoTransitionMatches() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        effort.setFlowVersionId(77L);

        WorkEffortNode first = node(1001L, "DEPT_MANAGER", "部门主管", 1, "RUNNING");
        first.setNodeDefinitionId(101L);

        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task(7001L, 1001L, 21L, "PENDING"));
        when(transitionMapper.findByFrom(77L, 101L)).thenReturn(List.of(
                transition(301L, 101L, 103L,
                        "{\"field\":\"total_amount\",\"op\":\"gt\",\"value\":5000}", 0)));

        assertThatThrownBy(() -> runtime.approve(
                effort, 21L, "同意", Map.of("total_amount", 100), NOW))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("没有匹配的流转条件");
    }

    @Test
    void approveToEndReturnsNullNextNode() {
        givenAllConditionalUpdatesSucceed();
        WorkEffort effort = effort(500L, 1001L);
        effort.setFlowVersionId(77L);

        WorkEffortNode first = node(1001L, "FINANCE", "财务审批", 1, "RUNNING");
        first.setNodeDefinitionId(101L);

        when(nodeMapper.selectById(1001L)).thenReturn(first);
        when(nodeMapper.findByInstance(500L)).thenReturn(List.of(first));
        when(assignmentMapper.findPending(1001L, 21L)).thenReturn(task(7001L, 1001L, 21L, "PENDING"));
        when(transitionMapper.findByFrom(77L, 101L)).thenReturn(List.of(
                transition(301L, 101L, 999L, null, 0)));

        WorkflowRuntimeService.Advance advance = runtime.approve(effort, 21L, "同意", NOW);

        // 流转命中 END，但 END 没有节点实例，应返回 null 由调用方收尾，而不是报“没有匹配的流转条件”
        assertThat(advance.nextNode()).isNull();
    }

    private static WorkflowTransition transition(long id, long from, long to,
                                                  String expression, int priority) {
        WorkflowTransition transition = new WorkflowTransition();
        transition.setId(id);
        transition.setFlowVersionId(77L);
        transition.setFromNodeId(from);
        transition.setToNodeId(to);
        transition.setConditionType(expression == null ? "ALWAYS" : "AMOUNT_BRANCH");
        transition.setConditionExpr(expression);
        transition.setPriority(priority);
        return transition;
    }

    private static WorkEffort effort(long id, Long currentNodeInstanceId) {
        WorkEffort effort = new WorkEffort();
        effort.setId(id);
        effort.setOrderId(1L);
        effort.setCurrentState("PENDING");
        effort.setCurrentNodeInstanceId(currentNodeInstanceId);
        effort.setCurrentChangeId(55L);
        effort.setRoundNo(1);
        return effort;
    }

    private static WorkEffortNode node(long id, String code, String name, int order, String state) {
        WorkEffortNode node = new WorkEffortNode();
        node.setId(id);
        node.setInstanceId(500L);
        node.setChangeId(55L);
        node.setNodeCode(code);
        node.setNodeName(name);
        node.setNodeType("MANUAL_APPROVAL");
        node.setNodeOrder(order);
        node.setRoundNo(1);
        node.setCompletionMode("ANY");
        node.setState(state);
        return node;
    }

    private static WorkEffortPartyAssignment task(long id, long nodeInstanceId, long assigneeId,
                                                  String status) {
        WorkEffortPartyAssignment task = new WorkEffortPartyAssignment();
        task.setId(id);
        task.setInstanceId(500L);
        task.setNodeInstanceId(nodeInstanceId);
        task.setChangeId(55L);
        task.setAssigneeUserId(assigneeId);
        task.setStatus(status);
        task.setActionVersion(0);
        return task;
    }
}
