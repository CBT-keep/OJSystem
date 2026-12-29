package com.oj.server.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oj.common.enums.UserStatus;
import com.oj.server.common.ApiResponse;
import com.oj.server.common.ErrorCode;
import com.oj.server.security.port.AuthUserSnapshot;
import com.oj.server.security.port.UserAuthLookupPort;
import com.oj.server.user.entity.LoginUser;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.Claims;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * JWT认证过滤器
 */
@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtils jwtUtils;
    private final UserAuthLookupPort userAuthLookupPort;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        String header = request.getHeader("Authorization");

        // 没有Authorization头，或不是Bearer开头，直接放行
        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(7);

        // 若没有认证信息，尝试用token进行认证
        if(SecurityContextHolder.getContext().getAuthentication() == null) {
            Claims claims;
            try {
                claims = jwtUtils.parseToken(token);
            } catch (JwtException | IllegalArgumentException e) {
                log.debug("JWT 无效: {}", e.getMessage());
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }

            Long userId;
            try {
                userId = Long.valueOf(claims.getSubject());
            } catch (NumberFormatException e) {
                log.debug("JWT sub 非法: {}", claims.getSubject());
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }

            Optional<AuthUserSnapshot> snapshotOpt = userAuthLookupPort.findById(userId);
            if (snapshotOpt.isEmpty() || snapshotOpt.get().status() != UserStatus.ACTIVE) {
                SecurityContextHolder.clearContext();
                writeError(response, ErrorCode.ACCOUNT_DISABLED);
                return;
            }

            LoginUser loginUser = LoginUser.from(snapshotOpt.get());
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities());
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        filterChain.doFilter(request, response);
    }

    private void writeError(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.getHttpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), ApiResponse.fail(errorCode));
    }
}
