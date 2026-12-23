# Project Documentation — Aarogya AI-Powered Hospital IVR & OPD Token Booking System

## 1. Abstract
The **Aarogya AI-Powered Hospital IVR & OPD Token Booking System** is an end-to-end, Dockerized healthcare platform that integrates a natural multilingual receptionist IVR ("Ananya"), a browser-based Patient Helpline Desk, a refined Hospital Operations Dashboard, a live Operations Assistant with dynamic charts, a strictly allow-listed 15-template hospital analytics layer, and a 5-layer access-controlled Retrieval-Augmented Generation (RAG) engine. Built on React 18 + TypeScript + Tailwind CSS, Java 21 + Spring Boot 3.3.4 + Spring Security, MySQL 8.0, Python 3.12 FastAPI, ChromaDB 0.5.23, Ollama `qwen3:4b`, `intfloat/multilingual-e5-base`, `faster-whisper` (`large-v3-turbo`), and 3-tier female TTS (`edge-tts` / `gTTS` / `espeak-ng`), both frontend web applications run independently yet share a single Nginx Docker image, backend, and database.

## 2. Problem Statement
Outpatient departments (OPDs) in Indian hospitals face severe front-desk congestion, long telephone queues, language barriers (especially English, Tamil, and code-mixed Tamil-English speakers), duplicate registrations, shared family mobile numbers, and poor real-time visibility into queue capacity and call analytics. Meanwhile, naively connecting LLMs to hospital databases or internal documents exposes organizations to fabricated token numbers, SQL injection, prompt injection, cross-user data leakage, and unauthorized disclosure of restricted policies.

## 3. Objectives
1. Deliver **two independent web applications** (`/admin/` and `/simulator/`) packaged inside **one combined Nginx Docker image**.
2. Support **English, Tamil, and English-Tamil code-mixed (Tanglish)** natural receptionist conversations covering both general hospital enquiries and OPD token booking (no OTP step) with optional ABHA linkage.
3. Enforce **concurrency-safe, duplicate-protected OPD token generation** exclusively inside Spring Boot + MySQL, with mandatory **spoken token announcements aloud**.
4. Provide an **Operations Assistant** combining 15 live allow-listed analytics templates, accurate dynamic Recharts visualizations, and cited policy answers.
5. Implement **5-layer RAG security protections** validated against a controlled 40-case adversarial benchmark.
6. Generate **8 reproducible synthetic hospital datasets** (`seed=42`) with dynamic today-anchored seeding and zero real PII or valid ABHA identifiers.
7. Automate **end-to-end Docker deployment** including database migrations, idempotent seeding, model preloading, and KB ingestion.

## 4. Proposed Solution & Scope
- **Shared Core Backend (`backend/`)**: Spring Boot 3.3.4 owns all MySQL transactions, JWT authentication, RBAC (`SUPER_ADMIN`, `HOSPITAL_ADMIN`, `RECEPTIONIST`, `SECURITY_AUDITOR`), SMS confirmation delivery, telephony provider adapters (`mock`, `twilio`, `exotel`), and real-time Server-Sent Events (SSE).
- **Isolated AI & RAG Service (`ai-service/`)**: FastAPI has **zero MySQL access** and communicates with Spring Boot solely via `X-Internal-Service-Key` using pooled HTTP connections.
- **Two Independent SPAs (`frontend/`)**:
  - `admin-dashboard` (`/admin/`): 10 polished modules (Hospital Overview with 4 live charts, Operations Assistant, Patients, OPD Tokens, Departments & Doctors, Call Center & IVR, SMS Notifications, Knowledge Base, Security & Compliance, Audit Logs).
  - `virtual-phone` (`/simulator/`): Feature-phone Patient Helpline Desk with LCD, DTMF keypad, Whisper Large-v3-Turbo microphone input, natural female voice playback, general enquiry quick-chips, live bilingual transcript, confirmed token card with **Replay Announcement**, and SMS message log.

