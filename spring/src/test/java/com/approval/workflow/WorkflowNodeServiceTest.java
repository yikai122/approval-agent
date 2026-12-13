package com.approval.workflow;

import com.approval.common.BusinessException;
import com.approval.workflow.dto.NodeLibraryRequest;
import com.approval.workflow.dto.NodeLibraryView;
import com.approval.workflow.dto.NodeParticipantRequest;
import com.approval.workflow.service.WorkflowNodeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 节点管理：节点库增删改查与办理人配置校验。
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:approval_node;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
class WorkflowNodeServiceTest {

    @Autowired
    private WorkflowNodeService nodeService;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        jdbc.update("update workflow_activity set node_id = null");
        jdbc.update("delete from workflow_node_participant");
        jdbc.update("delete from workflow_node");
    }

    private static NodeLibraryRequest manual(String code, List<NodeParticipantRequest> participants) {
        return new NodeLibraryRequest(code, "节点-" + code, "MANUAL", null, "{}", 0, participants);
    }

    @Test
    void createAndReadManualNode() {
        Long id = nodeService.create(manual("FINANCE_APPROVAL", List.of(
                new NodeParticipantRequest("DEPT", null, "ALL", false, 0))));

        NodeLibraryView view = nodeService.get(id);
        assertThat(view.code()).isEqualTo("FINANCE_APPROVAL");
        assertThat(view.executorType()).isEqualTo("MANUAL");
        assertThat(view.participants()).hasSize(1);
        assertThat(view.participants().get(0).deptScope()).isEqualTo("ALL");
        assertThat(view.participants().get(0).sourceName()).isEqualTo("申请人所在部门");
    }

    @Test
    void manualNodeWithoutParticipantIsRejected() {
        assertThatThrownBy(() -> nodeService.create(manual("EMPTY_NODE", List.of())))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("办理人");
    }

    @Test
    void agentNodeWithParticipantIsRejected() {
        NodeLibraryRequest request = new NodeLibraryRequest("AGENT_NODE", "Agent 预审", "AGENT",
                null, "{\"agent\":{\"profileCode\":\"PRE_REVIEW\"}}", 0,
                List.of(new NodeParticipantRequest("DEPT", null, "MANAGER", false, 0)));

        assertThatThrownBy(() -> nodeService.create(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Agent");
    }

    @Test
    void duplicateCodeIsRejected() {
        nodeService.create(manual("DUP_NODE", List.of(
                new NodeParticipantRequest("DEPT", null, "MANAGER", false, 0))));

        assertThatThrownBy(() -> nodeService.create(manual("dup_node", List.of(
                new NodeParticipantRequest("DEPT", null, "MANAGER", false, 0)))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已存在");
    }

    @Test
    void referencedNodeCannotBeDeleted() {
        Long id = nodeService.create(manual("USED_NODE", List.of(
                new NodeParticipantRequest("DEPT", null, "MANAGER", false, 0))));
        jdbc.update("update workflow_activity set node_id = ? where node_code = 'DEPT_MANAGER'", id);

        assertThatThrownBy(() -> nodeService.delete(id))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("引用");
    }

    @Test
    void unreferencedNodeCanBeDeleted() {
        Long id = nodeService.create(manual("TEMP_NODE", List.of(
                new NodeParticipantRequest("DEPT", null, "MANAGER", false, 0))));

        nodeService.delete(id);

        assertThatThrownBy(() -> nodeService.get(id))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在");
    }

    @Test
    void participantRuleRequiresUserWhenUserRule() {
        assertThatThrownBy(() -> nodeService.create(manual("USER_NODE", List.of(
                new NodeParticipantRequest("USER", null, "MANAGER", false, 0)))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户");
    }
}
