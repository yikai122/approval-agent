package com.approval;

import com.approval.config.SecurityProperties;
import com.approval.security.SessionKeys;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 安全基线一致性用例（AGENTS.md 硬约束 + docs/security.md §3），补充 AuthFlowTest / SecurityConfigTest 未覆盖的缺口：
 * <ol>
 *   <li>会话 Cookie 属性（HttpOnly / SameSite=Lax / Secure 与生效配置一致 / 名称）——<b>配置层断言</b>；</li>
 *   <li>会话空闲 30m 与绝对 8h 上限（配置 + 过滤器真实行为）；</li>
 *   <li>BCrypt strength 12 与随机盐；</li>
 *   <li>登录响应与在线会话列表都不回显会话 token；CSRF token 不落 Cookie（配置层）；</li>
 *   <li>连续 5 次失败锁定 15 分钟，且锁定期内正确密码也不放行；已登录写请求缺 X-XSRF-TOKEN 被拒绝。</li>
 * </ol>
 * 局限：MockMvc（webEnvironment=MOCK）没有真实 Servlet 容器，请求级不会产生会话 {@code Set-Cookie}，
 * 因此 Cookie 属性这里断言的是"生效配置"；真实容器的 Set-Cookie 端到端用例需要 RANDOM_PORT 启动
 * 第二个完整应用上下文，本机内存不足会导致 surefire fork OOM（见交接报告），故未纳入自动化。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityBaselineTest {

    private static final String USERNAME = "admin";
    private static final String PASSWORD = "TestAdmin@12345";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private Environment environment;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private SecurityProperties securityProperties;
    @Autowired
    private CsrfTokenRepository csrfTokenRepository;
    @Autowired
    private SessionRegistry sessionRegistry;

    @BeforeEach
    void resetAdminLoginState() {
        // 同一 Spring 上下文被多个测试类复用，先让遗留会话失效，避免“在线会话数”相互污染
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            sessionRegistry.getAllSessions(principal, false).forEach(SessionInformation::expireNow);
        }
        jdbc.update("update sys_user set failed_attempts = 0, locked_until = null where username = ?",
                USERNAME);
        // 本类会创建暂存单据，先清干净避免与其它用例的计数互相影响
        jdbc.update("delete from work_effort_status");
        jdbc.update("delete from work_effort_party_assignment");
        jdbc.update("delete from work_effort_node");
        jdbc.update("delete from work_effort");
        jdbc.update("delete from order_item");
        jdbc.update("delete from order_header_change");
        jdbc.update("delete from order_header");
    }

    // ------------------------------------------------------------- Cookie 配置

    @Test
    void sessionCookieConfiguredHttpOnlySameSiteLax() {
        assertThat(environment.getProperty("server.servlet.session.cookie.name"))
                .as("会话 Cookie 名称")
                .isEqualTo("APPROVAL_SESSION");
        assertThat(environment.getProperty("server.servlet.session.cookie.http-only"))
                .as("HttpOnly 必须为 true")
                .isEqualToIgnoringCase("true");
        assertThat(environment.getProperty("server.servlet.session.cookie.same-site"))
                .as("SameSite 必须为 Lax")
                .isEqualToIgnoringCase("lax");
        // Secure 跟随配置（测试 profile 不强制 false）；只需与生效配置一致，不硬编码 true
        assertThat(environment.getProperty("server.servlet.session.cookie.secure"))
                .as("Secure 必须有显式配置（生产为 true）")
                .isNotNull();
    }

    @Test
    void sessionTimeoutsMatchBaseline() {
        String idle = environment.getProperty("server.servlet.session.timeout");
        assertThat(idle).as("空闲超时必须显式配置").isNotNull();
        assertThat(DurationStyle.detectAndParse(idle))
                .as("空闲超时 = 30 分钟")
                .isEqualTo(Duration.ofMinutes(30));

        assertThat(securityProperties.session()).as("app.security.session 必须存在").isNotNull();
        assertThat(securityProperties.session().absoluteTimeout())
                .as("绝对时长上限 = 8 小时")
                .isEqualTo(Duration.ofHours(8));
    }

    // ---------------------------------------------------------------- BCrypt

    @Test
    void bcryptUsesStrength12WithRandomSalt() {
        String first = passwordEncoder.encode("Admin@12345678");
        String second = passwordEncoder.encode("Admin@12345678");

        assertThat(first).as("BCrypt 哈希格式（12 轮）").matches("^\\$2[aby]\\$12\\$.*");
        assertThat(second).as("BCrypt 哈希格式（12 轮）").matches("^\\$2[aby]\\$12\\$.*");
        assertThat(first).as("同一明文两次哈希必须不同（随机盐）").isNotEqualTo(second);
        assertThat(passwordEncoder.matches("Admin@12345678", first)).isTrue();
        assertThat(passwordEncoder.matches("Admin@12345678", second)).isTrue();
        assertThat(passwordEncoder.matches("wrong-password", first)).isFalse();
    }

    // ------------------------------------------------------- token 不外泄

    /**
     * security.md §3.3：CSRF token 只能放服务端会话（内存），不能写 Cookie，避免前端被迫持有可被读取的 cookie。
     */
    @Test
    void csrfTokenIsStoredInServerSessionNotCookie() {
        assertThat(csrfTokenRepository)
                .as("CSRF token 仓库必须是服务端会话实现，而不是 Cookie 实现")
                .isInstanceOf(HttpSessionCsrfTokenRepository.class);
    }

    @Test
    void authenticatedWriteWithoutCsrfHeaderIsRejected() throws Exception {
        Browser browser = openBrowser();
        login(browser);
        String requestBody = "{\"title\":\"CSRF 校验单\",\"orderType\":\"PURCHASE\","
                + "\"items\":[{\"itemName\":\"服务器\",\"quantity\":1,\"unitPrice\":100}]}";

        // 已登录的写请求缺少 X-XSRF-TOKEN 必须被拒绝
        mockMvc.perform(post("/api/orders/draft")
                        .session(browser.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden());

        // 带上 /api/auth/csrf 下发的 header 与 token 后放行
        mockMvc.perform(post("/api/orders/draft")
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk());
    }

    @Test
    void loginResponseDoesNotExposeSessionToken() throws Exception {
        Browser browser = openBrowser();

        MvcResult result = attemptLogin(browser, PASSWORD, null)
                .andExpect(status().isOk())
                .andReturn();

        String sessionId = browser.session().getId();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).as("登录响应体不得回显会话 token").doesNotContain(sessionId);

        for (String name : result.getResponse().getHeaderNames()) {
            if ("Set-Cookie".equalsIgnoreCase(name)) {
                continue; // 会话 Cookie 本身必须携带 session id，属正常传输
            }
            assertThat(result.getResponse().getHeader(name))
                    .as("响应头 %s 不得暴露会话 token", name)
                    .doesNotContain(sessionId);
        }
    }

    // ------------------------------------------------------- 会话绝对时长上限

    @Test
    void sessionOlderThanAbsoluteTimeoutIsRejected() throws Exception {
        Browser browser = openBrowser();
        login(browser);

        // 模拟"登录已 9 小时"（超过 8h 绝对上限）
        browser.session().setAttribute(SessionKeys.LOGIN_AT,
                System.currentTimeMillis() - Duration.ofHours(9).toMillis());

        mockMvc.perform(get("/api/auth/me").session(browser.session()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sessionWithinAbsoluteTimeoutStaysValid() throws Exception {
        Browser browser = openBrowser();
        login(browser);

        // 7 小时 59 分仍未超限
        browser.session().setAttribute(SessionKeys.LOGIN_AT,
                System.currentTimeMillis() - Duration.ofHours(7).toMillis() - Duration.ofMinutes(59).toMillis());

        mockMvc.perform(get("/api/auth/me").session(browser.session()))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------- 在线会话不暴露会话 Cookie

    @Test
    void sessionListDoesNotExposeSessionCookieValue() throws Exception {
        Browser browser = openBrowser();
        login(browser);
        String sessionId = browser.session().getId();

        MvcResult result = mockMvc.perform(get("/api/auth/sessions").session(browser.session()))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        // MockMvc 的 session id 是 "1"/"2" 这类短串，不能做子串扫描；按 JSON 值精确断言
        assertThat(body).as("会话列表不得回显会话 Cookie 的值")
                .doesNotContain("\"" + sessionId + "\"");
        JsonNode sessions = objectMapper.readTree(body).path("data");
        assertThat(sessions.size()).isEqualTo(1);
        assertThat(sessions.get(0).path("id").asText())
                .as("对外 id 必须是随机串，不能是会话 Cookie 值")
                .isNotBlank()
                .isNotEqualTo(sessionId)
                .hasSize(36); // UUID 形态
        assertThat(sessions.get(0).path("current").asBoolean()).isTrue();
    }

    // ---------------------------------------------------------- 失败锁定

    @Test
    void fiveFailuresLockAccountForFifteenMinutes() throws Exception {
        Browser browser = openBrowser();

        // 前 2 次：无需验证码，直接计失败
        for (int i = 0; i < 2; i++) {
            attemptLogin(browser, "wrong-password", null).andExpect(status().isUnauthorized());
        }
        // 第 3~5 次：必须带验证码，否则 4002 且不计失败；从会话里取答案后继续撞错密码
        for (int i = 0; i < 3; i++) {
            attemptLogin(browser, "wrong-password", currentCaptchaCode(browser))
                    .andExpect(status().isUnauthorized());
        }

        // 5 次失败都落审计（锁定时实现会把 failed_attempts 清零，故用审计条数证明"5 次"）
        Integer failures = jdbc.queryForObject(
                "select count(*) from sys_audit_log where event_type = 'LOGIN' and result = 'FAILED' "
                        + "and actor_name = ?", Integer.class, USERNAME);
        assertThat(failures).as("5 次登录失败都应记录审计").isGreaterThanOrEqualTo(5);

        Map<String, Object> row = jdbc.queryForMap(
                "select failed_attempts, locked_until from sys_user where username = ?", USERNAME);
        Object lockedUntilValue = row.get("locked_until");
        assertThat(lockedUntilValue).as("第 5 次失败后必须写入 locked_until").isNotNull();
        OffsetDateTime lockedUntil = (OffsetDateTime) lockedUntilValue;
        OffsetDateTime now = OffsetDateTime.now();
        assertThat(lockedUntil).as("锁定截止时间约等于 now + 15min")
                .isAfter(now.plusMinutes(13))
                .isBefore(now.plusMinutes(17));
        assertThat(Duration.between(now, lockedUntil).toMinutes()).isBetween(13L, 16L);
    }

    @Test
    void lockedAccountRejectsCorrectPassword() throws Exception {
        // 直接置锁，避免重复 5 次失败流程；failed_attempts 同时置 5，触发验证码要求
        jdbc.update("update sys_user set failed_attempts = 5, locked_until = ? where username = ?",
                OffsetDateTime.now().plusMinutes(15), USERNAME);

        Browser browser = openBrowser();
        attemptLogin(browser, PASSWORD, currentCaptchaCode(browser))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/auth/me").session(browser.session()))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ 辅助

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

    /** 申请验证码并从会话取出答案（验证码一次性，每次登录尝试前重新生成）。 */
    private String currentCaptchaCode(Browser browser) throws Exception {
        mockMvc.perform(get("/api/auth/captcha").session(browser.session()))
                .andExpect(status().isOk());
        Object code = browser.session().getAttribute(SessionKeys.CAPTCHA_CODE);
        assertThat(code).as("验证码答案应存放在会话中").isNotNull();
        return code.toString();
    }

    private ResultActions attemptLogin(Browser browser, String password, String captchaCode)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", USERNAME);
        body.put("password", password);
        if (captchaCode != null) {
            body.put("captchaCode", captchaCode);
        }
        return mockMvc.perform(post("/api/auth/login")
                .session(browser.session())
                .header(browser.headerName(), browser.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private void login(Browser browser) throws Exception {
        attemptLogin(browser, PASSWORD, null).andExpect(status().isOk());
    }

    private record Browser(MockHttpSession session, String headerName, String token) {
    }
}
