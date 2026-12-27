package com.oj.server.user;

import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 初始管理员账号创建器
 * 在首次启动检测数据库状态，如果存在则不做任何操作，否则创建初始管理员账号
 */
@Component
public class AdminAccountInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminAccountInitializer.class);
    private static final String DEFAULT_USERNAME = "admin";
    private static final String DEFAULT_REAL_NAME = "系统管理员";
    private static final int BCRYPT_STRENGTH = 10;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final JdbcTemplate jdbcTemplate;
    private final String initialUsername;
    private final String initialPassword;

    public AdminAccountInitializer(
            JdbcTemplate jdbcTemplate,
            @Value("${INITIAL_ADMIN_USERNAME:admin}") String initialUsername,
            @Value("${INITIAL_ADMIN_PASSWORD:}") String initialPassword) {
        this.jdbcTemplate = jdbcTemplate;
        this.initialUsername = initialUsername;
        this.initialPassword = initialPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Integer adminCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE role = 'ADMIN'", Integer.class);
        if (adminCount != null && adminCount > 0) {
            return;
        }

        String username = (initialUsername == null || initialUsername.isBlank())
                ? DEFAULT_USERNAME : initialUsername.trim();
        boolean generated = initialPassword == null || initialPassword.isBlank();
        String password = generated ? generatePassword() : initialPassword;
        String passwordHash = new BCryptPasswordEncoder(BCRYPT_STRENGTH).encode(password);

        // 使用keyholder获取插入数据的自增主键
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO sys_user (username, password_hash, real_name, role, status, password_reset_required) "
                            + "VALUES (?, ?, ?, 'ADMIN', 'ACTIVE', 1)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, username);
            ps.setString(2, passwordHash);
            ps.setString(3, DEFAULT_REAL_NAME);
            return ps;
        }, keyHolder);

        // 取出的主键是userId，用于记录创建日志
        Number key = keyHolder.getKey();
        String userId = key == null ? "" : String.valueOf(key.longValue());
        jdbcTemplate.update(
                "INSERT INTO audit_log (operator_id, action, target_type, target_id, detail_json) "
                        + "VALUES (NULL, 'ADMIN_INIT', 'USER', ?, JSON_OBJECT('username', ?))",
                userId, username);

        if (generated) {
            log.warn("未设置 INITIAL_ADMIN_PASSWORD，已生成初始管理员随机密码（仅本次显示，请尽快登录并修改）: username={} password={}",
                    username, password);
        } else {
            log.info("已创建初始管理员账号: username={}（首次登录需修改密码）", username);
        }
    }

    /**
     * 生成随机密码
     * @return password
     */
    private static String generatePassword() {
        byte[] bytes = new byte[18];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
