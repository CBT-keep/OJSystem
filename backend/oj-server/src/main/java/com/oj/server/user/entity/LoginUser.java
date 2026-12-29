package com.oj.server.user.entity;

import com.oj.common.enums.Role;
import com.oj.common.enums.UserStatus;
import com.oj.server.security.port.AuthUserSnapshot;
import lombok.Data;
import lombok.ToString;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

@Data
public class LoginUser implements UserDetails {
    private final Long userId;
    private final String username;
    @ToString.Exclude
    private final String password;
    private final Role role;
    private final boolean enabled;
    private final boolean passwordResetRequired;

    /**
     * 从用户快照创建登录用户
     * @param s 用户快照
     * @return 登录用户
     */
    public static LoginUser from(AuthUserSnapshot s) {
        return new LoginUser(s.id(), s.username(), s.passwordHash(), s.role(),
                s.status() == UserStatus.ACTIVE, s.passwordResetRequired());
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
