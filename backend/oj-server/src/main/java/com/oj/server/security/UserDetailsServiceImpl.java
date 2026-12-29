package com.oj.server.security;

import com.oj.server.security.port.UserAuthLookupPort;
import com.oj.server.user.entity.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * 用户详情服务实现
 */
@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserAuthLookupPort userAuthLookupPort;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return userAuthLookupPort.findByUsername(username)
                .map(LoginUser::from)
                .orElseThrow(() -> new UsernameNotFoundException("用户不存在"));
    }
}
