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

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 无 PostgreSQL 环境下的安全链路冒烟测试：CSRF -> 登录 -> 会话 -> 鉴权 -> 登出。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthFlowTest {

    private static final String PASSWORD = "TestAdmin@12345";
    private static final String USERNAME = "admin";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SessionRegistry sessionRegistry;

    /** 每例开始前清空会话登记与失败计数，避免用例之间互相影响。 */
    @BeforeEach
    void resetState() {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            for (SessionInformation information : sessionRegistry.getAllSessions(principal, false)) {
                information.expireNow();
                sessionRegistry.removeSessionInformation(information.getSessionId());
            }
        }
        jdbcTemplate.update("update sys_user set failed_attempts = 0, locked_until = null where username = ?",
                USERNAME);

        // 其它用例会创建用户/部门/审批单，这里清理干净，保证计数断言稳定
        jdbcTemplate.update("delete from approval_action_record");
        jdbcTemplate.update("delete from approval_task");
        jdbcTemplate.update("delete from approval_node_instance");
        jdbcTemplate.update("delete from approval_instance");
        jdbcTemplate.update("delete from approval_request_line");
        jdbcTemplate.update("delete from approval_request_revision");
        jdbcTemplate.update("delete from approval_request");
        jdbcTemplate.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username <> ?)", USERNAME);
        jdbcTemplate.update("update sys_user set department_id = null where username <> ?", USERNAME);
        jdbcTemplate.update("delete from sys_user where username <> ?", USERNAME);
        jdbcTemplate.update("delete from sys_department");
    }

    @Test
    void anonymousRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        mockMvc.perform(get("/api/system/users"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginWithoutCsrfTokenIsRejected() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    void csrfLoginMeAndLogout() throws Exception {
        Browser browser = openBrowser();

        mockMvc.perform(post("/api/auth/login")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mfaRequired").value(false))
                .andExpect(jsonPath("$.data.user.username").value(USERNAME))
                .andExpect(jsonPath("$.data.user.roles[0]").value("ADMIN"));

        mockMvc.perform(get("/api/auth/me").session(browser.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value(USERNAME));

        mockMvc.perform(get("/api/system/users").session(browser.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].username").value(USERNAME));

        mockMvc.perform(post("/api/auth/logout")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token()))
                .andExpect(status().isOk());
    }

    @Test
    void wrongPasswordIsRejectedWithGenericMessage() throws Exception {
        Browser browser = openBrowser();

        mockMvc.perform(post("/api/auth/login")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    void captchaEndpointReturnsPngImage() throws Exception {
        Browser browser = openBrowser();

        mockMvc.perform(get("/api/auth/captcha").session(browser.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.expiresIn").value(120))
                .andExpect(jsonPath("$.data.image").value(org.hamcrest.Matchers.startsWith("data:image/png;base64,")));
    }

    @Test
    void captchaRequiredAfterRepeatedFailures() throws Exception {
        Browser browser = openBrowser();

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .session(browser.session())
                            .header(browser.headerName(), browser.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody("wrong-password")))
                    .andExpect(status().isUnauthorized());
        }

        // 第三次即使密码正确，也必须先过验证码
        mockMvc.perform(post("/api/auth/login")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(4002))
                .andExpect(jsonPath("$.message").value("请输入图形验证码"));
    }

    @Test
    void wrongCaptchaIsRejectedWithoutCountingAsPasswordFailure() throws Exception {
        Browser browser = openBrowser();
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/auth/login")
                    .session(browser.session())
                    .header(browser.headerName(), browser.token())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody("wrong-password")));
        }
        mockMvc.perform(get("/api/auth/captcha").session(browser.session()));

        mockMvc.perform(post("/api/auth/login")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + USERNAME + "\",\"password\":\"" + PASSWORD
                                + "\",\"captchaCode\":\"XXXX\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(4002))
                .andExpect(jsonPath("$.message").value("图形验证码错误"));

        Integer attempts = jdbcTemplate.queryForObject(
                "select failed_attempts from sys_user where username = ?", Integer.class, USERNAME);
        assertThat(attempts).isEqualTo(2);
    }

    @Test
    void sessionsCanBeListedAndKicked() throws Exception {
        Browser first = openBrowser();
        login(first, PASSWORD);
        Browser second = openBrowser();
        login(second, PASSWORD);

        MvcResult listResult = mockMvc.perform(get("/api/auth/sessions").session(first.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andReturn();
        JsonNode sessions = objectMapper.readTree(
                listResult.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");

        JsonNode current = null;
        JsonNode other = null;
        for (JsonNode node : sessions) {
            if (node.path("current").asBoolean()) {
                current = node;
            } else {
                other = node;
            }
        }
        assertThat(current).isNotNull();
        assertThat(other).isNotNull();
        assertThat(current.path("ip").asText()).isNotBlank();

        mockMvc.perform(delete("/api/auth/sessions/{id}", other.path("id").asText())
                        .session(first.session())
                        .header(first.headerName(), first.token()))
                .andExpect(status().isOk());

        // 被踢掉的会话立即失效
        mockMvc.perform(get("/api/auth/me").session(second.session()))
                .andExpect(status().isUnauthorized());

        // 自己的会话不受影响
        mockMvc.perform(get("/api/auth/me").session(first.session()))
                .andExpect(status().isOk());
    }

    @Test
    void concurrentSessionsAreLimitedToTwo() throws Exception {
        Browser first = openBrowser();
        login(first, PASSWORD);
        Browser second = openBrowser();
        login(second, PASSWORD);
        Browser third = openBrowser();
        login(third, PASSWORD);

        // 最多 2 个：最早的那个被挤掉
        mockMvc.perform(get("/api/auth/me").session(first.session()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").session(second.session()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me").session(third.session()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/sessions").session(third.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
    }

    private void login(Browser browser, String password) throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(password)))
                .andExpect(status().isOk());
    }

    private String loginBody(String password) {
        return "{\"username\":\"" + USERNAME + "\",\"password\":\"" + password + "\"}";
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

    private record Browser(MockHttpSession session, String headerName, String token) {
    }
}
