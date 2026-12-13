package com.approval.workflow;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 自然键唯一约束：数据库层防重复。
 *
 * <p>断言"同一业务实体插入两次"必须被唯一索引拒绝，而不是静默产生两行。
 * 数据库唯一约束是并发场景下唯一可靠的防线，应用层"先查后插"存在 TOCTOU 窗口。
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        // 独立内存库：避免与其他测试上下文共用 approval 库时重复执行 schema.sql
        "spring.datasource.url=jdbc:h2:mem:approval_natural_key;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
class NaturalKeyUniquenessTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void duplicateNodeInstanceIsRejected() {
        long instanceId = 900_001L;
        jdbc.update("delete from work_effort_node where instance_id = ?", instanceId);

        String insert = """
                insert into work_effort_node
                    (instance_id, node_code, node_type, node_name, change_id, round_no)
                values (?, 'DEPT_MANAGER', 'MANUAL_APPROVAL', '部门主管', 1, 1)
                """;
        jdbc.update(insert, instanceId);

        assertThatThrownBy(() -> jdbc.update(insert, instanceId))
                .as("同一实例、同一节点、同一轮次的重复节点必须被唯一索引拒绝")
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void duplicateTransitionEdgeIsRejected() {
        long versionId = 900_002L;
        jdbc.update("delete from workflow_transition where flow_version_id = ?", versionId);

        String insert = """
                insert into workflow_transition
                    (flow_version_id, from_node_id, to_node_id, condition_type, priority)
                values (?, 11, 12, 'ALWAYS', 0)
                """;
        jdbc.update(insert, versionId);

        assertThatThrownBy(() -> jdbc.update(insert, versionId))
                .as("同一来源节点、同一目标与条件的重复流转必须被唯一索引拒绝")
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void duplicateParticipantRuleIsRejected() {
        long nodeId = 900_003L;
        jdbc.update("delete from workflow_node_participant where node_id = ?", nodeId);

        String insert = """
                insert into workflow_node_participant
                    (node_id, rule_type, source_id, priority, status)
                values (?, 'ROLE', 2, 0, 0)
                """;
        jdbc.update(insert, nodeId);

        assertThatThrownBy(() -> jdbc.update(insert, nodeId))
                .as("同一节点、同一规则类型、同一来源的重复办理人规则必须被唯一索引拒绝")
                .isInstanceOf(DuplicateKeyException.class);
    }
}