## 5. Functional Requirements
- Natural receptionist call handling (`en`, `ta`, `en-ta`) with automatic language detection and mid-call switching.
- General hospital enquiries without forcing booking: hospital timings, departments, live doctor availability, consultation schedules, queue wait counts, and public policy FAQs.
- Direct caller identification, registration (optional placeholder `DEMO-ABHA-XXXX-XXXX`), OPD token booking, and cancellation **without OTP verification**.
- Mandatory **spoken OPD token announcement** aloud (token number, department, consulting doctor, room number, date, queue position) with SMS confirmation as an additional copy.
- Multi-turn Operations Assistant with 15 allow-listed analytics templates, dynamic window parsing, auto-horizontal Bar/Line/Area/Pie/Donut charts, and cited policy answers.
- Live security compliance check (`POST /api/security/probe`) and immutable audit logging.

## 6. Non-Functional Requirements
- **Security**: Stateless HMAC-SHA256 JWT, BCrypt password hashing, constant-time internal service key check, pre-retrieval ChromaDB RBAC, prompt-injection scanning, document taint stripping, canary/PII output redaction.
- **Reliability**: Idempotent Flyway migrations and dynamic date-shifted database seeder, deterministic receptionist fallback when LLM times out, 3-tier female TTS fallback (`edge-tts` → `gTTS` → offline `espeak-ng`).
- **Portability**: Single-command `docker compose up -d` with model preloading and optional `docker-compose.gpu.yml`.
- **Privacy**: Strictly synthetic dataset generation; mobile numbers masked for non-privileged roles.

## 7. Technology Stack
| Layer | Technology |
|---|---|
| Frontend (Dual App) | React 18, TypeScript, Vite 6, Tailwind CSS v3, Recharts, Lucide, Nginx 1.27 |
| Backend | Java 21, Spring Boot 3.3.4, Spring Security, JPA/Hibernate, Flyway, JJWT 0.12.6 |
| Database | MySQL 8.0 (`utf8mb4`) |
| AI / RAG Service | Python 3.12, FastAPI, ChromaDB 0.5.23, `sentence-transformers` (hybrid semantic + lexical reranking) |
| LLM Runtime | Ollama (`qwen3:4b`, `think: false`, `keep_alive: 30m`) |
| Embeddings | `intfloat/multilingual-e5-base` |
| Speech (ASR / TTS) | `faster-whisper` (`large-v3-turbo`, INT8 CPU / FP16 GPU), 3-tier female TTS (`edge-tts 7.4.2` / `gTTS 2.5.4` / offline `espeak-ng`) |
| Orchestration | Docker Engine & Docker Compose |

## 8. Limitations & Future Enhancements
- **CPU-only Host**: No NVIDIA GPU available; `large-v3-turbo` and `qwen3:4b` run on CPU (slower than GPU), and QLoRA/Whisper fine-tuning scripts are provided for GPU deployment rather than run on CPU.
- **Telephony Mock Mode**: Real inbound calls require provisioning a commercial virtual number (Exotel, Airtel Business, Tata Tele, or Twilio) and completing India DLT SMS registration.
- **Synthetic ASR Benchmark**: WER/CER evaluation uses synthetic TTS-to-ASR roundtrips plus accent/noise perturbations; production benchmarking should include real human-recorded Tamil and English hospital calls.
- **Future Enhancements**: Redis-backed distributed SSE pub/sub for horizontal scaling, real-time WebRTC audio streaming, additional Indian languages (Hindi, Telugu, Malayalam, Kannada), and ABDM sandbox integration with legal consent flows.

## 9. Related Documentation
See [SYSTEM_ARCHITECTURE.md](SYSTEM_ARCHITECTURE.md), [AI_MODEL_DOCUMENTATION.md](AI_MODEL_DOCUMENTATION.md), [RAG_DOCUMENTATION.md](RAG_DOCUMENTATION.md), [DATABASE_DOCUMENTATION.md](DATABASE_DOCUMENTATION.md), [API_DOCUMENTATION.md](API_DOCUMENTATION.md), [DOCKER_DEPLOYMENT.md](DOCKER_DEPLOYMENT.md), [TESTING_REPORT.md](TESTING_REPORT.md), [USER_MANUAL.md](USER_MANUAL.md), [DATASET_DOCUMENTATION.md](DATASET_DOCUMENTATION.md), and [MODEL_AND_DATASET_LICENSES.md](MODEL_AND_DATASET_LICENSES.md).
