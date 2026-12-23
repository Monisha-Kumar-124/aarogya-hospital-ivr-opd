# Hospital Architecture & System Design — Aarogya AI IVR & OPD Token Booking System

All diagrams use Mermaid syntax strictly verified against the deployed Docker Compose stack.

## 1. Overall System Architecture

```mermaid
flowchart TB
    subgraph Clients["Browser & Telephony Clients"]
        ADM["Admin Dashboard (/admin)"]
        SIM["Virtual Phone Simulator (/simulator)"]
        TEL["External Telephony (Twilio / Exotel Webhook)"]
    end

    subgraph Edge["Combined Frontend Container (Nginx :3000)"]
        NGX["Nginx Reverse Proxy"]
    end

    subgraph App["Core Services"]
        BE["Spring Boot 3.3.4 Backend (:8080)"]
        AI["FastAPI AI / RAG / Speech Service (:8000)"]
    end

    subgraph Data["Data & AI Runtime"]
        DB[("MySQL 8.0 (hospital_ivr)")]
        CHR[("ChromaDB 0.5.23 Vector Store")]
        OL["Ollama Runtime (qwen3:4b)"]
    end

    ADM --> NGX
    SIM --> NGX
    TEL -->|"HTTPS Webhook"| BE
    NGX -->|"/api/** & SSE /api/events/stream"| BE
    BE -->|"JPA / Flyway (Transactions)"| DB
    BE -->|"X-Internal-Service-Key"| AI
    AI -->|"Allow-listed REST /api/internal/**"| BE
    AI -->|"RBAC-filtered Vectors"| CHR
    AI -->|"think=false JSON/Text"| OL
```

## 2. Frontend Dual-App Architecture (Single Docker Image)

```mermaid
flowchart LR
    IMG["Single Docker Image: hospital-frontend (nginx:1.27-alpine)"]
    IMG --> R1["/admin/ -> admin-dashboard/dist (React 18 + Vite + Tailwind + Recharts)"]
    IMG --> R2["/simulator/ -> virtual-phone/dist (React 18 + Vite + Tailwind)"]
    IMG --> P1["/api/events/stream -> backend:8080 (SSE, buffering off)"]
    IMG --> P2["/api/** -> backend:8080 (REST API)"]
```

## 3. Backend Spring Boot Layered Architecture

```mermaid
flowchart TB
    C["REST Controllers (Auth, Dashboard, Patients, Tokens, Departments, IVR, SMS, RAG, Security, Audit, Analytics, Assistant, Simulator, Telephony, Internal, Events)"]
    F["Security Filters (InternalServiceAuthFilter, JwtAuthFilter, @PreAuthorize RBAC)"]
    S["Services (PatientService, TokenService, IvrService, SmsService, AnalyticsService, AuditService, AiClientService, TelephonyProviderService, RealtimeEventService)"]
    R["Spring Data JPA Repositories (12 Entities, Pessimistic Locking on Department)"]
    M[("MySQL 8.0 (Flyway V1 Schema)")]

    F --> C --> S --> R --> M
```

## 4. Multilingual AI Voice Pipeline

```mermaid
flowchart LR
    SP["Patient Speech (WebM/WAV/Audio)"] --> ASR["faster-whisper (INT8 CPU / Large-v3-Turbo GPU)"]
    ASR --> LLM["Dialogue Engine + Qwen3-4B (Ollama)"]
    DTMF["DTMF Keypad / Text"] --> LLM
    LLM -->|"Validated Structured Action"| BE["Spring Boot Transaction Engine"]
    BE --> DB[("MySQL 8.0")]
    BE --> SMS["Mock / Provider SMS Service"]
    BE -->|"Grounded Response Text"| TTS["edge-tts (EN-IN / TA-IN) + espeak-ng Fallback"]
    TTS --> OUT["Spoken Patient Response"]
```

## 5. Secure RAG Pipeline (5-Layer Defense)

```mermaid
flowchart TB
    Q["User Query + Verified JWT Role"] --> L1["Layer 1: Prompt-Injection & Canary Scanner"]
    L1 -->|"Clean"| L2["Layer 2: Role-Topic & Cross-User Leakage Check"]
    L2 -->|"Authorized"| L3["Layer 3: ChromaDB Pre-Retrieval Filter (access_level IN allowed)"]
    L3 --> L4["Layer 4: Retrieved Document Taint Stripper & XML Wrapper"]
    L4 --> GEN["Qwen3-4B Grounded Generation"]
    GEN --> L5["Layer 5: Output Redaction Filter (Canaries / Secrets / Raw Mobiles)"]
    L5 --> RES["Cited Response + Audit Log"]
    L1 -->|"Blocked"| SEC["Log security_events + SSE Alert"]
    L2 -->|"Denied"| SEC
```

