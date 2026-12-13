package com.approval.config;

import com.approval.approval.entity.OrderHeader;
import com.approval.approval.entity.OrderHeaderChange;
import com.approval.approval.entity.OrderItem;
import com.approval.approval.entity.WorkEffort;
import com.approval.approval.entity.WorkEffortNode;
import com.approval.approval.entity.WorkEffortPartyAssignment;
import com.approval.approval.entity.WorkEffortStatus;
import com.approval.audit.SysAuditLog;
import com.approval.common.BaseEntity;
import com.approval.reference.entity.RefBudget;
import com.approval.reference.entity.RefInvoice;
import com.approval.reference.entity.RefPolicy;
import com.approval.reference.entity.RefVendor;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysPermission;
import com.approval.system.entity.SysRole;
import com.approval.system.entity.SysUser;
import com.approval.workflow.entity.WorkflowActivity;
import com.approval.workflow.entity.WorkflowNode;
import com.approval.workflow.entity.WorkflowNodeParticipant;
import com.approval.workflow.entity.WorkflowPackage;
import com.approval.workflow.entity.WorkflowProcess;
import com.approval.workflow.entity.WorkflowTransition;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 表结构一致性测试：以 Flyway 迁移为唯一依据，校验
 * 1) 迁移建出的每张表都存在于测试库；
 * 2) 每个实体的字段都能在对应表里找到列。
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        // 独立内存库：避免与其他测试上下文共用 approval 库时重复执行 schema.sql
        "spring.datasource.url=jdbc:h2:mem:approval_schema;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        // 本用例只解析迁移文本，不执行迁移：H2 不支持 timestamptz / 部分索引
        "spring.flyway.enabled=false"
})
class SchemaConformanceTest {

    private static final Pattern CREATE = Pattern.compile("(?i)create\\s+table\\s+([a-z_][a-z0-9_]*)");
    private static final Pattern DROP = Pattern.compile(
            "(?i)drop\\s+table\\s+(?:if\\s+exists\\s+)?([a-z_][a-z0-9_]*)");
    private static final Pattern RENAME = Pattern.compile(
            "(?i)alter\\s+table\\s+([a-z_][a-z0-9_]*)\\s+rename\\s+to\\s+([a-z_][a-z0-9_]*)");
    private static final Pattern PAIR = Pattern.compile("\\['([a-z_][a-z0-9_]*)',\\s*'([a-z_][a-z0-9_]*)'\\]");

    private static final Map<String, Class<?>> ENTITIES = new LinkedHashMap<>();

    static {
        ENTITIES.put("sys_user", SysUser.class);
        ENTITIES.put("sys_dept", SysDepartment.class);
        ENTITIES.put("sys_role", SysRole.class);
        ENTITIES.put("sys_permission", SysPermission.class);
        ENTITIES.put("sys_dict_type", com.approval.system.entity.SysDictType.class);
        ENTITIES.put("sys_dict_data", com.approval.system.entity.SysDictData.class);
        ENTITIES.put("sys_config", com.approval.system.entity.SysConfig.class);
        ENTITIES.put("sys_post", com.approval.system.entity.SysPost.class);
        ENTITIES.put("sys_audit_log", SysAuditLog.class);
        ENTITIES.put("workflow_package", WorkflowPackage.class);
        ENTITIES.put("workflow_process", WorkflowProcess.class);
        ENTITIES.put("workflow_activity", WorkflowActivity.class);
        ENTITIES.put("workflow_transition", WorkflowTransition.class);
        ENTITIES.put("workflow_node", WorkflowNode.class);
        ENTITIES.put("workflow_node_participant", WorkflowNodeParticipant.class);
        ENTITIES.put("order_header", OrderHeader.class);
        ENTITIES.put("order_header_change", OrderHeaderChange.class);
        ENTITIES.put("order_item", OrderItem.class);
        ENTITIES.put("work_effort", WorkEffort.class);
        ENTITIES.put("work_effort_node", WorkEffortNode.class);
        ENTITIES.put("work_effort_party_assignment", WorkEffortPartyAssignment.class);
        ENTITIES.put("work_effort_status", WorkEffortStatus.class);
        ENTITIES.put("approval_ref_vendor", RefVendor.class);
        ENTITIES.put("approval_ref_invoice", RefInvoice.class);
        ENTITIES.put("approval_ref_budget", RefBudget.class);
        ENTITIES.put("approval_ref_policy", RefPolicy.class);
    }

    @Autowired
    private DataSource dataSource;

