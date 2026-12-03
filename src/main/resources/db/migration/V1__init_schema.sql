-- turbo-system initial schema
-- Portable across MySQL 8 and H2 2.x (MODE=MySQL)

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL,
    email VARCHAR(128) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    display_name VARCHAR(64),
    role VARCHAR(20) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL,
    updated_at DATETIME,
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT uk_users_email UNIQUE (email)
);

CREATE TABLE refresh_tokens (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at DATETIME NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL,
    CONSTRAINT uk_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id)
);
CREATE INDEX idx_refresh_tokens_user ON refresh_tokens (user_id);

CREATE TABLE parts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    part_number VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    category VARCHAR(32) NOT NULL,
    description VARCHAR(512),
    unit VARCHAR(16) NOT NULL DEFAULT 'PCS',
    lifecycle_state VARCHAR(20) NOT NULL,
    current_revision VARCHAR(8) NOT NULL,
    owner_id BIGINT,
    created_by VARCHAR(64),
    created_at DATETIME NOT NULL,
    updated_at DATETIME,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_parts_number UNIQUE (part_number)
);
CREATE INDEX idx_parts_state ON parts (lifecycle_state);
CREATE INDEX idx_parts_category ON parts (category);

CREATE TABLE part_revisions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    part_id BIGINT NOT NULL,
    revision VARCHAR(8) NOT NULL,
    state VARCHAR(20) NOT NULL,
    change_reason VARCHAR(512),
    released_at DATETIME,
    created_by VARCHAR(64),
    created_at DATETIME NOT NULL,
    CONSTRAINT uk_part_revisions_part_rev UNIQUE (part_id, revision),
    CONSTRAINT fk_part_revisions_part FOREIGN KEY (part_id) REFERENCES parts (id)
);
CREATE INDEX idx_part_revisions_part ON part_revisions (part_id);

CREATE TABLE bom_lines (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    parent_part_id BIGINT NOT NULL,
    child_part_id BIGINT NOT NULL,
    quantity DECIMAL(18, 4) NOT NULL,
    unit VARCHAR(16),
    find_number INT,
    reference_designator VARCHAR(128),
    effective_from DATE,
    effective_to DATE,
    created_by VARCHAR(64),
    created_at DATETIME NOT NULL,
    updated_at DATETIME,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_bom_lines_parent_child UNIQUE (parent_part_id, child_part_id),
    CONSTRAINT fk_bom_lines_parent FOREIGN KEY (parent_part_id) REFERENCES parts (id),
    CONSTRAINT fk_bom_lines_child FOREIGN KEY (child_part_id) REFERENCES parts (id)
);
CREATE INDEX idx_bom_lines_parent ON bom_lines (parent_part_id);
CREATE INDEX idx_bom_lines_child ON bom_lines (child_part_id);

CREATE TABLE ecns (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(32) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    state VARCHAR(20) NOT NULL,
    priority VARCHAR(16) NOT NULL,
    requester_id BIGINT NOT NULL,
    requester_name VARCHAR(64),
    assignee_id BIGINT,
    assignee_name VARCHAR(64),
    submitted_at DATETIME,
    decided_at DATETIME,
    implemented_at DATETIME,
    created_at DATETIME NOT NULL,
    updated_at DATETIME,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_ecns_code UNIQUE (code),
    CONSTRAINT fk_ecns_requester FOREIGN KEY (requester_id) REFERENCES users (id),
    CONSTRAINT fk_ecns_assignee FOREIGN KEY (assignee_id) REFERENCES users (id)
);
CREATE INDEX idx_ecns_state ON ecns (state);
CREATE INDEX idx_ecns_requester ON ecns (requester_id);

CREATE TABLE ecn_affected_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ecn_id BIGINT NOT NULL,
    part_id BIGINT NOT NULL,
    change_type VARCHAR(16) NOT NULL,
    note VARCHAR(255),
    CONSTRAINT uk_ecn_items_ecn_part UNIQUE (ecn_id, part_id),
    CONSTRAINT fk_ecn_items_ecn FOREIGN KEY (ecn_id) REFERENCES ecns (id),
    CONSTRAINT fk_ecn_items_part FOREIGN KEY (part_id) REFERENCES parts (id)
);
CREATE INDEX idx_ecn_items_part ON ecn_affected_items (part_id);

CREATE TABLE ecn_transitions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ecn_id BIGINT NOT NULL,
    from_state VARCHAR(20) NOT NULL,
    to_state VARCHAR(20) NOT NULL,
    event VARCHAR(20) NOT NULL,
    actor VARCHAR(64) NOT NULL,
    remark VARCHAR(500),
    created_at DATETIME NOT NULL,
    CONSTRAINT fk_ecn_transitions_ecn FOREIGN KEY (ecn_id) REFERENCES ecns (id)
);
CREATE INDEX idx_ecn_transitions_ecn ON ecn_transitions (ecn_id);

CREATE TABLE audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    request_id VARCHAR(64),
    actor VARCHAR(64) NOT NULL,
    action VARCHAR(64) NOT NULL,
    entity_type VARCHAR(64) NOT NULL,
    entity_id VARCHAR(64),
    detail VARCHAR(2000),
    ip VARCHAR(64),
    created_at DATETIME NOT NULL
);
CREATE INDEX idx_audit_logs_created ON audit_logs (created_at);
CREATE INDEX idx_audit_logs_actor ON audit_logs (actor);
CREATE INDEX idx_audit_logs_action ON audit_logs (action);

CREATE TABLE sequence_counter (
    seq_name VARCHAR(64) PRIMARY KEY,
    counter_value BIGINT NOT NULL DEFAULT 0
);
