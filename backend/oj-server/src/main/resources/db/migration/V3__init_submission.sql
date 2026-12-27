CREATE TABLE submission (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    problem_id BIGINT UNSIGNED NOT NULL,
    testdata_id BIGINT UNSIGNED NOT NULL,
    language VARCHAR(16) NOT NULL,
    source_code MEDIUMTEXT NOT NULL,
    code_sha256 CHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    time_ms INT UNSIGNED NULL,
    memory_kb INT UNSIGNED NULL,
    error_message VARCHAR(8192) NULL,
    rejudge_seq INT UNSIGNED NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    finished_at DATETIME(3) NULL,
    PRIMARY KEY (id),
    KEY idx_submission_user_id (user_id, id),
    KEY idx_submission_problem_status (problem_id, status),
    KEY idx_submission_status_created (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE submission_case (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    submission_id BIGINT UNSIGNED NOT NULL,
    case_index INT UNSIGNED NOT NULL,
    status VARCHAR(16) NOT NULL,
    time_ms INT UNSIGNED NOT NULL DEFAULT 0,
    memory_kb INT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_submission_case (submission_id, case_index)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