    @Test
    void migrationsCreateAllTables() throws Exception {
        Set<String> expected = tablesFromMigrations();
        Set<String> actual = actualTables();

        // V1–V16 共建 26 张、删除 1 张（approval_step），最终 25 张；V19 新增节点库 2 张；V21 删除 workflow_participant，
        // V26 新增字典/参数/岗位 5 张，V27 新增 sys_role_dept，V28 新增 4 张；V30 删除 MFA 恢复码表，共 35 张
        assertThat(expected).hasSize(35);
        assertThat(expected).contains(
                "approval_ref_vendor", "approval_ref_invoice",
                "approval_ref_budget", "approval_ref_policy",
                "approval_job", "approval_agent_node_round",
                "workflow_node", "workflow_node_participant",
                "order_header_change", "work_effort_status");
        assertThat(expected).doesNotContain("workflow_participant", "approval_step", "sys_department");
        assertThat(actual).containsAll(expected);
    }

    @Test
    void entitiesMapToExistingColumns() throws Exception {
        Set<String> actualTables = actualTables();

        for (Map.Entry<String, Class<?>> entry : ENTITIES.entrySet()) {
            String table = entry.getKey();
            assertThat(actualTables).as("表 %s 应存在", table).contains(table);

            Set<String> columns = columnsOf(table);
            for (String column : entityColumns(entry.getValue())) {
                assertThat(columns).as("%s 的列 %s", table, column).contains(column);
            }
        }
    }

    private Set<String> tablesFromMigrations() throws IOException {
        Resource[] resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath:db/migration/V*.sql");
        List<Resource> ordered = new ArrayList<>(Arrays.asList(resources));
        ordered.sort(Comparator.comparingInt(r -> versionOf(r.getFilename())));

        Set<String> tables = new LinkedHashSet<>();
        for (Resource resource : ordered) {
            String sql = resource.getContentAsString(StandardCharsets.UTF_8);
            applyCreates(sql, tables);
            applyRenames(sql, tables);
            applyDrops(sql, tables);
        }
        return tables;
    }

    private void applyCreates(String sql, Set<String> tables) {
        Matcher m = CREATE.matcher(sql);
        while (m.find()) {
            tables.add(m.group(1));
        }
    }

    private void applyRenames(String sql, Set<String> tables) {
        Matcher m = RENAME.matcher(sql);
        while (m.find()) {
            rename(tables, m.group(1), m.group(2));
        }
        Matcher p = PAIR.matcher(sql);
        while (p.find()) {
            rename(tables, p.group(1), p.group(2));
        }
    }

    private void applyDrops(String sql, Set<String> tables) {
        Matcher m = DROP.matcher(sql);
        while (m.find()) {
            tables.remove(m.group(1));
        }
    }

    private void rename(Set<String> tables, String from, String to) {
        if (tables.remove(from)) {
            tables.add(to);
        }
    }

    private int versionOf(String filename) {
        String digits = filename.replaceAll("\\D+", " ").trim().split("\\s+")[0];
        return Integer.parseInt(digits);
    }

    private Set<String> actualTables() throws SQLException {
        Set<String> tables = new HashSet<>();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "select table_name from information_schema.tables where table_schema = 'public'");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                tables.add(rs.getString(1).toLowerCase());
            }
        }
        return tables;
    }

    private Set<String> columnsOf(String table) throws SQLException {
        Set<String> columns = new HashSet<>();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "select column_name from information_schema.columns "
                             + "where table_schema = 'public' and table_name = ?")) {
            ps.setString(1, table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    columns.add(rs.getString(1).toLowerCase());
                }
            }
        }
        return columns;
    }

    private List<String> entityColumns(Class<?> type) {
        List<String> columns = new ArrayList<>();
        Class<?> current = type;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                TableField annotation = field.getAnnotation(TableField.class);
                if (annotation != null && !annotation.exist()) {
                    continue;
                }
                String name;
                if (annotation != null && !annotation.value().isBlank()) {
                    name = annotation.value().replace("\"", "");
                } else {
                    name = camelToSnake(field.getName());
                }
                columns.add(name);
            }
            current = current.getSuperclass();
        }
        return columns;
    }

    private String camelToSnake(String name) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (Character.isUpperCase(ch) && i > 0) {
                sb.append('_');
            }
            sb.append(Character.toLowerCase(ch));
        }
        return sb.toString();
    }

    @Test
    void entityTableNamesMatchRegistry() {
        for (Map.Entry<String, Class<?>> entry : ENTITIES.entrySet()) {
            TableName tableName = entry.getValue().getAnnotation(TableName.class);
            assertThat(tableName).as("%s 缺少 @TableName", entry.getValue().getSimpleName()).isNotNull();
            assertThat(tableName.value()).isEqualTo(entry.getKey());
            assertThat(BaseEntity.class.isAssignableFrom(entry.getValue())).isTrue();
        }
    }
}
