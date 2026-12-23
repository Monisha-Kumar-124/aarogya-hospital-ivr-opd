# Project Documentation — Aarogya AI-Powered Hospital IVR & OPD Token Booking System

## 1. Abstract
The **Aarogya AI-Powered Hospital IVR & OPD Token Booking System** is an end-to-end, Dockerized healthcare platform that integrates a multilingual AI-powered Interactive Voice Response (IVR) system, a realistic browser-based Virtual Phone Simulator, a modern Hospital Administration Dashboard, an Ask Gemini-style AI Admin Assistant with dynamic charts, a strictly allow-listed hospital analytics layer, and a 5-layer RBAC-protected Retrieval-Augmented Generation (RAG) engine. Built from scratch on a clean enterprise stack (React 18 + TypeScript + Tailwind CSS, Java 21 + Spring Boot 3.3.4 + Spring Security, MySQL 8.0, Python 3.12 FastAPI, ChromaDB 0.5.23, Ollama `qwen3:4b`, `intfloat/multilingual-e5-base`, `faster-whisper`, and `edge-tts`/`espeak-ng`), both frontend web applications run independently yet share a single Nginx Docker image, backend, and database.

## 2. Problem Statement
Outpatient departments (OPDs) in Indian hospitals face severe front-desk congestion, long telephone queues, language barriers (especially English, Tamil, and code-mixed Tamil-English speakers), duplicate registrations, shared family mobile numbers, and poor real-time visibility into queue capacity and call analytics. Meanwhile, naively connecting LLMs to hospital databases or internal documents exposes organizations to fabricated token numbers, SQL injection, prompt injection, cross-user data leakage, and unauthorized disclosure of restricted policies.

## 3. Objectives
1. Deliver **two independent web applications** (`/admin/` and `/simulator/`) packaged inside **one combined Nginx Docker image**.
2. Support **English, Tamil, and English-Tamil code-mixed (Tanglish)** IVR registration and OPD token booking with optional ABHA linkage.
3. Enforce **concurrency-safe, duplicate-protected OPD token generation** exclusively inside Spring Boot + MySQL.
4. Provide an **Ask Gemini-style AI Admin Assistant** combining live allow-listed analytics, dynamic Recharts visualizations, and cited RAG policy responses.
5. Implement **5-layer RAG security protections** validated against a controlled 40-case adversarial benchmark.
6. Generate **8 reproducible synthetic hospital datasets** (`seed=42`) with zero real PII or valid ABHA identifiers.
7. Automate **end-to-end Docker deployment** including database migrations, idempotent seeding, model downloads, and KB ingestion.

## 4. Proposed Solution & Scope
- **Shared Core Backend (`backend/`)**: Spring Boot 3.3.4 owns all MySQL transactions, JWT authentication, RBAC (`SUPER_ADMIN`, `HOSPITAL_ADMIN`, `RECEPTIONIST`, `SECURITY_AUDITOR`), mock SMS delivery, telephony provider adapters (`mock`, `twilio`, `exotel`), and real-time Server-Sent Events (SSE).
- **Isolated AI & RAG Service (`ai-service/`)**: FastAPI has **zero MySQL access** and communicates with Spring Boot solely via `X-Internal-Service-Key`.
- **Two Independent SPAs (`frontend/`)**:
  - `admin-dashboard` (`/admin/`): 10 operational modules (Overview, AI Assistant, Patients, OPD Tokens, Departments & Doctors, IVR Monitoring, SMS Monitoring, RAG Monitoring, Security Monitoring, Audit Logs).
  - `virtual-phone` (`/simulator/`): Feature-phone handset with LCD, DTMF keypad, Push-to-Talk microphone, TTS audio playback, 10-stage workflow stepper, live bilingual transcript, confirmed token ticket, and mock SMS inbox.

