package com.approval.bootstrap;

import com.approval.config.SecurityProperties;
import com.approval.system.entity.SysRole;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysUserMapper;
import com.approval.system.mapper.SysUserRoleMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;

/**
 * 首次启动时创建内置管理员。
 * 密码来源优先级：INIT_ADMIN_PASSWORD > 随机生成（仅在控制台打印一次）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private static final String ADMIN_ROLE = "ADMIN";
    private static final String PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*";

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final PasswordEncoder passwordEncoder;
    private final SecurityProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        if (userMapper.selectCount(Wrappers.lambdaQuery(SysUser.class)) > 0) {
            return;
        }

        SysRole adminRole = roleMapper.selectOne(
                Wrappers.lambdaQuery(SysRole.class).eq(SysRole::getCode, ADMIN_ROLE));
        if (adminRole == null) {
            throw new IllegalStateException("缺少内置 ADMIN 角色，请检查数据库迁移是否执行成功");
        }

        String username = properties.bootstrap().adminUsername();
        String configured = properties.bootstrap().adminPassword();
        boolean generated = !StringUtils.hasText(configured);
        String rawPassword = generated ? randomPassword() : configured;

        SysUser admin = new SysUser();
        admin.setUsername(username);
        admin.setPassword(passwordEncoder.encode(rawPassword));
        admin.setNickname("系统管理员");
        admin.setStatus(0);
        admin.setFailedAttempts(0);
        admin.setMfaEnabled(false);
        userMapper.insert(admin);
        userRoleMapper.insert(admin.getId(), adminRole.getId());

        if (generated) {
            log.warn("""

                    ============================================================
                     已创建初始管理员账号: {}
                     初始密码(仅显示一次): {}
                     请登录后立即修改密码，并绑定 TOTP
                    ============================================================
                    """, username, rawPassword);
        } else {
            log.info("已创建初始管理员账号: {}", username);
        }
    }

    private String randomPassword() {
        SecureRandom random = new SecureRandom();
        StringBuilder builder = new StringBuilder(20);
        for (int i = 0; i < 20; i++) {
            builder.append(PASSWORD_CHARS.charAt(random.nextInt(PASSWORD_CHARS.length())));
        }
        return builder.toString();
    }
}
