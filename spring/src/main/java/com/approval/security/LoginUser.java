package com.approval.security;

import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Getter
public class LoginUser implements UserDetails, Serializable {

    private final Long id;
    private final String username;
    private final String password;
    private final String nickname;
    private final boolean enabled;
    private final boolean accountNonLocked;
    private final boolean mfaEnabled;
    private final List<String> roles;
    private final List<String> permissions;

    public LoginUser(Long id, String username, String password, String nickname,
                     boolean enabled, boolean accountNonLocked, boolean mfaEnabled,
                     List<String> roles, List<String> permissions) {
        this.id = id;
        this.username = username;
        this.password = password;
        this.nickname = nickname;
        this.enabled = enabled;
        this.accountNonLocked = accountNonLocked;
        this.mfaEnabled = mfaEnabled;
        this.roles = roles == null ? List.of() : List.copyOf(roles);
        this.permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> authorities = new ArrayList<>();
        roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        permissions.forEach(code -> authorities.add(new SimpleGrantedAuthority(code)));
        return authorities;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }
}
