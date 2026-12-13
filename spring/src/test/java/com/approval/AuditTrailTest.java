package com.approval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 审计能力用例：@Audit 切面成功/失败落库、登出落库、查询权限、密码不落审计。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuditTrailTest {

    private static final String ADMIN = "admin";
    private static final String ADMIN_PASSWORD = "TestAdmin@12345";
    private static final String PROBE_PASSWORD = "AuditProbe@2026";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SessionRegistry sessionRegistry;

    @BeforeEach
    void resetAuditTrail() {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            sessionRegistry.getAllSessions(principal, false).forEach(SessionInformation::expireNow);
        }
        jdbc.update("delete from sys_audit_log");
    }

    @Test
    void businessSuccessIsAuditedWithTargetAndRequestInfo() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);

        String code = uniqueCode();
        long id = createDepartment(browser, code);

        Map<String, Object> row = jdbc.queryForMap(
                "select * from sys_audit_log where event_type = 'DEPARTMENT_CREATED' and target_id = ?",
                String.valueOf(id));
        assertThat(row.get("category")).isEqualTo("OPER");
        assertThat(row.get("result")).isEqualTo("SUCCESS");
        assertThat(row.get("module")).isEqualTo("部门管理");
        assertThat(row.get("action")).isEqualTo("新增部门");
        assertThat(row.get("actor_name")).isEqualTo(ADMIN);
        assertThat(row.get("request_uri")).isEqualTo("/api/system/departments");
        assertThat(row.get("duration_ms")).isNotNull();
        assertThat(row.get("trace_id")).as("trace_id 应与请求串联").isNotNull();
    }

    @Test
    void businessFailureIsAuditedWithErrorCode() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);

        String code = uniqueCode();
        createDepartment(browser, code);
        createDepartmentRaw(browser, code).andExpect(status().isConflict());

        Map<String, Object> row = jdbc.queryForMap(
                "select * from sys_audit_log where event_type = 'DEPARTMENT_CREATED' and result = 'FAILED'");
        assertThat(row.get("error_code")).isNotNull();
        assertThat(row.get("error_msg")).isNotNull();
        assertThat(row.get("http_status")).isEqualTo(409);
    }

    @Test
    void logoutIsAudited() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);

        mockMvc.perform(post("/api/auth/logout")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token()))
                .andExpect(status().isOk());

        Integer count = jdbc.queryForObject(
                "select count(*) from sys_audit_log where event_type = 'LOGOUT' and actor_name = ?",
                Integer.class, ADMIN);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void auditQueryRequiresDedicatedPermission() throws Exception {
        Browser admin = openBrowser();
        login(admin, ADMIN, ADMIN_PASSWORD);
        String probeUser = "probe" + UUID.randomUUID().toString().substring(0, 8);
        createUser(admin, probeUser);

        Browser probe = openBrowser();
        login(probe, probeUser, PROBE_PASSWORD);

        mockMvc.perform(get("/api/audit/logs").session(probe.session()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/audit/logs").session(admin.session()))
                .andExpect(status().isOk());
    }

    @Test
    void auditQueryFiltersByEventType() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);
        createDepartment(browser, uniqueCode());

        MvcResult result = mockMvc.perform(get("/api/audit/logs")
                        .param("eventType", "DEPARTMENT_CREATED")
                        .session(browser.session()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(body.path("data").path("total").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(body.path("data").path("records").get(0).path("eventType").asText())
                .isEqualTo("DEPARTMENT_CREATED");
    }

    @Test
    void invalidQueryTimeReturnsBadRequest() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);

        mockMvc.perform(get("/api/audit/logs")
                        .param("startTime", "not-a-date")
                        .session(browser.session()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unsupportedAuditMethodReturnsMethodNotAllowed() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);

        mockMvc.perform(delete("/api/audit/logs")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token()))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void auditViewExposesUserAgent() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);
        long id = createDepartment(browser, uniqueCode());

        MvcResult result = mockMvc.perform(get("/api/audit/logs")
                        .param("eventType", "DEPARTMENT_CREATED")
                        .param("targetId", String.valueOf(id))
                        .session(browser.session()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode record = objectMapper.readTree(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("records").get(0);
        assertThat(record.path("userAgent").asText()).isEqualTo("AuditProbe/1.0");
    }

    @Test
    void loginLogQueryUsesPartialUsernameAndDefaultPageSize() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);

        MvcResult result = mockMvc.perform(get("/api/system/login-logs")
                        .param("username", "adm")
                        .session(browser.session()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertThat(data.path("size").asLong()).isEqualTo(20);
        assertThat(data.path("records").toString()).contains(ADMIN);
    }

    @Test
    void forbiddenWriteIsAudited() throws Exception {
        Browser admin = openBrowser();
        login(admin, ADMIN, ADMIN_PASSWORD);
        String probeUser = "probe" + UUID.randomUUID().toString().substring(0, 8);
        createUser(admin, probeUser);

        Browser probe = openBrowser();
        login(probe, probeUser, PROBE_PASSWORD);
        mockMvc.perform(get("/api/audit/logs/export").session(probe.session()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/system/login-logs/export").session(probe.session()))
                .andExpect(status().isForbidden());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", uniqueCode());
        body.put("name", "越权部门");
        mockMvc.perform(post("/api/system/departments")
                        .session(probe.session())
                        .header(probe.headerName(), probe.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isForbidden());

        Integer count = jdbc.queryForObject(
                "select count(*) from sys_audit_log where event_type = 'ACCESS_DENIED' "
                        + "and actor_name = ? and request_uri = '/api/system/departments'",
                Integer.class, probeUser);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void auditQueryFiltersByModuleAndAction() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);
        createDepartment(browser, uniqueCode());

        MvcResult result = mockMvc.perform(get("/api/audit/logs")
                        .param("module", "部门管理")
                        .param("action", "新增部门")
                        .session(browser.session()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertThat(data.path("total").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(data.path("records").get(0).path("module").asText()).isEqualTo("部门管理");
    }

    @Test
    void roleUpdateWritesBeforeAndAfter() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);
        String code = "ROLE_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        long roleId = createRole(browser, code, List.of(1L, 2L));
        updateRole(browser, roleId, code, List.of(1L));

        String extra = jdbc.queryForObject(
                "select extra from sys_audit_log where event_type = 'ROLE_UPDATED' and target_id = ?",
                String.class, String.valueOf(roleId));
        assertThat(extra).contains("before").contains("after").contains("permissionIds");

        mockMvc.perform(delete("/api/system/roles/" + roleId)
                        .session(browser.session())
                        .header(browser.headerName(), browser.token()))
                .andExpect(status().isOk());
    }

    @Test
    void auditExportRequiresPermissionAndWritesAudit() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);
        createDepartment(browser, uniqueCode());

        MvcResult result = mockMvc.perform(get("/api/audit/logs/export")
                        .session(browser.session()))
                .andExpect(status().isOk())
                .andReturn();
        String csv = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("时间").contains("DEPARTMENT_CREATED");
        Integer exports = jdbc.queryForObject(
                "select count(*) from sys_audit_log where event_type = 'AUDIT_EXPORTED'",
                Integer.class);
        assertThat(exports).isEqualTo(1);
    }

    @Test
    void loginLogExportWritesAudit() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);

        MvcResult result = mockMvc.perform(get("/api/system/login-logs/export")
                        .session(browser.session()))
                .andExpect(status().isOk())
                .andReturn();
        String csv = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("用户名").contains(ADMIN);
        Integer exports = jdbc.queryForObject(
                "select count(*) from sys_audit_log where event_type = 'EXPORT_LOGIN_LOG'",
                Integer.class);
        assertThat(exports).isEqualTo(1);
    }

    @Test
    void invalidRequestIsAudited() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", "lower_case");
        body.put("name", "坏部门编码");
        mockMvc.perform(post("/api/system/departments")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest());

        Integer count = jdbc.queryForObject(
                "select count(*) from sys_audit_log where event_type = 'REQUEST_INVALID'",
                Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void passwordNeverLandsInAudit() throws Exception {
        Browser browser = openBrowser();
        login(browser, ADMIN, ADMIN_PASSWORD);
        String probeUser = "probe" + UUID.randomUUID().toString().substring(0, 8);
        createUser(browser, probeUser);

        Integer leaked = jdbc.queryForObject(
                "select count(*) from sys_audit_log where coalesce(detail, '') like ? "
                        + "or coalesce(extra, '') like ? or coalesce(error_msg, '') like ?",
                Integer.class, "%" + PROBE_PASSWORD + "%", "%" + PROBE_PASSWORD + "%",
                "%" + PROBE_PASSWORD + "%");
        assertThat(leaked).as("审计不得包含明文密码").isZero();
    }

    // ------------------------------------------------------------------ 辅助

    private String uniqueCode() {
        return "AUDIT_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }

    private Browser openBrowser() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        return new Browser(session,
                body.path("data").path("headerName").asText(),
                body.path("data").path("token").asText());
    }

    private void login(Browser browser, String username, String password) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", username);
        body.put("password", password);
        mockMvc.perform(post("/api/auth/login")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk());
    }

    private long createDepartment(Browser browser, String code) throws Exception {
        MvcResult result = createDepartmentRaw(browser, code)
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").asLong();
    }

    private ResultActions createDepartmentRaw(Browser browser, String code) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("name", "审计测试部门");
        return mockMvc.perform(post("/api/system/departments")
                .session(browser.session())
                .header(browser.headerName(), browser.token())
                .header("User-Agent", "AuditProbe/1.0")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private long createRole(Browser browser, String code, List<Long> permissionIds) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("name", "审计测试角色");
        body.put("status", 0);
        body.put("dataScope", "SELF");
        body.put("permissionIds", permissionIds);
        MvcResult result = mockMvc.perform(post("/api/system/roles")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").asLong();
    }

    private void updateRole(Browser browser, long roleId, String code, List<Long> permissionIds) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("name", "审计测试角色");
        body.put("status", 0);
        body.put("dataScope", "SELF");
        body.put("permissionIds", permissionIds);
        mockMvc.perform(put("/api/system/roles/" + roleId)
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk());
    }

    private void createUser(Browser browser, String username) throws Exception {
        Long userRoleId = jdbc.queryForObject("select id from sys_role where code = 'STAFF'", Long.class);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", username);
        body.put("password", PROBE_PASSWORD);
        body.put("nickname", "审计探针");
        body.put("status", 0);
        body.put("roleIds", new Long[]{userRoleId});
        mockMvc.perform(post("/api/system/users")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk());
    }

    private record Browser(MockHttpSession session, String headerName, String token) {
    }
}
