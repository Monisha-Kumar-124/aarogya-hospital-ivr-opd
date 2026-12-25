-- V2: Extend security_events with structured IVR caller/session tracking,
-- risk escalation, repeat counts, and administrator review workflow.

ALTER TABLE security_events
    ADD COLUMN caller_identifier VARCHAR(64) NULL,
    ADD COLUMN call_session_id VARCHAR(64) NULL,
    ADD COLUMN requested_query VARCHAR(500) NULL,
    ADD COLUMN detected_intent VARCHAR(64) NULL,
    ADD COLUMN detection_reason VARCHAR(500) NULL,
    ADD COLUMN action_taken VARCHAR(32) NOT NULL DEFAULT 'BLOCKED',
    ADD COLUMN repeat_count INT NOT NULL DEFAULT 1,
    ADD COLUMN risk_score INT NOT NULL DEFAULT 25,
    ADD COLUMN caller_flagged BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN review_status VARCHAR(24) NOT NULL DEFAULT 'OPEN',
    ADD COLUMN reviewed_by VARCHAR(64) NULL,
    ADD COLUMN reviewed_at TIMESTAMP NULL,
    ADD COLUMN review_notes VARCHAR(255) NULL,
    ADD INDEX idx_sec_source_created (source_component, created_at),
    ADD INDEX idx_sec_severity (severity),
    ADD INDEX idx_sec_review_status (review_status),
    ADD INDEX idx_sec_session (call_session_id),
    ADD INDEX idx_sec_caller (caller_identifier);
