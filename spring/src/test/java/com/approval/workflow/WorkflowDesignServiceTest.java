package com.approval.workflow;

import com.approval.common.BusinessException;
import com.approval.workflow.dto.FlowPackageRequest;
import com.approval.workflow.dto.WorkflowVersionSaveRequest;
import com.approval.workflow.dto.WorkflowVersionSaveRequest.ActivityRequest;
import com.approval.workflow.dto.WorkflowVersionSaveRequest.TransitionRequest;
import com.approval.workflow.service.WorkflowDesignService;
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
 * 流程设计：创建模板、保存草稿、发布与版本切换。
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:approval_design;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
class WorkflowDesignServiceTest {

    @Autowired
    private WorkflowDesignService designService;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        jdbc.update("delete from workflow_transition");
        jdbc.update("delete from workflow_activity");
        jdbc.update("delete from workflow_process");
        jdbc.update("delete from workflow_package");
    }

    private long nodeId(String code) {
        Long id = jdbc.queryForObject("select id from workflow_node where code = ?", Long.class, code);
        return id == null ? 0L : id;
    }

    private WorkflowVersionSaveRequest validRequest() {
        long manager = nodeId("DEPT_MANAGER_APPROVAL");
        long finance = nodeId("FINANCE_APPROVAL");
        return new WorkflowVersionSaveRequest("SUBMIT",
                List.of(
                        new ActivityRequest("SUBMIT", "SUBMIT", "提交", 1, null, "{}"),
                        new ActivityRequest("DEPT_MANAGER", "NODE", "部门主管", 2, manager, "{}"),
                        new ActivityRequest("FINANCE", "NODE", "财务审批", 3, finance, "{}"),
                        new ActivityRequest("END", "END", "结束", 4, null, "{}")),
                List.of(
                        new TransitionRequest("SUBMIT", "DEPT_MANAGER", "ALWAYS", null, 0),
                        new TransitionRequest("DEPT_MANAGER", "FINANCE", "ALWAYS", null, 0),
                        new TransitionRequest("FINANCE", "END", "ALWAYS", null, 0)));
    }

    @Test
    void createSaveAndPublish() {
        Long flowId = designService.createPackage(new FlowPackageRequest(
                "TEST_FLOW", "测试流程", "PURCHASE", null));
        Long versionId = designService.createVersion(flowId);

        designService.saveVersion(versionId, validRequest());
        assertThat(statusOf(versionId)).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("select count(*) from workflow_activity where flow_version_id = ?",
                Integer.class, versionId)).isEqualTo(4);

        designService.publish(versionId);
        assertThat(statusOf(versionId)).isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("select published_at from workflow_process where id = ?",
                Object.class, versionId)).isNotNull();
    }

    @Test
    void publishedVersionCannotBeEdited() {
        Long flowId = designService.createPackage(new FlowPackageRequest(
                "TEST_FLOW", "测试流程", "PURCHASE", null));
        Long versionId = designService.createVersion(flowId);
        designService.saveVersion(versionId, validRequest());
        designService.publish(versionId);

        assertThatThrownBy(() -> designService.saveVersion(versionId, validRequest()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("只有草稿版本");
    }

    @Test
    void publishingNewVersionDisablesPrevious() {
        Long flowId = designService.createPackage(new FlowPackageRequest(
                "TEST_FLOW", "测试流程", "PURCHASE", null));
        Long first = designService.createVersion(flowId);
        designService.saveVersion(first, validRequest());
        designService.publish(first);

        Long second = designService.createVersion(flowId);
        designService.saveVersion(second, validRequest());
        designService.publish(second);

        assertThat(statusOf(first)).isEqualTo("DISABLED");
        assertThat(statusOf(second)).isEqualTo("PUBLISHED");
    }

    @Test
    void invalidDefinitionIsRejectedOnSave() {
        Long flowId = designService.createPackage(new FlowPackageRequest(
                "TEST_FLOW", "测试流程", "PURCHASE", null));
        Long versionId = designService.createVersion(flowId);

        WorkflowVersionSaveRequest broken = new WorkflowVersionSaveRequest("SUBMIT",
                List.of(new ActivityRequest("SUBMIT", "SUBMIT", "提交", 1, null, "{}")),
                List.of());

        assertThatThrownBy(() -> designService.saveVersion(versionId, broken))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("END");
        assertThat(statusOf(versionId)).isEqualTo("DRAFT");
    }

    private String statusOf(Long versionId) {
        return jdbc.queryForObject("select status from workflow_process where id = ?",
                String.class, versionId);
    }
}
