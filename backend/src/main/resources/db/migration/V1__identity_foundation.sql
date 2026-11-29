-- ElectroMart identity foundation, MySQL 8.0.40 / InnoDB.
-- Application and migration connections must use UTC for DATETIME values.
-- This creates persistence only: authentication, revocation and RBAC service
-- enforcement are separate implementation work. No account or shop is seeded.
SET time_zone = '+00:00';

CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    -- Usernames are canonical lowercase ASCII. The application must use the
    -- same Locale.ROOT canonicalization for login and creation; passwords are
    -- never canonicalized. Display names remain Unicode.
    username VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    password_hash VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    display_name VARCHAR(150) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    security_version BIGINT NOT NULL DEFAULT 0,
    failed_login_count INT NOT NULL DEFAULT 0,
    failed_window_started_at DATETIME(6) NULL,
    locked_until DATETIME(6) NULL,
    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT NULL,
    updated_by BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_users_username (username),
    KEY ix_users_created_by (created_by),
    KEY ix_users_updated_by (updated_by),
    CONSTRAINT fk_users_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_users_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_users_username CHECK (
        CHAR_LENGTH(username) BETWEEN 3 AND 100
        AND REGEXP_LIKE(LEFT(username, 1), '^[a-z0-9]$', 'c')
        AND NOT REGEXP_LIKE(username, '[^a-z0-9._-]', 'c')
    ),
    CONSTRAINT ck_users_password_hash CHECK (CHAR_LENGTH(password_hash) > 0),
    CONSTRAINT ck_users_display_name CHECK (CHAR_LENGTH(TRIM(display_name)) > 0),
    CONSTRAINT ck_users_active CHECK (active IN (0, 1)),
    CONSTRAINT ck_users_must_change_password CHECK (must_change_password IN (0, 1)),
    CONSTRAINT ck_users_versions CHECK (version >= 0 AND security_version >= 0),
    CONSTRAINT ck_users_failure_count CHECK (failed_login_count BETWEEN 0 AND 5),
    CONSTRAINT ck_users_failure_window CHECK (
        (failed_login_count = 0 AND failed_window_started_at IS NULL AND locked_until IS NULL)
        OR (failed_login_count > 0 AND failed_window_started_at IS NOT NULL)
    ),
    CONSTRAINT ck_users_lock CHECK (
        locked_until IS NULL
        OR (failed_login_count = 5 AND locked_until > failed_window_started_at)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE shops (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(50) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(150) NOT NULL,
    gstin VARCHAR(15) CHARACTER SET ascii COLLATE ascii_bin NULL,
    address TEXT NOT NULL,
    timezone VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'Asia/Kolkata',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT NULL,
    updated_by BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_shops_code (code),
    KEY ix_shops_created_by (created_by),
    KEY ix_shops_updated_by (updated_by),
    CONSTRAINT fk_shops_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_shops_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_shops_code CHECK (CHAR_LENGTH(TRIM(code)) > 0),
    CONSTRAINT ck_shops_name CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT ck_shops_timezone CHECK (CHAR_LENGTH(TRIM(timezone)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE roles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(50) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(100) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_roles_code (code),
    CONSTRAINT ck_roles_builtin CHECK (code IN ('ADMIN', 'MANAGER', 'CASHIER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE permissions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    description VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_permissions_code (code),
    CONSTRAINT ck_permissions_code CHECK (CHAR_LENGTH(TRIM(code)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_roles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    -- The launch policy permits one business role per user, not stacked grants.
    UNIQUE KEY uq_user_roles_user (user_id),
    KEY ix_user_roles_role (role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE role_permissions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_role_permissions_pair (role_id, permission_id),
    KEY ix_role_permissions_permission (permission_id),
    CONSTRAINT fk_role_permissions_role FOREIGN KEY (role_id) REFERENCES roles (id),
    CONSTRAINT fk_role_permissions_permission FOREIGN KEY (permission_id) REFERENCES permissions (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE auth_sessions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    family_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    user_id BIGINT NOT NULL,
    shop_id BIGINT NOT NULL,
    security_version BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6) NULL,
    revocation_reason VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_auth_sessions_family (family_id),
    -- The composite candidate key lets token rows enforce family/user agreement.
    UNIQUE KEY uq_auth_sessions_family_user (family_id, user_id),
    KEY ix_auth_sessions_user_state (user_id, revoked_at, expires_at),
    KEY ix_auth_sessions_shop (shop_id),
    KEY ix_auth_sessions_expiry (expires_at),
    CONSTRAINT fk_auth_sessions_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_auth_sessions_shop FOREIGN KEY (shop_id) REFERENCES shops (id),
    CONSTRAINT ck_auth_sessions_security_version CHECK (security_version >= 0),
    CONSTRAINT ck_auth_sessions_expiry CHECK (
        expires_at > created_at AND expires_at <= created_at + INTERVAL 7 DAY
    ),
    CONSTRAINT ck_auth_sessions_revocation CHECK (
        (revoked_at IS NULL AND revocation_reason IS NULL)
        OR (revoked_at IS NOT NULL AND revoked_at >= created_at AND revocation_reason IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE refresh_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    token_hash BINARY(32) NOT NULL,
    family_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at DATETIME(6) NOT NULL,
    consumed_at DATETIME(6) NULL,
    revoked_at DATETIME(6) NULL,
    replaced_by_id BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_refresh_tokens_hash (token_hash),
    -- This key is needed for the same-family successor foreign key below.
    UNIQUE KEY uq_refresh_tokens_id_family_user (id, family_id, user_id),
    KEY ix_refresh_tokens_family_user (family_id, user_id),
    KEY ix_refresh_tokens_user_expiry (user_id, expires_at),
    KEY ix_refresh_tokens_successor (replaced_by_id, family_id, user_id),
    CONSTRAINT fk_refresh_tokens_session FOREIGN KEY (family_id, user_id)
        REFERENCES auth_sessions (family_id, user_id),
    CONSTRAINT fk_refresh_tokens_successor FOREIGN KEY (replaced_by_id, family_id, user_id)
        REFERENCES refresh_tokens (id, family_id, user_id),
    CONSTRAINT ck_refresh_tokens_expiry CHECK (expires_at > created_at),
    CONSTRAINT ck_refresh_tokens_consumption CHECK (
        (consumed_at IS NULL AND replaced_by_id IS NULL)
        OR (consumed_at IS NOT NULL AND consumed_at >= created_at AND replaced_by_id IS NOT NULL)
    ),
    CONSTRAINT ck_refresh_tokens_revocation CHECK (revoked_at IS NULL OR revoked_at >= created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Rotation still requires user -> session -> token transaction locks: exactly
-- one active successor, no cycles, immutable family expiry and token expiry
-- bounded by session expiry are service invariants, not guaranteed by these FKs.
-- Delete expired token chains in a constraint-safe maintenance transaction.

CREATE TABLE audit_logs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NULL,
    actor_id BIGINT NULL,
    action VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    outcome VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    entity_type VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    entity_id BIGINT NULL,
    correlation_id VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NULL,
    -- Historical identifier only: no FK to expiring session/token rows.
    session_family_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    details JSON NOT NULL,
    occurred_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_audit_logs_shop_time (shop_id, occurred_at),
    KEY ix_audit_logs_actor_time (actor_id, occurred_at),
    KEY ix_audit_logs_entity (entity_type, entity_id),
    KEY ix_audit_logs_correlation (correlation_id),
    KEY ix_audit_logs_session (session_family_id),
    CONSTRAINT fk_audit_logs_shop FOREIGN KEY (shop_id) REFERENCES shops (id),
    CONSTRAINT fk_audit_logs_actor FOREIGN KEY (actor_id) REFERENCES users (id),
    CONSTRAINT ck_audit_logs_outcome CHECK (outcome IN ('SUCCESS', 'FAILURE', 'DENIED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Runtime privileges must prohibit UPDATE/DELETE on audit_logs. The schema does
-- not itself make JSON safe: services must allowlist details and exclude secrets.
