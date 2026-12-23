# Database Documentation — MySQL 8.0 Schema & Seeding

## 1. Entity-Relationship Diagram

```mermaid
erDiagram
    departments ||--o{ doctors : "employs"
    departments ||--o{ opd_sessions : "schedules"
    doctors ||--o{ opd_sessions : "leads"
    patients ||--o{ opd_tokens : "books"
    departments ||--o{ opd_tokens : "issues"
    doctors ||--o{ opd_tokens : "consults"
    opd_sessions ||--o{ opd_tokens : "slots"
    patients ||--o{ ivr_call_sessions : "initiates"
    ivr_call_sessions ||--o{ ivr_transcript_turns : "contains"

    users {
        bigint id PK
        varchar username UK
        varchar password_hash
        varchar full_name
        varchar role
        boolean active
    }
    departments {
        bigint id PK
        varchar code UK
        varchar name
        varchar tamil_name
        varchar location
        int daily_capacity
        boolean active
    }
    doctors {
        bigint id PK
        varchar employee_code UK
        bigint department_id FK
        varchar full_name
        varchar qualification
        varchar specialization
        int consultation_fee
        boolean available
    }
    opd_sessions {
        bigint id PK
        varchar session_code UK
        bigint department_id FK
        bigint doctor_id FK
        varchar session_label
        varchar day_pattern
        varchar start_time
        varchar end_time
        int max_tokens
    }
    patients {
        bigint id PK
        varchar patient_code UK
        varchar full_name
        int age
        varchar gender
        varchar mobile_number
        varchar previous_mobile
        boolean mobile_verified
        varchar registration_status
        boolean abha_linked
        varchar abha_id
        varchar patient_category
        varchar preferred_language
        varchar edge_case_tag
        timestamp registered_at
    }
    opd_tokens {
        bigint id PK
        varchar token_number UK
        bigint patient_id FK
        bigint department_id FK
        bigint doctor_id FK
        bigint session_id FK
        date booking_date
        int queue_position
        varchar status
        varchar booking_source
        varchar cancellation_reason
    }
    ivr_call_sessions {
        bigint id PK
        varchar call_sid UK
        bigint patient_id FK
        varchar caller_mobile
        varchar selected_language
        varchar current_stage
        varchar call_status
        boolean verified
        varchar otp_code
        int otp_attempts
        varchar booked_token_number
        int duration_seconds
    }
    ivr_transcript_turns {
        bigint id PK
        bigint session_id FK
        int turn_index
        varchar speaker
        varchar language
        varchar stage
        varchar intent
        text message_text
    }
    sms_logs {
        bigint id PK
        varchar recipient_mobile
        varchar message_type
        varchar status
        varchar provider
        varchar token_number
        varchar call_sid
        text message_body
    }
    rag_audit_logs {
        bigint id PK
        varchar actor_username
        varchar actor_role
        text query_text
        varchar allowed_levels
        int retrieved_count
        varchar retrieval_status
        boolean security_flagged
        int latency_ms
    }
    security_events {
        bigint id PK
        varchar event_type
        varchar severity
        varchar actor_username
        varchar source_component
        boolean blocked
        varchar summary
    }
    audit_logs {
        bigint id PK
        varchar actor_username
        varchar actor_role
        varchar action
        varchar entity_type
        varchar entity_id
        text details
    }
```

## 2. Tables & Key Constraints

Schema is managed strictly by **Flyway** (`backend/src/main/resources/db/migration/V1__init_schema.sql`). Hibernate runs with `ddl-auto: validate`.

| Table | Purpose | Unique Constraints | Key Indexes |
|---|---|---|---|
| `users` | Staff authentication & RBAC roles | `username` | PK `id` |
| `departments` | 10 hospital OPD departments (EN + TA names) | `code` | PK `id` |
| `doctors` | 30 doctors linked to departments | `employee_code` | FK `department_id` |
| `opd_sessions` | 60 consultation schedules (Morning/Afternoon/Evening) | `session_code` | FKs `department_id`, `doctor_id` |
| `patients` | Patient profiles incl. edge-case tags & optional ABHA | `patient_code` | `idx_patients_mobile`, `idx_patients_status`, `idx_patients_registered_at` |
| `opd_tokens` | Historical & live OPD tokens | `token_number` | `idx_tokens_booking_date_dept`, `idx_tokens_patient`, `idx_tokens_status` |
| `ivr_call_sessions` | IVR call metadata, OTP state, language, status | `call_sid` | `idx_ivr_status_started`, `idx_ivr_lang` |
| `ivr_transcript_turns` | Bilingual turn-by-turn call transcript | — | `idx_turns_session` (FK cascade delete) |
| `sms_logs` | Mock / provider SMS delivery logs | — | `idx_sms_call_sid`, `idx_sms_token`, `idx_sms_sent_at` |
| `rag_audit_logs` | Every KB retrieval query, sources, latency | — | `idx_rag_created` |
| `security_events` | Prompt injection, RBAC, leakage & canary events | — | `idx_security_created`, `idx_security_type` |
| `audit_logs` | Immutable administrative & analytics audit trail | — | `idx_audit_created`, `idx_audit_action` |

## 3. Concurrency & Integrity Guarantees
- **Token Booking Locking**: `DepartmentRepository.findByIdForUpdate()` acquires a `PESSIMISTIC_WRITE` row lock inside `@Transactional` before checking capacity, duplicate bookings, and calculating the next `queue_position`.
- **Duplicate Booking Protection**: Rejects a second active token (`BOOKED`, `CHECKED_IN`, `IN_CONSULTATION`) for the same `(patient_id, department_id, booking_date)` with HTTP `409 Conflict`.
- **LLM Isolation**: `ai-service` has **no MySQL driver or credentials**; all database access passes through authenticated Spring Boot APIs.

## 4. Idempotent Seeding & Demo Reset
- `datasets/scripts/seed_database.py` uses natural unique keys (`INSERT IGNORE` + lookup guards) so restarting or re-running the `db-seeder` container inserts **0 duplicate records**.
- Staff accounts (`admin`, `ops_admin`, `reception`, `auditor`) are bootstrapped via Spring Boot `DataBootstrap` using `BCryptPasswordEncoder` for guaranteed hash compatibility.
- Safe reset (disabled by default):
  ```bash
  ALLOW_DEMO_RESET=true docker compose run --rm -e ALLOW_DEMO_RESET=true db-seeder python3 /datasets/scripts/seed_database.py --reset
  ```