## 5. Functional Requirements
- Multilingual call initiation, language selection, and mid-call language switching (`en`, `ta`, `en-ta`).
- Patient lookup supporting single match, shared family mobile numbers, changed mobile numbers, new callers, and missing caller ID.
- 6-digit mock OTP verification delivered to the Virtual Phone SMS Inbox before disclosing any PII.
- New patient registration with **strictly optional** placeholder ABHA linkage (`DEMO-ABHA-XXXX-XXXX`).
- Live department capacity checks, pessimistic row locking, duplicate active booking prevention (HTTP `409`), and cancellation with SMS confirmation.
- Ask Gemini-style multi-turn conversational assistant separating **Measured Data** from **AI Operational Insights** with source citations and inline Bar/Line/Area/Pie/Donut charts.
- Live RAG security probing (`POST /api/security/probe`) and immutable audit logging.

## 6. Non-Functional Requirements
- **Security**: Stateless HMAC-SHA256 JWT, BCrypt password hashing, constant-time internal service key check, pre-retrieval ChromaDB RBAC, prompt-injection scanning, document taint stripping, canary/PII output redaction.
- **Reliability**: Idempotent Flyway migrations and database seeder, deterministic IVR fallback when LLM times out, offline `espeak-ng` TTS fallback.
- **Portability**: Single-command `docker compose up -d` with CPU-friendly defaults and optional `docker-compose.gpu.yml`.
- **Privacy**: Strictly synthetic dataset generation; mobile numbers masked for non-privileged roles; OTP digits masked in admin SMS logs.

## 7. Technology Stack
| Layer | Technology |
|---|---|
| Frontend (Dual App) | React 18, TypeScript, Vite 6, Tailwind CSS v3, Recharts, Lucide, Nginx 1.27 |
| Backend | Java 21, Spring Boot 3.3.4, Spring Security, JPA/Hibernate, Flyway, JJWT 0.12.6 |
| Database | MySQL 8.0 (`utf8mb4`) |
| AI / RAG Service | Python 3.12, FastAPI, ChromaDB 0.5.23, `sentence-transformers` |
| LLM Runtime | Ollama (`qwen3:4b`, `think: false`) |
| Embeddings | `intfloat/multilingual-e5-base` |
| Speech (ASR / TTS) | `faster-whisper` (`small` INT8 CPU / `large-v3-turbo` GPU), `edge-tts` + `espeak-ng` |
| Orchestration | Docker Engine & Docker Compose |

## 8. Limitations & Future Enhancements
- **No GPU on current VM**: QLoRA fine-tuning of Qwen3-4B and Whisper fine-tuning on licensed Indic audio corpora are prepared (`finetune_qwen3_lora.py`) for GPU deployment rather than run on CPU.
- **Telephony Mock Mode**: Real inbound calls require provisioning a commercial virtual number (Exotel, Airtel Business, Tata Tele, or Twilio) and completing India DLT SMS registration.
- **Code-Mixed ASR & Tamil TTS**: Production accuracy requires neural Tamil TTS and GPU-hosted `faster-whisper-large-v3-turbo` (or Indic-tuned ASR).
- **Future Enhancements**: Redis-backed distributed SSE pub/sub for horizontal scaling, real-time WebRTC audio streaming, additional Indian languages (Hindi, Telugu, Malayalam, Kannada), and ABDM sandbox integration with legal consent flows.

## 9. Related Documentation
See [SYSTEM_ARCHITECTURE.md](SYSTEM_ARCHITECTURE.md), [AI_MODEL_DOCUMENTATION.md](AI_MODEL_DOCUMENTATION.md), [RAG_DOCUMENTATION.md](RAG_DOCUMENTATION.md), [DATABASE_DOCUMENTATION.md](DATABASE_DOCUMENTATION.md), [API_DOCUMENTATION.md](API_DOCUMENTATION.md), [DOCKER_DEPLOYMENT.md](DOCKER_DEPLOYMENT.md), [TESTING_REPORT.md](TESTING_REPORT.md), [USER_MANUAL.md](USER_MANUAL.md), [DATASET_DOCUMENTATION.md](DATASET_DOCUMENTATION.md), and [MODEL_AND_DATASET_LICENSES.md](MODEL_AND_DATASET_LICENSES.md).
