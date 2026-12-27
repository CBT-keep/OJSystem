CREATE TABLE problem (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    title VARCHAR(200) NOT NULL,
    description_md MEDIUMTEXT NOT NULL,
    input_md MEDIUMTEXT NOT NULL,
    output_md MEDIUMTEXT NOT NULL,
    samples_json JSON NOT NULL,
    time_limit_ms INT UNSIGNED NOT NULL DEFAULT 1000,
    memory_limit_mb INT UNSIGNED NOT NULL DEFAULT 256,
    difficulty VARCHAR(16) NOT NULL DEFAULT 'EASY',
    tags_json JSON NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    owner_id BIGINT UNSIGNED NOT NULL,
    active_testdata_id BIGINT UNSIGNED NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_problem_status_id (status, id),
    KEY idx_problem_owner (owner_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE problem_testdata (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    problem_id BIGINT UNSIGNED NOT NULL,
    version INT UNSIGNED NOT NULL,
    object_key VARCHAR(255) NOT NULL,
    sha256 CHAR(64) NOT NULL,
    size_bytes BIGINT UNSIGNED NOT NULL,
    case_count INT UNSIGNED NOT NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_testdata_problem_version (problem_id, version),
    UNIQUE KEY uk_testdata_object_key (object_key),
    KEY idx_testdata_problem (problem_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
