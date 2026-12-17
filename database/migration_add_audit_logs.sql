USE university_db;

CREATE TABLE IF NOT EXISTS AuditLogs (
    audit_id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    admin_user_id  INT NULL,
    admin_username VARCHAR(50)  NOT NULL,
    admin_name     VARCHAR(100) NOT NULL,
    action_type    ENUM('CREATE', 'UPDATE', 'DELETE') NOT NULL,
    entity_type    ENUM('USER', 'COURSE', 'ENROLLMENT', 'GRADE', 'SYSTEM') NOT NULL,
    entity_id      INT NULL,
    target_label   VARCHAR(150) NOT NULL,
    description    VARCHAR(500) NOT NULL,
    metadata_json  TEXT,
    created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_audit_created_at (created_at DESC, audit_id DESC),
    INDEX idx_audit_admin_username (admin_username),
    INDEX idx_audit_action_entity (action_type, entity_type),
    CONSTRAINT fk_audit_admin_user FOREIGN KEY (admin_user_id) REFERENCES Users(user_id) ON DELETE SET NULL
);
