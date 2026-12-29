package com.oj.server.security.port;

import com.oj.common.enums.Role;
import com.oj.common.enums.UserStatus;

public record AuthUserSnapshot(
        Long id,
        String username,
        String passwordHash,
        Role role,
        UserStatus status,
        boolean passwordResetRequired) {
}
