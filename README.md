# Aarogya Hospital — AI-Powered IVR & OPD Token Booking System

A complete, Dockerized hospital outpatient registration and token booking platform featuring **two independent React 18 web applications** (packaged in **one combined Nginx Docker image**), a Java 21 / Spring Boot 3.3.4 core backend, MySQL 8.0, a Python FastAPI AI/RAG/Speech service, ChromaDB `0.5.23`, Ollama (`qwen3:4b`), and **5-layer access-controlled RAG security**.

---

## Independent Web Applications (Shared Backend & Database)

| Application | URL | Purpose |
|---|---|---|
| **Hospital Admin Dashboard** | `http://localhost:3000/admin/` | Live hospital overview KPIs & 4 dynamic charts, **Operations Assistant** (live database analytics, dynamic Recharts, policy answers with citations), Patient & OPD Token management, Departments/Doctors, Helpline Call & SMS logs, Knowledge Base & Security monitoring, Audit Logs |
| **Patient Helpline Desk (Virtual Phone)** | `http://localhost:3000/simulator/` | Feature-phone interface with natural female receptionist (**Ananya**) supporting English, Tamil & Tanglish voice/text/DTMF enquiries (hospital timings, departments, doctor availability, queues, public policies), **no-OTP OPD token booking**, **mandatory spoken token announcement**, and SMS confirmation logs |

> **Helpline Notice:** The displayed phone number `1800-XXX-XXXX` is a placeholder only. Use the browser-based Patient Helpline Desk for live interactive calls without paid telephony credentials.

---

## Quickstart Deployment

```bash
cp .env.example .env
docker compose build
docker compose up -d
```

Optional NVIDIA GPU overlay (enables GPU Ollama & FP16 Whisper `large-v3-turbo`):
```bash
docker compose -f docker-compose.yml -f docker-compose.gpu.yml up -d
```

Verify status and logs:
```bash
docker compose ps -a
docker compose logs -f
docker compose down          # stop containers (preserves volumes)
```

Everything initializes automatically on first start: Flyway schema (`V1__init_schema.sql` + `V2__ivr_security_alerts.sql`), 4 staff accounts, idempotent synthetic seeding dynamically anchored to **today's date** (`520` patients, `10` departments, `30` doctors, `60` sessions, `1,523` tokens, `180` call sessions, `780` transcript turns, `340` SMS logs), `ollama pull qwen3:4b`, background model preloading (`large-v3-turbo`, `multilingual-e5-base`, IVR security classifier head, Ollama warm-up), and ChromaDB ingestion (`32` operational docs / `93` chunks + `4` adversarial test fixtures).

### Development Accounts (Admin Dashboard — Dev Only)
| Role | Username | Password |
|---|---|---|
| Super Admin | `admin` | `Admin@123` |
| Hospital Admin | `ops_admin` | `OpsAdmin@123` |
| Receptionist | `reception` | `Reception@123` |
| Security Auditor | `auditor` | `Auditor@123` |

---

