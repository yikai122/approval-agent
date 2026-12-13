package com.approval.auth;

import com.approval.audit.AuditService;
import com.approval.auth.dto.CaptchaView;
import com.approval.auth.dto.ChangePasswordRequest;
import com.approval.auth.dto.CsrfView;
import com.approval.auth.dto.CurrentUserView;
import com.approval.auth.dto.LoginRequest;
import com.approval.auth.dto.LoginResponse;
import com.approval.common.ApiResponse;
import com.approval.common.BusinessException;
import com.approval.security.DbUserDetailsService;
import com.approval.security.LoginUser;
import com.approval.security.SessionKeys;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysUserMapper;
import com.approval.system.service.PasswordHistoryService;
import com.approval.system.service.PermissionService;
import com.approval.system.validation.CredentialPolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    /** 业务码：需要图形验证码。前端据此展示验证码输入框。 */
    public static final int CAPTCHA_REQUIRED_CODE = 4002;

    private static final int USER_AGENT_MAX_LENGTH = 255;

    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final DbUserDetailsService userDetailsService;
    private final SysUserMapper userMapper;
    private final LoginAttemptService loginAttemptService;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final SessionRegistry sessionRegistry;
    private final CsrfTokenRepository csrfTokenRepository;
    private final CaptchaService captchaService;
    private final SessionMetaRegistry sessionMetaRegistry;
    private final LoginLogService loginLogService;
    private final PasswordHistoryService passwordHistoryService;
    private final PermissionService permissionService;
    private final SessionRecordService sessionRecordService;

    private final HttpSessionSecurityContextRepository contextRepository =
            new HttpSessionSecurityContextRepository();

    @GetMapping("/csrf")
    public ApiResponse<CsrfView> csrf(HttpServletRequest request, HttpServletResponse response) {
        CsrfToken token = csrfTokenRepository.loadToken(request);
        if (token == null) {
            token = csrfTokenRepository.generateToken(request);
            csrfTokenRepository.saveToken(token, request, response);
        }
        return ApiResponse.ok(new CsrfView(token.getHeaderName(), token.getToken()));
    }

    @GetMapping("/captcha")
    public ApiResponse<CaptchaView> captcha(HttpServletRequest request) {
        return ApiResponse.ok(captchaService.generate(request.getSession(true)));
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest body,
                                            HttpServletRequest request,
                                            HttpServletResponse response) {
        HttpSession session = request.getSession(true);

        // 验证码先于密码校验，避免绕过人机校验去撞库
        if (loginAttemptService.isCaptchaRequired(body.username(), session)) {
            if (!captchaService.verify(session, body.captchaCode())) {
                loginLogService.failure(request, body.username(), "图形验证码错误");
                auditService.record("LOGIN_CAPTCHA", "FAILED", null, body.username(), "USER", null,
                        "invalid captcha", request);
                throw new BusinessException(HttpStatus.BAD_REQUEST, CAPTCHA_REQUIRED_CODE,
                        body.captchaCode() == null || body.captchaCode().isBlank()
                                ? "请输入图形验证码"
                                : "图形验证码错误");
            }
        }

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(body.username(), body.password()));
        } catch (AuthenticationException ex) {
            loginAttemptService.onFailure(body.username(), session);
            String reason = loginFailureReason(ex);
            loginLogService.failure(request, body.username(), reason);
            auditService.record("LOGIN", "FAILED", null, body.username(), "USER", null,
                    reason + " (" + ex.getClass().getSimpleName() + ")", request);
            throw ex;
        }

        LoginUser user = (LoginUser) authentication.getPrincipal();

        SessionMeta meta = establishSession(authentication, request, response);
        sessionRecordService.open(meta);
        loginAttemptService.onSuccess(user.getId(), session, clientIp(request));
        boolean passwordChangeRequired = applyPasswordGate(user, session);
        loginLogService.success(request, user.getId(), user.getUsername());
        auditService.record("LOGIN", "SUCCESS", user.getId(), user.getUsername(),
                "USER", String.valueOf(user.getId()), request);
        return ApiResponse.ok(LoginResponse.authenticated(toView(user), passwordChangeRequired));
    }

    @PutMapping("/password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest body,
                                            Authentication authentication,
                                            HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        SysUser dbUser = userMapper.selectById(user.getId());
        if (dbUser == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, 401, "用户不存在");
        }
        if (!passwordEncoder.matches(body.currentPassword(), dbUser.getPassword())) {
            throw new BusinessException("当前密码不正确");
        }
        if (passwordEncoder.matches(body.newPassword(), dbUser.getPassword())) {
            throw new BusinessException("新密码不能与当前密码相同");
        }
        CredentialPolicy.validatePassword(body.newPassword(), dbUser.getUsername());
        passwordHistoryService.ensureNotReused(user.getId(), body.newPassword());
        passwordHistoryService.record(user.getId(), dbUser.getPassword());

        dbUser.setPassword(passwordEncoder.encode(body.newPassword()));
        dbUser.setPasswordUpdatedTime(OffsetDateTime.now());
        dbUser.setMustChangePassword(false);
        userMapper.updateById(dbUser);

        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(SessionKeys.PASSWORD_CHANGE_REQUIRED);
        }
        revokeOtherSessions(user, session);
        if (session != null) {
            sessionRecordService.revokeOthers(user.getId(), session.getId(), user.getId());
        }
        auditService.record("PASSWORD_CHANGED", "SUCCESS", user.getId(), user.getUsername(),
                "USER", String.valueOf(user.getId()), request);
        return ApiResponse.ok();
    }

    @GetMapping("/me")
    public ApiResponse<CurrentUserView> me(Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        try {
            // 会话里的角色/权限是登录时快照；这里回库重算，避免授权变更后 /me 仍返回旧值
            LoginUser fresh = (LoginUser) userDetailsService.loadUserByUsername(user.getUsername());
            return ApiResponse.ok(toView(fresh));
        } catch (RuntimeException ex) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, 401, "用户不存在或已停用");
        }
    }

    /**
     * 当前用户可见菜单：只返回角色直接绑定的 DIR/MENU 及其祖先目录。
     */
    @GetMapping("/menus")
    public ApiResponse<java.util.List<com.approval.system.dto.MenuView>> menus(Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(permissionService.menusForUser(user.getId()));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(Authentication authentication, HttpServletRequest request) {
        LoginUser user = authentication != null && authentication.getPrincipal() instanceof LoginUser loginUser
                ? loginUser : null;
        Long actorId = user == null ? null : user.getId();
        String actorName = user == null ? null : user.getUsername();

        HttpSession session = request.getSession(false);
        if (session != null) {
            sessionRecordService.close(session.getId(), actorId);
            sessionRegistry.removeSessionInformation(session.getId());
            sessionMetaRegistry.remove(session.getId());
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        auditService.record("LOGOUT", "SUCCESS", actorId, actorName, "USER",
                actorId == null ? null : String.valueOf(actorId), request);
        return ApiResponse.ok();
    }

    /**
     * 登录失败原因：只区分可安全展示的状态，不泄露账号是否存在。
     */
    static String loginFailureReason(AuthenticationException ex) {
        if (ex instanceof LockedException) {
            return "账号已锁定";
        }
        if (ex instanceof DisabledException) {
            return "账号已停用";
        }
        return "密码错误或账号不可用";
    }

    /**
     * 管理员重置密码后，把“必须先改密”写进会话；改密成功后清除。
     */
    private boolean applyPasswordGate(LoginUser user, HttpSession session) {
        SysUser dbUser = userMapper.selectById(user.getId());
        boolean required = dbUser != null && Boolean.TRUE.equals(dbUser.getMustChangePassword());
        if (session != null) {
            if (required) {
                session.setAttribute(SessionKeys.PASSWORD_CHANGE_REQUIRED, true);
            } else {
                session.removeAttribute(SessionKeys.PASSWORD_CHANGE_REQUIRED);
            }
        }
        return required;
    }

    /**
     * 改密后踢掉该用户其它会话，避免旧密码会话继续使用。
     */
    private void revokeOtherSessions(LoginUser user, HttpSession current) {
        String currentSessionId = current == null ? null : current.getId();
        for (SessionInformation information : sessionRegistry.getAllSessions(user, false)) {
            if (!information.getSessionId().equals(currentSessionId)) {
                information.expireNow();
                sessionMetaRegistry.remove(information.getSessionId());
            }
        }
    }

    private SessionMeta establishSession(Authentication authentication, HttpServletRequest request,
                                         HttpServletResponse response) {        sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);

        HttpSession session = request.getSession(true);
        long now = System.currentTimeMillis();
        session.setAttribute(SessionKeys.LOGIN_AT, now);
        session.removeAttribute(SessionKeys.CAPTCHA_CODE);
        session.removeAttribute(SessionKeys.CAPTCHA_EXPIRES_AT);

        LoginUser user = (LoginUser) authentication.getPrincipal();
        SessionMeta meta = new SessionMeta(
                UUID.randomUUID().toString(),
                session.getId(),
                user.getId(),
                user.getUsername(),
                clientIp(request),
                truncate(request.getHeader("User-Agent")),
                now);
        sessionMetaRegistry.register(meta);
        return meta;
    }

    private String clientIp(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        return address == null ? "" : address;
    }

    private String truncate(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value.length() <= USER_AGENT_MAX_LENGTH ? value : value.substring(0, USER_AGENT_MAX_LENGTH);
    }

    private CurrentUserView toView(LoginUser user) {
        return new CurrentUserView(user.getId(), user.getUsername(), user.getNickname(),
                user.getRoles(), user.getPermissions());
    }
}
