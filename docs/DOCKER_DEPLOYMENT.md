# Docker Deployment Guide

## 1. Prerequisites
- Docker Engine 24+ and Docker Compose v2+
- **Minimum CPU Host**: 4 vCPUs, 12 GB RAM (16 GB recommended for smooth `qwen3:4b` + `multilingual-e5-base` + `faster-whisper-small` alongside MySQL & Spring Boot), 20 GB free disk.
- **Optional GPU Host**: NVIDIA GPU (>= 12 GB VRAM) + `nvidia-container-toolkit` for `docker-compose.gpu.yml` (enables `faster-whisper-large-v3-turbo` FP16 & fast Qwen3-4B inference).

## 2. Environment Setup
```bash
cp .env.example .env
# Review and replace dev-only passwords/secrets before any production deployment.
```

## 3. Clean Build & Startup (Fully Automated Model & DB Initialization)
```bash
docker compose build
docker compose up -d
```
With GPU acceleration:
```bash
docker compose -f docker-compose.yml -f docker-compose.gpu.yml up -d
```

What happens automatically on first startup:
1. `mysql` initializes `hospital_ivr` DB with UTF-8 (`utf8mb4`).
2. `chromadb` starts persistent vector database (`0.5.23`).
3. `ollama` starts and `ollama-init` **automatically pulls `qwen3:4b`** (~2.5 GB) into persistent volume `ollama_models`.
4. `backend` runs Flyway `V1__init_schema.sql` and seeds 4 demo RBAC staff accounts via `BCryptPasswordEncoder`.
5. `db-seeder` idempotently seeds 520 patients, 10 departments, 30 doctors, 60 OPD sessions, 1,523 tokens, 180 IVR sessions, and 340 SMS logs.
6. `ai-service` auto-ingests all 32 operational KB docs + 4 adversarial test docs into ChromaDB using `intfloat/multilingual-e5-base`.
7. `frontend` (ONE combined Nginx image) serves both `/admin/` and `/simulator/` on port `3000`.

## 4. Service Ports & URLs

| Service | Container | Port | Purpose |
|---|---|---|---|
| Combined Frontend | `hospital-frontend` | `3000` | Admin Dashboard (`/admin/`) & Virtual Phone (`/simulator/`) |
| Spring Boot Backend | `hospital-backend` | `8080` | REST API, Actuator Health, Telephony Webhooks |
| AI / RAG Service | `hospital-ai-service` | `8000` | FastAPI Health & internal AI endpoints |
| MySQL 8.0 | `hospital-mysql` | internal `3306` | Primary relational database |
| ChromaDB 0.5.23 | `hospital-chromadb` | internal `8000` | Vector store for hospital KB |
| Ollama | `hospital-ollama` | internal `11434` | Local Qwen3-4B LLM runtime |

## 5. Persistent Volumes
- `mysql_data` — MySQL tables & history
- `chroma_data` — ChromaDB vector collections
- `ollama_models` — Downloaded `qwen3:4b` weights
- `hf_cache` — `intfloat/multilingual-e5-base` weights
- `whisper_cache` — `faster-whisper` weights

## 6. Operational Commands
```bash
docker compose ps
docker compose logs -f
docker compose restart ai-service
docker compose down            # stop containers, preserve volumes
docker compose down -v         # full clean wipe including volumes
```

## 7. Real Telephony Setup (Optional)
Default mode is `TELEPHONY_PROVIDER=mock`. The displayed number `1800-XXX-XXXX` is a demo placeholder only. To connect a live Indian/global number:
1. Provision a virtual number with **Exotel**, **Airtel Business**, **Tata Tele**, or **Twilio**.
2. Complete India DLT registration for transactional SMS templates (OTP & token confirmation).
3. Expose `/api/webhooks/telephony/**` over HTTPS TLS 1.3 and enable provider HMAC signature verification.
4. Populate `TELEPHONY_PROVIDER` and provider credentials in `.env` and restart `backend`.

## 8. Troubleshooting
- **Ollama pull slow on first boot**: Watch progress with `docker compose logs -f ollama-init`.
- **ChromaDB empty**: Trigger re-index from `/admin/rag` (logged in as `admin`) or run `curl -X POST http://localhost:8000/ai/rag/ingest -H "X-Internal-Service-Key: $INTERNAL_SERVICE_KEY"`.
- **Reset demo data safely**:
  ```bash
  docker compose run --rm -e ALLOW_DEMO_RESET=true db-seeder python3 /datasets/scripts/seed_database.py --reset
  ```
