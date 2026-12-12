package com.approval.security;

import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DbUserDetailsService implements UserDetailsService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;

    @Override
    public LoginUser loadUserByUsername(String username) {
        SysUser user = userMapper.findByUsername(username);
        if (user == null) {
            throw new UsernameNotFoundException("用户不存在");
        }
        List<String> roles = roleMapper.findRoleCodesByUserId(user.getId());
        List<String> permissions = roleMapper.findPermissionCodesByUserId(user.getId());
        boolean locked = user.getLockedUntil() != null && user.getLockedUntil().isAfter(OffsetDateTime.now());
        return new LoginUser(
                user.getId(),
                user.getUsername(),
                user.getPassword(),
                user.getNickname(),
                user.getStatus() != null && user.getStatus() == 0,
                !locked,
                Boolean.TRUE.equals(user.getMfaEnabled()),
                roles,
                permissions
        );
    }
}
