package com.approval.auth;

import com.approval.audit.AuditService;
import com.approval.auth.dto.CaptchaView;
import com.approval.auth.dto.CsrfView;
import com.approval.auth.dto.CurrentUserView;
import com.approval.auth.dto.LoginRequest;
import com.approval.auth.dto.LoginResponse;
import com.approval.auth.dto.MfaCodeRequest;
import com.approval.auth.dto.MfaDisableRequest;
import com.approval.auth.dto.MfaSetupView;
import com.approval.common.ApiResponse;
import com.approval.common.BusinessException;
import com.approval.security.DbUserDetailsService;
import com.approval.security.LoginUser;
import com.approval.security.SessionKeys;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final int MFA_MAX_ATTEMPTS = 5;
    private static final Duration MFA_TTL = Duration.ofMinutes(5);
    private static final String ISSUER = "Approval";

    /** 业务码：需要图形验证码。前端据此展示验证码输入框。 */
    public static final int CAPTCHA_REQUIRED_CODE = 4002;

    private static final int USER_AGENT_MAX_LENGTH = 255;

    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final DbUserDetailsService userDetailsService;
    private final SysUserMapper userMapper;
    private final LoginAttemptService loginAttemptService;
    private final AuditService auditService;
    private final TotpService totpService;
    private final SecretCipher secretCipher;
    private final PasswordEncoder passwordEncoder;
    private final SessionRegistry sessionRegistry;
    private final CsrfTokenRepository csrfTokenRepository;
    private final CaptchaService captchaService;
    private final SessionMetaRegistry sessionMetaRegistry;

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
            auditService.record("LOGIN", "FAILED", null, body.username(), "USER", null,
                    ex.getClass().getSimpleName(), request);
            throw ex;
        }

        LoginUser user = (LoginUser) authentication.getPrincipal();
        if (user.isMfaEnabled()) {
            session.setAttribute(SessionKeys.MFA_PENDING_USER_ID, user.getId());
            session.setAttribute(SessionKeys.MFA_PENDING_EXPIRES_AT,
                    System.currentTimeMillis() + MFA_TTL.toMillis());
            session.setAttribute(SessionKeys.MFA_PENDING_ATTEMPTS, 0);
            auditService.record("LOGIN_MFA_CHALLENGE", "SUCCESS", user.getId(), user.getUsername(),
                    "USER", String.valueOf(user.getId()), request);
            return ApiResponse.ok(LoginResponse.requireMfa());
        }

        establishSession(authentication, request, response);
        loginAttemptService.onSuccess(user.getId(), session);
        auditService.record("LOGIN", "SUCCESS", user.getId(), user.getUsername(),
                "USER", String.valueOf(user.getId()), request);
        return ApiResponse.ok(LoginResponse.authenticated(toView(user)));
    }

    @PostMapping("/login/mfa")
    public ApiResponse<LoginResponse> verifyMfa(@Valid @RequestBody MfaCodeRequest body,
                                                HttpServletRequest request,
                                                HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        Long userId = session == null ? null : (Long) session.getAttribute(SessionKeys.MFA_PENDING_USER_ID);
        Long expiresAt = session == null ? null : (Long) session.getAttribute(SessionKeys.MFA_PENDING_EXPIRES_AT);
        if (userId == null || expiresAt == null || expiresAt < System.currentTimeMillis()) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, 401, "验证已过期，请重新登录");
        }

        int attempts = Optional.ofNullable((Integer) session.getAttribute(SessionKeys.MFA_PENDING_ATTEMPTS))
                .orElse(0);
        if (attempts >= MFA_MAX_ATTEMPTS) {
            session.invalidate();
            throw new BusinessException(HttpStatus.UNAUTHORIZED, 401, "验证次数过多，请重新登录");
        }

        SysUser user = userMapper.selectById(userId);
        String secret = user == null ? null : secretCipher.decrypt(user.getMfaSecret());
        OptionalLong window = totpService.verify(secret, body.code(),
                user == null ? null : user.getMfaLastWindow());
        if (window.isEmpty()) {
            session.setAttribute(SessionKeys.MFA_PENDING_ATTEMPTS, attempts + 1);
            auditService.record("LOGIN_MFA", "FAILED", userId, user == null ? null : user.getUsername(),
                    "USER", String.valueOf(userId), request);
            throw new BusinessException(HttpStatus.UNAUTHORIZED, 401, "动态验证码错误");
        }

        userMapper.updateMfaWindow(userId, window.getAsLong());
        session.removeAttribute(SessionKeys.MFA_PENDING_USER_ID);
        session.removeAttribute(SessionKeys.MFA_PENDING_EXPIRES_AT);
        session.removeAttribute(SessionKeys.MFA_PENDING_ATTEMPTS);

        LoginUser loginUser = userDetailsService.loadUserByUsername(user.getUsername());
        Authentication authentication = new UsernamePasswordAuthenticationToken(
                loginUser, null, loginUser.getAuthorities());
        establishSession(authentication, request, response);
        loginAttemptService.onSuccess(userId, session);
        auditService.record("LOGIN", "SUCCESS", userId, user.getUsername(),
                "USER", String.valueOf(userId), request);
        return ApiResponse.ok(LoginResponse.authenticated(toView(loginUser)));
    }

    @GetMapping("/me")
    public ApiResponse<CurrentUserView> me(Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(toView(user));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            sessionRegistry.removeSessionInformation(session.getId());
            sessionMetaRegistry.remove(session.getId());
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        return ApiResponse.ok();
    }

    @PostMapping("/mfa/setup")
    public ApiResponse<MfaSetupView> setupMfa(Authentication authentication, HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        String secret = totpService.generateSecret();
        request.getSession(true).setAttribute(SessionKeys.MFA_SETUP_SECRET, secret);
        String uri = totpService.buildOtpAuthUri(ISSUER, user.getUsername(), secret);
        return ApiResponse.ok(new MfaSetupView(secret, uri));
    }

    @PostMapping("/mfa/enable")
    public ApiResponse<Void> enableMfa(@Valid @RequestBody MfaCodeRequest body,
                                       Authentication authentication,
                                       HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        HttpSession session = request.getSession(false);
        String secret = session == null ? null : (String) session.getAttribute(SessionKeys.MFA_SETUP_SECRET);
        if (secret == null) {
            throw new BusinessException("请先获取绑定密钥");
        }
        OptionalLong window = totpService.verify(secret, body.code(), null);
        if (window.isEmpty()) {
            throw new BusinessException("动态验证码错误");
        }
        userMapper.updateMfa(user.getId(), true, secretCipher.encrypt(secret));
        userMapper.updateMfaWindow(user.getId(), window.getAsLong());
        session.removeAttribute(SessionKeys.MFA_SETUP_SECRET);
        auditService.record("MFA_ENABLED", "SUCCESS", user.getId(), user.getUsername(),
                "USER", String.valueOf(user.getId()), request);
        return ApiResponse.ok();
    }

    @PostMapping("/mfa/disable")
    public ApiResponse<Void> disableMfa(@Valid @RequestBody MfaDisableRequest body,
                                        Authentication authentication,
                                        HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        SysUser dbUser = userMapper.selectById(user.getId());
        if (dbUser == null || !passwordEncoder.matches(body.password(), dbUser.getPassword())) {
            throw new BusinessException("当前密码不正确");
        }
        String secret = secretCipher.decrypt(dbUser.getMfaSecret());
        if (totpService.verify(secret, body.code(), dbUser.getMfaLastWindow()).isEmpty()) {
            throw new BusinessException("动态验证码错误");
        }
        userMapper.updateMfa(user.getId(), false, null);
        auditService.record("MFA_DISABLED", "SUCCESS", user.getId(), user.getUsername(),
                "USER", String.valueOf(user.getId()), request);
        return ApiResponse.ok();
    }

    private void establishSession(Authentication authentication, HttpServletRequest request,
                                  HttpServletResponse response) {
        sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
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
        sessionMetaRegistry.register(new SessionMeta(
                UUID.randomUUID().toString(),
                session.getId(),
                user.getId(),
                user.getUsername(),
                clientIp(request),
                truncate(request.getHeader("User-Agent")),
                now));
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
                user.isMfaEnabled(), user.getRoles(), user.getPermissions());
    }
}
