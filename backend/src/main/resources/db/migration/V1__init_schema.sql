-- Hospital IVR & OPD Token Booking System — Initial Schema (MySQL 8.0)

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    email VARCHAR(160),
    role VARCHAR(32) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE departments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(16) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    tamil_name VARCHAR(160),
    location VARCHAR(160) NOT NULL,
    daily_capacity INT NOT NULL DEFAULT 30,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE doctors (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    employee_code VARCHAR(32) NOT NULL UNIQUE,
    department_id BIGINT NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    qualification VARCHAR(120),
    specialization VARCHAR(120),
    room_number VARCHAR(32),
    consultation_fee INT NOT NULL DEFAULT 300,
    available BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_doctors_dept FOREIGN KEY (department_id) REFERENCES departments(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE opd_sessions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_code VARCHAR(48) NOT NULL UNIQUE,
    department_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    session_label VARCHAR(24) NOT NULL,
    day_pattern VARCHAR(48) NOT NULL,
    start_time VARCHAR(10) NOT NULL,
    end_time VARCHAR(10) NOT NULL,
    max_tokens INT NOT NULL DEFAULT 15,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_sessions_dept FOREIGN KEY (department_id) REFERENCES departments(id),
    CONSTRAINT fk_sessions_doc FOREIGN KEY (doctor_id) REFERENCES doctors(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE patients (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    patient_code VARCHAR(32) NOT NULL UNIQUE,
    full_name VARCHAR(140) NOT NULL,
    age INT NOT NULL,
    gender VARCHAR(16) NOT NULL,
    mobile_number VARCHAR(24),
    previous_mobile VARCHAR(24),
    mobile_verified BOOLEAN NOT NULL DEFAULT FALSE,
    registration_status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    abha_linked BOOLEAN NOT NULL DEFAULT FALSE,
    abha_id VARCHAR(48),
    patient_category VARCHAR(32) NOT NULL DEFAULT 'GENERAL',
    preferred_language VARCHAR(16) NOT NULL DEFAULT 'en',
    city VARCHAR(80),
    blood_group VARCHAR(12),
    address VARCHAR(255),
    edge_case_tag VARCHAR(48),
    registered_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_patients_mobile (mobile_number),
    INDEX idx_patients_status (registration_status),
    INDEX idx_patients_registered_at (registered_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE opd_tokens (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    token_number VARCHAR(40) NOT NULL UNIQUE,
    patient_id BIGINT NOT NULL,
    department_id BIGINT NOT NULL,
    doctor_id BIGINT,
    session_id BIGINT,
    booking_date DATE NOT NULL,
    queue_position INT NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'BOOKED',
    booking_source VARCHAR(24) NOT NULL DEFAULT 'ADMIN',
    cancellation_reason VARCHAR(255),
    notes VARCHAR(255),
    booked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_tokens_patient FOREIGN KEY (patient_id) REFERENCES patients(id),
    CONSTRAINT fk_tokens_dept FOREIGN KEY (department_id) REFERENCES departments(id),
    CONSTRAINT fk_tokens_doc FOREIGN KEY (doctor_id) REFERENCES doctors(id),
    CONSTRAINT fk_tokens_session FOREIGN KEY (session_id) REFERENCES opd_sessions(id),
    INDEX idx_tokens_booking_date_dept (booking_date, department_id),
    INDEX idx_tokens_patient (patient_id),
    INDEX idx_tokens_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ivr_call_sessions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    call_sid VARCHAR(64) NOT NULL UNIQUE,
    patient_id BIGINT,
    caller_mobile VARCHAR(24),
    selected_language VARCHAR(16) NOT NULL DEFAULT 'en',
    current_stage VARCHAR(40) NOT NULL DEFAULT 'CALL_INIT',
    call_status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    otp_code VARCHAR(12),
    otp_expires_at TIMESTAMP NULL,
    otp_attempts INT NOT NULL DEFAULT 0,
    booked_token_number VARCHAR(40),
    duration_seconds INT NOT NULL DEFAULT 0,
    error_detail VARCHAR(255),
    context_json TEXT,
    started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMP NULL,
    CONSTRAINT fk_ivr_patient FOREIGN KEY (patient_id) REFERENCES patients(id),
    INDEX idx_ivr_status_started (call_status, started_at),
    INDEX idx_ivr_lang (selected_language)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ivr_transcript_turns (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_id BIGINT NOT NULL,
    turn_index INT NOT NULL,
    speaker VARCHAR(16) NOT NULL,
    language VARCHAR(16) NOT NULL,
    stage VARCHAR(40),
    intent VARCHAR(48),
    message_text TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_turns_session FOREIGN KEY (session_id) REFERENCES ivr_call_sessions(id) ON DELETE CASCADE,
    INDEX idx_turns_session (session_id, turn_index)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE sms_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    recipient_mobile VARCHAR(24) NOT NULL,
    message_type VARCHAR(32) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'DELIVERED',
    provider VARCHAR(24) NOT NULL DEFAULT 'mock',
    token_number VARCHAR(40),
    call_sid VARCHAR(64),
    message_body TEXT NOT NULL,
    sent_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_sms_call_sid (call_sid),
    INDEX idx_sms_token (token_number),
    INDEX idx_sms_sent_at (sent_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE rag_audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_username VARCHAR(64) NOT NULL,
    actor_role VARCHAR(32) NOT NULL,
    query_text TEXT NOT NULL,
    allowed_levels VARCHAR(80),
    retrieved_count INT NOT NULL DEFAULT 0,
    sources_json TEXT,
    retrieval_status VARCHAR(24) NOT NULL,
    security_flagged BOOLEAN NOT NULL DEFAULT FALSE,
    latency_ms INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_rag_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE security_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_type VARCHAR(48) NOT NULL,
    severity VARCHAR(16) NOT NULL,
    actor_username VARCHAR(64),
    actor_role VARCHAR(32),
    source_component VARCHAR(40) NOT NULL,
    blocked BOOLEAN NOT NULL DEFAULT TRUE,
    summary VARCHAR(255) NOT NULL,
    details TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_security_created (created_at),
    INDEX idx_security_type (event_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_username VARCHAR(64) NOT NULL,
    actor_role VARCHAR(32),
    action VARCHAR(64) NOT NULL,
    entity_type VARCHAR(48),
    entity_id VARCHAR(64),
    details TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_audit_created (created_at),
    INDEX idx_audit_action (action)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