## 6. 10-Stage Patient IVR Conversation Flow

```mermaid
stateDiagram-v2
    [*] --> CALL_INIT
    CALL_INIT --> LANGUAGE_SELECTION: Greeting (EN / TA / Tanglish)
    LANGUAGE_SELECTION --> PATIENT_IDENTIFICATION: Select Language (DTMF 1/2/3 or Voice)
    PATIENT_IDENTIFICATION --> OTP_VERIFICATION: Mobile Lookup (Single / Shared / New)
    OTP_VERIFICATION --> DEPARTMENT_SELECTION: Existing Verified
    OTP_VERIFICATION --> PATIENT_REGISTRATION: New Caller Verified
    PATIENT_REGISTRATION --> DEPARTMENT_SELECTION: Registered (ABHA Optional)
    DEPARTMENT_SELECTION --> CONFIRMATION: Live Capacity Check & Atomic Token Booking
    CONFIRMATION --> COMPLETED: Token Ticket + Confirmation SMS Logged
    OTP_VERIFICATION --> COMPLETED: Max 3 Attempts Exceeded (Failed)
```

## 7. Database Interaction & Transaction Boundaries

```mermaid
sequenceDiagram
    participant Sim as Virtual Phone (/simulator)
    participant BE as Spring Boot (TokenService)
    participant DB as MySQL 8.0
    participant Adm as Admin Dashboard (/admin)

    Sim->>BE: POST /api/simulator/call/turn (Dept CAR)
    BE->>DB: SELECT Department FOR UPDATE (Pessimistic Lock)
    BE->>DB: Check Duplicate Active Booking (Patient + Dept + Date)
    BE->>DB: Check Daily Capacity & Compute Next Queue #
    BE->>DB: INSERT opd_tokens + INSERT sms_logs + INSERT audit_logs
    DB-->>BE: Commit (Unique OPD-YYYYMMDD-CAR-NNN)
    BE-->>Adm: SSE Event TOKEN_BOOKED (Live Refresh)
    BE-->>Sim: Confirmed Token + Mock SMS + TTS Audio
```

## 8. Docker Compose Deployment Topology

```mermaid
flowchart TB
    subgraph Host["Docker Host (Port 3000 / 8080 / 8000)"]
        FE["hospital-frontend (nginx:1.27-alpine, :3000->80)"]
        BE["hospital-backend (temurin:21-jre, :8080)"]
        AI["hospital-ai-service (python:3.12-slim, :8000)"]
        MY["hospital-mysql (mysql:8.0)"]
        CH["hospital-chromadb (chroma:0.5.23)"]
        OL["hospital-ollama (ollama:latest)"]
        OI["hospital-ollama-init (one-shot model pull)"]
        SD["hospital-db-seeder (one-shot idempotent seed)"]
    end
    FE --> BE
    FE --> AI
    BE --> MY
    BE --> AI
    SD --> MY
    OI --> OL
    AI --> CH
    AI --> OL
    AI --> BE
```

## 9. Service-to-Service Communication Matrix

| Source | Target | Protocol / Auth | Purpose |
|---|---|---|---|
| Browser `/admin` | `frontend` -> `backend` | HTTP REST + JWT Bearer / SSE `?token=` | Admin operations, analytics, AI chat, live updates |
| Browser `/simulator` | `frontend` -> `backend` | HTTP REST (public `/api/simulator/**`) | Virtual phone calls, audio upload, SMS inbox |
| `backend` | `mysql` | JDBC (HikariCP) | Sole database writer/reader (Flyway + JPA) |
| `backend` | `ai-service` | HTTP + `X-Internal-Service-Key` | IVR turns, ASR, TTS, RAG, Assistant, Security probes |
| `ai-service` | `backend` | HTTP `/api/internal/**` + `X-Internal-Service-Key` | Allow-listed analytics, audit logging, security events |
| `ai-service` | `chromadb` | HTTP REST (`chromadb==0.5.23`) | Vector storage & RBAC metadata-filtered retrieval |
| `ai-service` | `ollama` | HTTP `/api/chat` (`think: false`) | Qwen3-4B multilingual dialogue & synthesis |
