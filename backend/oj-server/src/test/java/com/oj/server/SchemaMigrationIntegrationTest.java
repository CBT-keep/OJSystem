package com.oj.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
class SchemaMigrationIntegrationTest {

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
        registry.add("INITIAL_ADMIN_PASSWORD", () -> "Test#Init123");
        registry.add("app.jwt.secret", () -> "0123456789abcdef0123456789abcdef");
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void flywayAppliesAllMigrationsInOrder() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");
        List<String> versions = rows.stream().map(r -> String.valueOf(r.get("version"))).toList();
        assertEquals(List.of("1", "2", "3", "4"), versions);

        Integer failed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success <> 1", Integer.class);
        assertEquals(0, failed);
    }

    @Test
    void tablesMatchSchemaDocColumns() {
        Map<String, List<String>> expected = new LinkedHashMap<>();
        expected.put("audit_log", List.of(
                "id", "operator_id", "action", "target_type", "target_id",
                "detail_json", "ip", "created_at"));
        expected.put("problem", List.of(
                "id", "title", "description_md", "input_md", "output_md", "samples_json",
                "time_limit_ms", "memory_limit_mb", "difficulty", "tags_json", "status",
                "owner_id", "active_testdata_id", "created_at", "updated_at"));
        expected.put("problem_testdata", List.of(
                "id", "problem_id", "version", "object_key", "sha256",
                "size_bytes", "case_count", "created_by", "created_at"));
        expected.put("submission", List.of(
                "id", "user_id", "problem_id", "testdata_id", "language", "source_code",
                "code_sha256", "status", "time_ms", "memory_kb", "error_message",
                "rejudge_seq", "created_at", "finished_at"));
        expected.put("submission_case", List.of(
                "id", "submission_id", "case_index", "status", "time_ms", "memory_kb"));
        expected.put("sys_user", List.of(
                "id", "username", "password_hash", "real_name", "role", "status",
                "password_reset_required", "created_at", "updated_at"));

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT table_name, column_name FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history' "
                        + "ORDER BY table_name, ordinal_position");
        Map<String, List<String>> actual = rows.stream().collect(Collectors.groupingBy(
                r -> String.valueOf(r.get("table_name")).toLowerCase(),
                Collectors.mapping(r -> String.valueOf(r.get("column_name")).toLowerCase(), Collectors.toList())));

        assertEquals(expected, new LinkedHashMap<>(actual));
    }

    @Test
    void keyColumnTypesAndAutoIncrementMatchSchemaDoc() {
        Map<String, String> expectedTypes = Map.ofEntries(
                Map.entry("sys_user.id", "bigint unsigned"),
                Map.entry("sys_user.username", "varchar(64)"),
                Map.entry("sys_user.password_hash", "varchar(100)"),
                Map.entry("sys_user.password_reset_required", "tinyint(1)"),
                Map.entry("sys_user.created_at", "datetime(3)"),
                Map.entry("sys_user.updated_at", "datetime(3)"),
                Map.entry("problem.description_md", "mediumtext"),
                Map.entry("problem.samples_json", "json"),
                Map.entry("problem.tags_json", "json"),
                Map.entry("problem.active_testdata_id", "bigint unsigned"),
                Map.entry("problem_testdata.sha256", "char(64)"),
                Map.entry("problem_testdata.object_key", "varchar(255)"),
                Map.entry("submission.source_code", "mediumtext"),
                Map.entry("submission.code_sha256", "char(64)"),
                Map.entry("submission.error_message", "varchar(8192)"),
                Map.entry("submission.finished_at", "datetime(3)"),
                Map.entry("submission_case.time_ms", "int unsigned"),
                Map.entry("audit_log.detail_json", "json"),
                Map.entry("audit_log.ip", "varchar(45)"),
                Map.entry("audit_log.operator_id", "bigint unsigned"));

        Map<String, String> actualTypes = new HashMap<>();
        Map<String, String> extras = new HashMap<>();
        jdbcTemplate.query(
                "SELECT table_name, column_name, column_type, extra FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE()",
                rs -> {
                    String key = rs.getString("table_name").toLowerCase() + "." + rs.getString("column_name").toLowerCase();
                    actualTypes.put(key, rs.getString("column_type").toLowerCase());
                    extras.put(key, rs.getString("extra").toLowerCase());
                });

        expectedTypes.forEach((column, type) -> assertEquals(type, actualTypes.get(column), column));
        for (String table : List.of("sys_user", "problem", "problem_testdata", "submission", "submission_case", "audit_log")) {
            String idKey = table + ".id";
            assertEquals("bigint unsigned", actualTypes.get(idKey), idKey);
            assertTrue(extras.get(idKey).contains("auto_increment"), idKey);
        }
    }

    @Test
    void indexesAndUniqueConstraintsMatchSchemaDoc() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT table_name, index_name, non_unique, column_name FROM information_schema.statistics "
                        + "WHERE table_schema = DATABASE() ORDER BY table_name, index_name, seq_in_index");
        Map<String, String> indexColumns = new LinkedHashMap<>();
        Map<String, Boolean> indexUnique = new HashMap<>();
        for (Map<String, Object> row : rows) {
            String key = row.get("table_name").toString().toLowerCase()
                    + "." + row.get("index_name").toString().toLowerCase();
            String column = row.get("column_name").toString().toLowerCase();
            indexColumns.merge(key, column, (left, right) -> left + "," + right);
            indexUnique.put(key, ((Number) row.get("non_unique")).intValue() == 0);
        }

        Map<String, String> expectedIndexes = new LinkedHashMap<>();
        expectedIndexes.put("sys_user.uk_sys_user_username", "username");
        expectedIndexes.put("sys_user.idx_sys_user_role_status", "role,status");
        expectedIndexes.put("problem.idx_problem_status_id", "status,id");
        expectedIndexes.put("problem.idx_problem_owner", "owner_id");
        expectedIndexes.put("problem_testdata.uk_testdata_problem_version", "problem_id,version");
        expectedIndexes.put("problem_testdata.uk_testdata_object_key", "object_key");
        expectedIndexes.put("problem_testdata.idx_testdata_problem", "problem_id,id");
        expectedIndexes.put("submission.idx_submission_user_id", "user_id,id");
        expectedIndexes.put("submission.idx_submission_problem_status", "problem_id,status");
        expectedIndexes.put("submission.idx_submission_status_created", "status,created_at");
        expectedIndexes.put("submission_case.uk_submission_case", "submission_id,case_index");
        expectedIndexes.put("audit_log.idx_audit_operator_time", "operator_id,created_at");
        expectedIndexes.put("audit_log.idx_audit_target", "target_type,target_id");
        expectedIndexes.forEach((key, columns) -> assertEquals(columns, indexColumns.get(key), key));

        List<String> uniqueIndexes = List.of(
                "sys_user.uk_sys_user_username",
                "problem_testdata.uk_testdata_problem_version",
                "problem_testdata.uk_testdata_object_key",
                "submission_case.uk_submission_case");
        uniqueIndexes.forEach(key -> assertTrue(indexUnique.get(key), key + " 应为唯一索引"));
        expectedIndexes.keySet().stream()
                .filter(key -> !uniqueIndexes.contains(key))
                .forEach(key -> assertEquals(Boolean.FALSE, indexUnique.get(key), key + " 应为普通索引"));
    }
}
