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
 * P0 安全回归：授权上限与会话吊销。
 *
 * <p>覆盖 6 条不可退让的行为：
 * <ol>
 *   <li>非 ADMIN 不能把 ADMIN 角色授给别人；</li>
 *   <li>非 ADMIN 不能修改自己的角色；</li>
 *   <li>非 ADMIN 不能给角色绑定自己未持有的权限码；</li>
 *   <li>删除用户后其在线会话下一次请求 401；</li>
 *   <li>停用用户后其在线会话下一次请求 401；</li>
 *   <li>角色权限变更后该角色用户的会话 401。</li>
 * </ol>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SysGrantAndRevocationTest {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "TestAdmin@12345";
    private static final String DELEGATE_USERNAME = "p0_delegate";
    private static final String DELEGATE_PASSWORD = "Delegate@123456";
    private static final String VICTIM_USERNAME = "p0_victim";
    private static final String VICTIM_PASSWORD = "Victim@123456!";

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
                + "(select id from sys_user where username like 'p0%')");
        jdbc.update("delete from sys_user where username like 'p0%'");
        jdbc.update("delete from sys_role_permission where role_id in "
                + "(select id from sys_role where code = 'P0_DELEGATE')");
        jdbc.update("delete from sys_role where code = 'P0_DELEGATE'");
        jdbc.update("update sys_user set failed_attempts = 0, locked_until = null where username = ?",
                ADMIN_USERNAME);
    }

    @Test
    void nonAdminCannotGrantAdminRole() throws Exception {
        Fixture fixture = seed();
        Browser delegate = login(DELEGATE_USERNAME, DELEGATE_PASSWORD);

        mockMvc.perform(put("/api/system/users/" + fixture.victimId())
                        .session(delegate.session())
                        .header(delegate.headerName(), delegate.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nickname", "受害者", "roleIds", List.of(fixture.adminRoleId())))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 受害者的角色没有被改动
        List<Long> roles = jdbc.queryForList(
                "select role_id from sys_user_role where user_id = ?", Long.class, fixture.victimId());
        org.assertj.core.api.Assertions.assertThat(roles).containsExactly(fixture.userRoleId());
    }

    @Test
    void nonAdminCannotChangeOwnRoles() throws Exception {
        Fixture fixture = seed();
        Browser delegate = login(DELEGATE_USERNAME, DELEGATE_PASSWORD);

        mockMvc.perform(put("/api/system/users/" + fixture.delegateId())
                        .session(delegate.session())
                        .header(delegate.headerName(), delegate.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nickname", "委派管理员", "roleIds", List.of(fixture.adminRoleId())))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void nonAdminCannotGrantPermissionItDoesNotHold() throws Exception {
        Fixture fixture = seed();
        Browser delegate = login(DELEGATE_USERNAME, DELEGATE_PASSWORD);

        Map<String, Object> body = Map.of(
                "code", "USER",
                "name", "普通用户",
                "status", 0,
                "dataScope", "SELF",
                "permissionIds", List.of(fixture.userDeletePermissionId()));

        mockMvc.perform(put("/api/system/roles/" + fixture.userRoleId())
                        .session(delegate.session())
                        .header(delegate.headerName(), delegate.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void deletingUserRevokesTheirSessions() throws Exception {
        Fixture fixture = seed();
        Browser victim = login(VICTIM_USERNAME, VICTIM_PASSWORD);
        Browser admin = login(ADMIN_USERNAME, ADMIN_PASSWORD);

        mockMvc.perform(delete("/api/system/users/" + fixture.victimId())
                        .session(admin.session())
                        .header(admin.headerName(), admin.token()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me").session(victim.session()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void disablingUserRevokesTheirSessions() throws Exception {
        Fixture fixture = seed();
        Browser victim = login(VICTIM_USERNAME, VICTIM_PASSWORD);
        Browser admin = login(ADMIN_USERNAME, ADMIN_PASSWORD);

        mockMvc.perform(put("/api/system/users/" + fixture.victimId())
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("nickname", "停用", "status", 1))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me").session(victim.session()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void changingRolePermissionsRevokesSessions() throws Exception {
        Fixture fixture = seed();
        Browser victim = login(VICTIM_USERNAME, VICTIM_PASSWORD);
        Browser admin = login(ADMIN_USERNAME, ADMIN_PASSWORD);

        List<Long> original = jdbc.queryForList(
                "select permission_id from sys_role_permission where role_id = ? order by permission_id",
                Long.class, fixture.userRoleId());
        List<Long> changed = new java.util.ArrayList<>(original);
        changed.add(fixture.userDeletePermissionId());

        try {
            mockMvc.perform(put("/api/system/roles/" + fixture.userRoleId())
                            .session(admin.session())
                            .header(admin.headerName(), admin.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "code", "USER",
                                    "name", "普通用户",
                                    "status", 0,
                                    "dataScope", "SELF",
                                    "permissionIds", changed))))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/auth/me").session(victim.session()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401));
        } finally {
            jdbc.update("delete from sys_role_permission where role_id = ?", fixture.userRoleId());
            original.forEach(permissionId -> jdbc.update(
                    "insert into sys_role_permission (role_id, permission_id) values (?, ?)",
                    fixture.userRoleId(), permissionId));
        }
    }

    // ---------------------------------------------------------------- fixture

    private record Fixture(Long adminRoleId, Long userRoleId, Long delegateRoleId,
                           Long delegateId, Long victimId, Long userDeletePermissionId) {
    }

    private Fixture seed() {
        List<Long> adminRole = jdbc.queryForList("select id from sys_role where code = 'ADMIN'", Long.class);
        List<Long> userRole = jdbc.queryForList("select id from sys_role where code = 'USER'", Long.class);
        org.assertj.core.api.Assertions.assertThat(adminRole).isNotEmpty();
        org.assertj.core.api.Assertions.assertThat(userRole).isNotEmpty();
        Long adminRoleId = adminRole.get(0);
        Long userRoleId = userRole.get(0);

        jdbc.update("insert into sys_role (code, name, description, status, sort, built_in, data_scope) "
                        + "values ('P0_DELEGATE', '委派管理员', 'P0 回归用', 0, 0, false, 'SELF')");
        Long delegateRoleId = jdbc.queryForObject(
                "select id from sys_role where code = 'P0_DELEGATE'", Long.class);

        List<Long> permissionIds = jdbc.queryForList(
                "select id from sys_permission where code in "
                        + "('system:user:list','system:user:create','system:user:update',"
                        + "'system:role:list','system:role:update','system:dept:list')",
                Long.class);
        permissionIds.forEach(permissionId -> jdbc.update(
                "insert into sys_role_permission (role_id, permission_id) values (?, ?)",
                delegateRoleId, permissionId));

        Long delegateId = createUser(DELEGATE_USERNAME, "委派管理员", DELEGATE_PASSWORD);
        Long victimId = createUser(VICTIM_USERNAME, "受害者", VICTIM_PASSWORD);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", delegateId, delegateRoleId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", victimId, userRoleId);

        Long userDeletePermissionId = jdbc.queryForObject(
                "select id from sys_permission where code = 'system:user:delete'", Long.class);

        return new Fixture(adminRoleId, userRoleId, delegateRoleId, delegateId, victimId, userDeletePermissionId);
    }

    private Long createUser(String username, String nickname, String rawPassword) {
        jdbc.update("insert into sys_user (username, password, nickname, status, must_change_password) "
                        + "values (?, ?, ?, 0, false)",
                username, passwordEncoder.encode(rawPassword), nickname);
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }

    // ---------------------------------------------------------------- helpers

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
