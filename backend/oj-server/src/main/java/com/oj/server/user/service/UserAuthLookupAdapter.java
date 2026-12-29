package com.oj.server.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.oj.server.security.port.AuthUserSnapshot;
import com.oj.server.security.port.UserAuthLookupPort;
import com.oj.server.user.entity.SysUser;
import com.oj.server.user.entity.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 用户认证信息查询适配器
 */
@Repository
@RequiredArgsConstructor
public class UserAuthLookupAdapter implements UserAuthLookupPort {

    private final UserMapper userMapper;

    @Override
    public Optional<AuthUserSnapshot> findByUsername(String username) {
        SysUser user = userMapper.selectOne(
                Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, username)
        );
        return Optional.ofNullable(user).map(this::toSnapshot);
    }

    @Override
    public Optional<AuthUserSnapshot> findById(Long userId) {
        return Optional.ofNullable(userMapper.selectById(userId)).map(this::toSnapshot);
    }

    /**
     * 映射用户信息
     * @param user 用户信息
     * @return 映射后的用户信息
     */
    private AuthUserSnapshot toSnapshot(SysUser user) {
        return new AuthUserSnapshot(
                user.getId(),
                user.getUsername(),
                user.getPasswordHash(),
                user.getRole(),
                user.getStatus(),
                Boolean.TRUE.equals(user.getPasswordResetRequired())
        );
    }
}
