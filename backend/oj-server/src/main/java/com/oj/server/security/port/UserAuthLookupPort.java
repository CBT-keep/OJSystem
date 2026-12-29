package com.oj.server.security.port;

import java.util.Optional;

public interface UserAuthLookupPort {

    /**
     * 根据用户名查找用户
     * @param username 用户名
     * @return 用户
     */
    Optional<AuthUserSnapshot> findByUsername(String username);

    /**
     * 根据用户ID查询
     * @param userId 用户ID
     * @return 用户
     */
    Optional<AuthUserSnapshot> findById(Long userId);
}
