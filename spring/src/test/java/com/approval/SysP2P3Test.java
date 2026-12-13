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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 剩余项回归：解锁生效、权限资源完整回显、停用权限不授权。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SysP2P3Test {

    private static final String ADMIN_PASSWORD = "TestAdmin@12345";
    private static final String PASSWORD = "P2Pass@123456";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SessionRegistry sessionRegistry;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void reset() {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            for (SessionInformation information : sessionRegistry.getAllSessions(principal, false)) {
                information.expireNow();
                sessionRegistry.removeSessionInformation(information.getSessionId());
            }
        }
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username like 'p2%')");
        jdbc.update("delete from sys_user where username like 'p2%'");
        jdbc.update("delete from sys_role_permission where permission_id in "
                + "(select id from sys_permission where code like 'p2:%')");
        jdbc.update("delete from sys_permission where code like 'p2:%' or route_path = '/p2-menu'");
        jdbc.update("update sys_permission set status = 0 where code = 'system:user:list'");
        jdbc.update("merge into sys_permission (code, name, type) key (code) "
                + "values ('system:permission:list', '资源-查询', 'API')");
        jdbc.update("insert into sys_role_permission (role_id, permission_id) "
                + "select r.id, p.id from sys_role r cross join sys_permission p "
                + "where r.code = 'ADMIN' and p.code = 'system:permission:list' "
                + "and not exists (select 1 from sys_role_permission x "
                + "where x.role_id = r.id and x.permission_id = p.id)");
        jdbc.update("update sys_user set failed_attempts = 0, locked_until = null where username = 'admin'");
    }

    @Test
    void unlockClearsLockedUntil() throws Exception {
        Browser admin = login("admin", ADMIN_PASSWORD);
        Long victimId = createUser(admin, "p2_victim");

        jdbc.update("update sys_user set failed_attempts = 5, locked_until = ? where id = ?",
                OffsetDateTime.now().plusMinutes(15), victimId);

        mockMvc.perform(put("/api/system/users/" + victimId + "/unlock")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token()))
                .andExpect(status().isOk());

        Object lockedUntil = jdbc.queryForObject(
                "select locked_until from sys_user where id = ?", Object.class, victimId);
        assertThat(lockedUntil).as("解锁后 locked_until 必须为空").isNull();

        Browser victim = login("p2_victim", PASSWORD);
        mockMvc.perform(get("/api/auth/me").session(victim.session()))
                .andExpect(status().isOk());
    }

    @Test
    void permissionTreeExposesEditableFields() throws Exception {
        Browser admin = login("admin", ADMIN_PASSWORD);
        jdbc.update("insert into sys_permission (name, type, route_path, visible, status, sort) "
                + "values ('P2 菜单', 'MENU', '/p2-menu', true, 0, 0)");
        Long menuId = jdbc.queryForObject(
                "select id from sys_permission where route_path = '/p2-menu'", Long.class);
        jdbc.update("insert into sys_permission (parent_id, name, type, code, visible, status, sort) "
                + "values (?, 'P2 接口', 'API', 'p2:test:view', true, 0, 0)", menuId);

        MvcResult result = mockMvc.perform(get("/api/system/permissions/tree")
                        .session(admin.session()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode tree = objectMapper.readTree(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        JsonNode apiNode = findNode(tree, "code", "p2:test:view");

        assertThat(apiNode).as("资源树应包含 p2:test:view").isNotNull();
        assertThat(apiNode.has("code")).as("树节点必须返回 code，供编辑回显").isTrue();
        assertThat(apiNode.path("code").asText()).isEqualTo("p2:test:view");
        assertThat(apiNode.has("status")).as("树节点必须返回 status").isTrue();
        assertThat(apiNode.has("visible")).as("树节点必须返回 visible").isTrue();
    }

    @Test
    void disabledPermissionIsNotGranted() throws Exception {
        Browser admin = login("admin", ADMIN_PASSWORD);
        Long victimId = createUser(admin, "p2_victim");
        Long userRoleId = jdbc.queryForObject("select id from sys_role where code = 'USER'", Long.class);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", victimId, userRoleId);
        jdbc.update("update sys_permission set status = 1 where code = 'system:user:list'");
        try {
            Browser victim = login("p2_victim", PASSWORD);
            MvcResult result = mockMvc.perform(get("/api/auth/me").session(victim.session()))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode permissions = objectMapper.readTree(
                    result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .path("data").path("permissions");
            boolean granted = false;
            for (JsonNode item : permissions) {
                if ("system:user:list".equals(item.asText())) {
                    granted = true;
                }
            }
            assertThat(granted).as("停用的权限码不应进入登录用户权限集").isFalse();
        } finally {
            jdbc.update("update sys_permission set status = 0 where code = 'system:user:list'");
        }
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode findNode(JsonNode nodes, String field, String value) {
        for (JsonNode node : nodes) {
            if (value.equals(node.path(field).asText())) {
                return node;
            }
            JsonNode child = findNode(node.path("children"), field, value);
            if (child != null) {
                return child;
            }
        }
        return null;
    }

    private Long createUser(Browser admin, String username) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "username", username, "password", PASSWORD, "nickname", "P2 用户",
                "status", 0, "roleIds", java.util.List.of()));
        MvcResult result = mockMvc.perform(post("/api/system/users")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").asLong();
        jdbc.update("update sys_user set password = ? where id = ?",
                passwordEncoder.encode(PASSWORD), id);
        return id;
    }

    private Browser login(String username, String password) throws Exception {
        Browser browser = openBrowser();
        mockMvc.perform(post("/api/auth/login")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", password))))
                .andExpect(status().isOk());
        return browser;
    }

    private Browser openBrowser() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        return new Browser(session,
                body.path("data").path("headerName").asText(),
                body.path("data").path("token").asText());
    }

    private record Browser(MockHttpSession session, String headerName, String token) {
    }
}
