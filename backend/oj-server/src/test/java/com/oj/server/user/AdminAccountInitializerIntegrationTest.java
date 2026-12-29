package com.oj.server.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@ExtendWith(OutputCaptureExtension.class)
class AdminAccountInitializerIntegrationTest {

    private static final String INITIAL_PASSWORD = "InitPass#123";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("oj")
            .withUsername("oj")
            .withPassword("testpass");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("INITIAL_ADMIN_USERNAME", () -> "admin");
        registry.add("INITIAL_ADMIN_PASSWORD", () -> INITIAL_PASSWORD);
        registry.add("app.jwt.secret", () -> "0123456789abcdef0123456789abcdef");
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AdminAccountInitializer initializer;

    @Test
    @Order(1)
    void createsInitialAdminWithForcedPasswordResetAndAuditLog() {
        Map<String, Object> admin = jdbcTemplate.queryForMap(
                "SELECT id, username, password_hash, real_name, role, status, password_reset_required + 0 AS reset_flag "
                        + "FROM sys_user WHERE role = 'ADMIN'");
        assertEquals("admin", admin.get("username"));
        assertEquals("ADMIN", admin.get("role"));
        assertEquals("ACTIVE", admin.get("status"));
        assertEquals(1, ((Number) admin.get("reset_flag")).intValue());
        String passwordHash = String.valueOf(admin.get("password_hash"));
        assertTrue(passwordHash.startsWith("$2"), "应存 BCrypt 哈希");
        assertFalse(passwordHash.contains(INITIAL_PASSWORD));
        assertTrue(new BCryptPasswordEncoder().matches(INITIAL_PASSWORD, passwordHash));

        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT operator_id, action, target_type, target_id, detail_json FROM audit_log WHERE action = 'ADMIN_INIT'");
        assertNull(audit.get("operator_id"));
        assertEquals("USER", audit.get("target_type"));
        assertEquals(String.valueOf(((Number) admin.get("id")).longValue()), audit.get("target_id"));
        String detail = String.valueOf(audit.get("detail_json"));
        assertTrue(detail.contains("admin"));
        assertFalse(detail.contains(INITIAL_PASSWORD));
        assertEquals(1, adminCount());
        assertEquals(1, auditInitCount());
    }

    @Test
    @Order(2)
    void rerunDoesNotCreateDuplicateAdmin() {
        initializer.run(null);
        assertEquals(1, adminCount());
        assertEquals(1, auditInitCount());
    }

    @Test
    @Order(3)
    void generatesRandomPasswordAndLogsOnceWhenPasswordUnset(CapturedOutput output) {
        jdbcTemplate.update("DELETE FROM sys_user");
        jdbcTemplate.update("DELETE FROM audit_log");

        AdminAccountInitializer generator = new AdminAccountInitializer(jdbcTemplate, "", "");
        generator.run(null);

        Pattern pattern = Pattern.compile("password=([A-Za-z0-9_-]+)");
        Matcher matcher = pattern.matcher(output.getOut());
        assertTrue(matcher.find(), "未设置密码时应在启动日志输出一次随机密码");
        String generatedPassword = matcher.group(1);
        assertTrue(generatedPassword.length() >= 20, "随机密码应为高熵串");

        String username = jdbcTemplate.queryForObject(
                "SELECT username FROM sys_user WHERE role = 'ADMIN'", String.class);
        String passwordHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM sys_user WHERE role = 'ADMIN'", String.class);
        assertEquals("admin", username);
        assertTrue(new BCryptPasswordEncoder().matches(generatedPassword, passwordHash));
        assertEquals(1, auditInitCount());

        generator.run(null);
        long loggedPasswords = pattern.matcher(output.getOut()).results().count();
        assertEquals(1, loggedPasswords, "随机密码只应打印一次");
        assertEquals(1, adminCount());
        assertEquals(1, auditInitCount());
    }

    private int adminCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE role = 'ADMIN'", Integer.class);
        return count == null ? 0 : count;
    }

    private int auditInitCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'ADMIN_INIT'", Integer.class);
        return count == null ? 0 : count;
    }
}
