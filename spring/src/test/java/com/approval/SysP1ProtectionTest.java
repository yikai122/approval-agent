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
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P1 回归：管理员保护、内置角色保护、库内吊销、权限/主管变更级联、/auth/me 新鲜度。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SysP1ProtectionTest {

    private static final String ADMIN_PASSWORD = "TestAdmin@12345";
    private static final String DELEGATE_USERNAME = "p1_delegate";
    private static final String VICTIM_USERNAME = "p1_victim";
    private static final String PASSWORD = "P1Pass@123456";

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
                + "(select id from sys_user where username like 'p1%')");
        jdbc.update("update sys_user set dept_id = null where username like 'p1%'");
        jdbc.update("delete from sys_user where username like 'p1%'");
        jdbc.update("delete from sys_role_permission where role_id in "
                + "(select id from sys_role where code in ('P1_DELEGATE', 'MANAGER'))");
        jdbc.update("delete from sys_role where code in ('P1_DELEGATE', 'MANAGER')");
        jdbc.update("delete from sys_role_permission where permission_id in "
                + "(select id from sys_permission where route_path = '/p1-menu')");
        jdbc.update("delete from sys_permission where route_path = '/p1-menu'");
        jdbc.update("delete from sys_dept where code = 'P1DEPT'");
        jdbc.update("update sys_user set failed_attempts = 0, locked_until = null where username = 'admin'");
    }

    @Test
    void lastAdminCannotBeDemoted() throws Exception {
        Browser admin = login("admin", ADMIN_PASSWORD);
        Long adminId = userId("admin");

        mockMvc.perform(put("/api/system/users/" + adminId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nickname", "系统管理员", "roleIds", List.of()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void nonAdminCannotTouchAdminAccount() throws Exception {
        Fixture fixture = seed();
        Browser delegate = login(DELEGATE_USERNAME, PASSWORD);
        Long adminId = fixture.adminId();

        mockMvc.perform(put("/api/system/users/" + adminId)
                        .session(delegate.session())
                        .header(delegate.headerName(), delegate.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nickname", "被改名"))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/system/users/" + adminId + "/password")
                        .session(delegate.session())
                        .header(delegate.headerName(), delegate.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("password", "Takeover@123456"))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/api/system/users/" + adminId)
                        .session(delegate.session())
                        .header(delegate.headerName(), delegate.token()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminPermissionsCannotBeCleared() throws Exception {
        Fixture fixture = seed();
        Browser admin = login("admin", ADMIN_PASSWORD);

        mockMvc.perform(put("/api/system/roles/" + fixture.adminRoleId())
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "code", "ADMIN", "name", "系统管理员", "status", 0,
                                "dataScope", "ALL", "permissionIds", List.of()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void builtInRoleCannotBeDisabled() throws Exception {
        Fixture fixture = seed();
        jdbc.update("insert into sys_role (code, name, status, sort, built_in, data_scope) "
                + "values ('MANAGER', '部门经理', 0, 0, true, 'DEPT_AND_CHILD')");
        Long managerRoleId = jdbc.queryForObject(
                "select id from sys_role where code = 'MANAGER'", Long.class);
        Browser admin = login("admin", ADMIN_PASSWORD);

        mockMvc.perform(put("/api/system/roles/" + managerRoleId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", "MANAGER", "name", "部门经理", "status", 1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void dbRevokedSessionIsRejectedEvenIfRegistryAlive() throws Exception {
        seed();
        Browser victim = login(VICTIM_USERNAME, PASSWORD);
        Long victimId = userId(VICTIM_USERNAME);

        // 只写库、不动内存 Registry：模拟多实例/重启后另一台实例上的踢线
        jdbc.update("update sys_user_session set revoked_time = now() where user_id = ? and revoked_time is null",
                victimId);

        mockMvc.perform(get("/api/auth/me").session(victim.session()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void departmentManagerChangeRevokesMembers() throws Exception {
        seed();
        Long deptId = createDepartment();
        Long victimId = userId(VICTIM_USERNAME);
        jdbc.update("update sys_user set dept_id = ? where id = ?", deptId, victimId);
        Browser victim = login(VICTIM_USERNAME, PASSWORD);
        Browser admin = login("admin", ADMIN_PASSWORD);
        Long adminId = userId("admin");

        mockMvc.perform(put("/api/system/departments/" + deptId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "code", "P1DEPT", "name", "P1 部门", "managerId", adminId,
                                "status", 0, "order", 0))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me").session(victim.session()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void permissionUpdateRevokesBoundRoleUsers() throws Exception {
        seed();
        Browser victim = login(VICTIM_USERNAME, PASSWORD);
        Browser admin = login("admin", ADMIN_PASSWORD);
        Long permissionId = jdbc.queryForObject(
                "select id from sys_permission where route_path = '/p1-menu'", Long.class);

        mockMvc.perform(put("/api/system/permissions/" + permissionId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "name", "P1菜单-隐藏", "type", "MENU", "routePath", "/p1-menu",
                                "visible", false, "status", 0, "sort", 0))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me").session(victim.session()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meReflectsDatabaseRoleChange() throws Exception {
        seed();
        Browser victim = login(VICTIM_USERNAME, PASSWORD);
        Long victimId = userId(VICTIM_USERNAME);
        jdbc.update("delete from sys_user_role where user_id = ?", victimId);

        mockMvc.perform(get("/api/auth/me").session(victim.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles.length()").value(0));
    }

    // ---------------------------------------------------------------- fixture

    private record Fixture(Long adminId, Long adminRoleId, Long delegateRoleId, Long victimId) {
    }

    private Fixture seed() {
        Long adminId = userId("admin");
        Long adminRoleId = jdbc.queryForObject("select id from sys_role where code = 'ADMIN'", Long.class);
        Long userRoleId = jdbc.queryForObject("select id from sys_role where code = 'USER'", Long.class);
        jdbc.update("merge into sys_permission (code, name, type) key (code) "
                + "values ('system:user:reset-password', '用户-重置密码', 'API')");
        jdbc.update("merge into sys_permission (code, name, type) key (code) "
                + "values ('system:permission:update', '资源-修改', 'API')");
        jdbc.update("insert into sys_role_permission (role_id, permission_id) "
                        + "select ?, p.id from sys_permission p where p.code = 'system:permission:update' "
                        + "and not exists (select 1 from sys_role_permission x "
                        + "where x.role_id = ? and x.permission_id = p.id)",
                adminRoleId, adminRoleId);
        jdbc.update("insert into sys_permission (name, type, route_path, visible, status, sort) "
                + "select 'P1菜单', 'MENU', '/p1-menu', true, 0, 0 "
                + "where not exists (select 1 from sys_permission where route_path = '/p1-menu')");
        Long menuPermissionId = jdbc.queryForObject(
                "select id from sys_permission where route_path = '/p1-menu'", Long.class);
        jdbc.update("insert into sys_role_permission (role_id, permission_id) "
                        + "select ?, ? where not exists (select 1 from sys_role_permission "
                        + "where role_id = ? and permission_id = ?)",
                userRoleId, menuPermissionId, userRoleId, menuPermissionId);

        jdbc.update("insert into sys_role (code, name, status, sort, built_in, data_scope) "
                + "values ('P1_DELEGATE', 'P1 委派管理员', 0, 0, false, 'SELF')");
        Long delegateRoleId = jdbc.queryForObject(
                "select id from sys_role where code = 'P1_DELEGATE'", Long.class);

        List<Long> permissionIds = jdbc.queryForList(
                "select id from sys_permission where code in "
                        + "('system:user:list','system:user:update','system:user:delete',"
                        + "'system:user:reset-password','system:role:list','system:role:update',"
                        + "'system:permission:list','system:permission:update','system:dept:list','system:dept:update')",
                Long.class);
        permissionIds.forEach(permissionId -> jdbc.update(
                "insert into sys_role_permission (role_id, permission_id) values (?, ?)",
                delegateRoleId, permissionId));

        Long delegateId = createUser(DELEGATE_USERNAME, "P1 委派", null);
        Long victimId = createUser(VICTIM_USERNAME, "P1 受害者", null);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", delegateId, delegateRoleId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", victimId, userRoleId);
        return new Fixture(adminId, adminRoleId, delegateRoleId, victimId);
    }

    private Long createDepartment() {
        jdbc.update("insert into sys_dept (code, name, status, ancestors, level) "
                + "values ('P1DEPT', 'P1 部门', 0, '0', 1)");
        return jdbc.queryForObject("select id from sys_dept where code = 'P1DEPT'", Long.class);
    }

    private Long createUser(String username, String nickname, String ignored) {
        jdbc.update("insert into sys_user (username, password, nickname, status, must_change_password) "
                        + "values (?, ?, ?, 0, false)",
                username, passwordEncoder.encode(PASSWORD), nickname);
        return userId(username);
    }

    private Long userId(String username) {
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }

    // ---------------------------------------------------------------- helpers

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private Browser login(String username, String password) throws Exception {
        Browser browser = openBrowser();
        mockMvc.perform(post("/api/auth/login")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", password))))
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
