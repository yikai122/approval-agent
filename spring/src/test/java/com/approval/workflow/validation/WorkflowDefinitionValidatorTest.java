package com.approval.workflow.validation;

import com.approval.common.BusinessException;
import com.approval.workflow.dto.WorkflowVersionSaveRequest.ActivityRequest;
import com.approval.workflow.dto.WorkflowVersionSaveRequest.TransitionRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 流程定义发布前校验。
 */
class WorkflowDefinitionValidatorTest {

    private static ActivityRequest activity(String code, String type, Long nodeId) {
        return new ActivityRequest(code, type, code, null, nodeId, "{}");
    }

    private static TransitionRequest edge(String from, String to, String type, String expr, int priority) {
        return new TransitionRequest(from, to, type, expr, priority);
    }

    private static final List<ActivityRequest> VALID = List.of(
            activity("SUBMIT", "SUBMIT", null),
            activity("DEPT_MANAGER", "NODE", 11L),
            activity("END", "END", null));

    private static final List<TransitionRequest> VALID_EDGES = List.of(
            edge("SUBMIT", "DEPT_MANAGER", "ALWAYS", null, 0),
            edge("DEPT_MANAGER", "END", "ALWAYS", null, 0));

    @Test
    void validDefinitionPasses() {
        assertThatCode(() -> WorkflowDefinitionValidator.validate("SUBMIT", VALID, VALID_EDGES))
                .doesNotThrowAnyException();
    }

    @Test
    void missingEndIsRejected() {
        List<ActivityRequest> activities = List.of(
                activity("SUBMIT", "SUBMIT", null),
                activity("DEPT_MANAGER", "NODE", 11L));

        assertThatThrownBy(() -> WorkflowDefinitionValidator.validate("SUBMIT", activities,
                List.of(edge("SUBMIT", "DEPT_MANAGER", "ALWAYS", null, 0))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("END");
    }

    @Test
    void nodeWithoutLibraryReferenceIsRejected() {
        List<ActivityRequest> activities = List.of(
                activity("SUBMIT", "SUBMIT", null),
                activity("DEPT_MANAGER", "NODE", null),
                activity("END", "END", null));

        assertThatThrownBy(() -> WorkflowDefinitionValidator.validate("SUBMIT", activities, VALID_EDGES))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未绑定节点库");
    }

    @Test
    void duplicatePriorityOnSameSourceIsRejected() {
        List<TransitionRequest> edges = List.of(
                edge("SUBMIT", "DEPT_MANAGER", "ALWAYS", null, 0),
                edge("DEPT_MANAGER", "END", "AMOUNT_BRANCH",
                        "{\"field\":\"total_amount\",\"op\":\"gt\",\"value\":5000}", 0),
                edge("DEPT_MANAGER", "END", "ALWAYS", null, 0));

        assertThatThrownBy(() -> WorkflowDefinitionValidator.validate("SUBMIT", VALID, edges))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("优先级重复");
    }

    @Test
    void invalidConditionIsRejected() {
        List<TransitionRequest> edges = List.of(
                edge("SUBMIT", "DEPT_MANAGER", "ALWAYS", null, 0),
                edge("DEPT_MANAGER", "END", "AMOUNT_BRANCH",
                        "{\"field\":\"unknown_field\",\"op\":\"gt\",\"value\":1}", 0));

        assertThatThrownBy(() -> WorkflowDefinitionValidator.validate("SUBMIT", VALID, edges))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("流转条件非法");
    }

    @Test
    void unreachableNodeIsRejected() {
        List<ActivityRequest> activities = List.of(
                activity("SUBMIT", "SUBMIT", null),
                activity("DEPT_MANAGER", "NODE", 11L),
                activity("ORPHAN", "NODE", 12L),
                activity("END", "END", null));

        assertThatThrownBy(() -> WorkflowDefinitionValidator.validate("SUBMIT", activities, VALID_EDGES))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可达");
    }

    @Test
    void endWithOutgoingEdgeIsRejected() {
        List<TransitionRequest> edges = List.of(
                edge("SUBMIT", "DEPT_MANAGER", "ALWAYS", null, 0),
                edge("DEPT_MANAGER", "END", "ALWAYS", null, 0),
                edge("END", "DEPT_MANAGER", "ALWAYS", null, 1));

        assertThatThrownBy(() -> WorkflowDefinitionValidator.validate("SUBMIT", VALID, edges))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("END");
    }

    @Test
    void duplicateNodeCodeIsRejected() {
        List<ActivityRequest> activities = List.of(
                activity("SUBMIT", "SUBMIT", null),
                activity("DEPT_MANAGER", "NODE", 11L),
                activity("DEPT_MANAGER", "NODE", 12L),
                activity("END", "END", null));

        assertThatThrownBy(() -> WorkflowDefinitionValidator.validate("SUBMIT", activities, VALID_EDGES))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("节点编码重复");
    }
}