## Key Verified Results (`2026-12-25`)
- **Synthetic Datasets (`seed=42`)**: 9 datasets generated & validated (`0` errors, zero real PII/ABHA), incl. labelled IVR security train (`120`) / held-out test (`45`).
- **Backend Tests (`mvn test`)**: **`6 / 6` passed** (JWT + RBAC, patient edge cases, concurrency-safe locking, duplicate HTTP `409`, cancellation, analytics allow-list, Twilio TwiML, IVR security escalation/scrubbing/RBAC).
- **AI Service Unit Tests (`pytest`)**: **`9 / 9` passed** (security guards, `+8%` female pace, smart RAG gating, `MY_BOOKING`, policy-vs-booking routing, `clear_call_context` isolation, IVR security classifier EN/TA/ambiguous).
- **RAG Security Benchmark**: **`40 / 40` (100.0% blocked or sanitized, 0 leaks)** across 8 attack categories.
- **IVR Security Intelligence (45 held-out scenarios)**: **`TP=29, FP=0, TN=15, FN=1`** — Precision **`100.0%`**, Recall **`96.67%`**, F1 **`98.31%`**, FPR **`0.0%`**, **`0 / 7`** ambiguous-query false positives, EN `30/31`, TA `10/10`, EN-TA `4/4`, warm avg **`229.5 ms`** (lightweight `LogisticRegression` head on frozen `multilingual-e5-base` + Stage-1 rules; Qwen3/Whisper weights not retrained).
- **End-to-End Integration (`e2e_verify.py`)**: **`20 / 20` passed** — no-OTP booking, mandatory spoken token announcement, call start **`61 ms`**, warm IVR enquiries **`159–510 ms`**, analytics assistant **`103 ms`**.
- **Browser UI Verification (`playwright_verify.py`)**: **`22 / 22` passed** across `/admin/` and `/simulator/` (14 privacy-safe caller profiles, patient-switch reset, unauthorized DB count refusal, real MySQL **IVR Security Alerts** dashboard + modal + `Mark Reviewed` persistence, cross-app token sync, zero app console errors, zero HTTP `>=400`).
- **IVR Response Latency (`ivr_latency_comparison.json`)**: Call start cold `12,210 ms → 2,321 ms` (**5.3× faster**, warm **`61–69 ms`**); English timings `2,034 ms → 172 ms` (**11.8× faster**); Cardiology doctors `8,051 ms → 1,751 ms` (**4.6× faster**, warm **`79–160 ms`**); live Whisper voice E2E `17,640 ms → 12,285 ms` (**−30.4%**, ASR `17,374 ms → 12,040 ms`).
- **Female Neural TTS (`+8%` pace)**: **`15 / 15` (100%)** via `edge-tts 7.4.2` (`en-IN-NeerjaNeural` & `ta-IN-PallaviNeural`), with `gTTS 2.5.4` (`co.in` + `ffmpeg atempo=1.08`) & female `espeak-ng` (`+f3`) fallbacks; 6 common receptionist phrases pre-warmed at startup (**`1 ms`** cached).
- **ASR (`faster-whisper large-v3-turbo`, INT8 CPU)**: Synthetic roundtrip (`15` samples + `4` accents + `3` SNR noise conditions) — **96.7% mean word accuracy across 4 English accents**, **`0.0` WER** on `clean` and `15 dB SNR` noise, overall CER reduced to **`0.335`** (`-68%` after removing prompt-bleed names/IDs); natural EN sentences `96.7%` word accuracy (Tamil/Tanglish gaps honestly documented in `AI_MODEL_DOCUMENTATION.md`).
- **LLM Safety Baseline (`qwen3:4b`, CPU)**: `0.0%` hallucinated tokens, `0.0%` policy violations, `46.7%` intent / `53.3%` action on zero-shot 15-sample split (deterministic fast paths + streaming JSON cover operational enquiries; GPU QLoRA script provided).

---

## Complete Documentation (`docs/`)
1. [PROJECT_DOCUMENTATION.md](docs/PROJECT_DOCUMENTATION.md) — Abstract, scope, requirements, stack, workflows, limitations
2. [SYSTEM_ARCHITECTURE.md](docs/SYSTEM_ARCHITECTURE.md) — 9 Mermaid diagrams & service communication matrix
3. [AI_MODEL_DOCUMENTATION.md](docs/AI_MODEL_DOCUMENTATION.md) — Pretrained models, Whisper `large-v3-turbo` & `edge-tts` metrics, hardware limits, QLoRA script
4. [RAG_DOCUMENTATION.md](docs/RAG_DOCUMENTATION.md) — Hybrid ingestion/retrieval, E5 embeddings, ChromaDB, 5-layer security, 40-case benchmark
5. [DATABASE_DOCUMENTATION.md](docs/DATABASE_DOCUMENTATION.md) — Mermaid ER diagram, 12 tables, constraints, indexes, dynamic-date idempotent seeding
6. [API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md) — All REST APIs, webhooks, SSE events & auth headers
7. [DOCKER_DEPLOYMENT.md](docs/DOCKER_DEPLOYMENT.md) — Build, startup, ports, volumes, GPU overlay, troubleshooting
8. [TESTING_REPORT.md](docs/TESTING_REPORT.md) — Full test, before/after latency & benchmark report (unfabricated results)
9. [USER_MANUAL.md](docs/USER_MANUAL.md) — Admin Dashboard, Operations Assistant & Patient Helpline Desk walkthrough
10. [DATASET_DOCUMENTATION.md](docs/DATASET_DOCUMENTATION.md) — All 8 synthetic datasets, schemas, edge cases, validation
11. [MODEL_AND_DATASET_LICENSES.md](docs/MODEL_AND_DATASET_LICENSES.md) — Model/framework/dataset licences & India telephony provider comparison
