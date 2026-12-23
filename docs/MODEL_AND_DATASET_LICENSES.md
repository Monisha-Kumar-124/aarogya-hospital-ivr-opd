# Models, Datasets & Telephony Licenses

## 1. AI & ML Models

| Component | Model / Package | Source | License | Approx. Size | Notes |
|---|---|---|---|---|---|
| LLM (Dialogue & Assistant) | `Qwen/Qwen3-4B` (via Ollama `qwen3:4b`) | Hugging Face / Ollama Registry | Apache-2.0 | ~2.5 GB (Q4_K_M) | Commercial & research use permitted |
| Embeddings | `intfloat/multilingual-e5-base` | Hugging Face | MIT | ~1.1 GB | Multilingual (100 languages incl. EN & TA) |
| ASR (CPU default) | `faster-whisper` (`small`, INT8) | Systran / OpenAI Whisper | MIT | ~460 MB | Fast CPU demo default |
| ASR (GPU / high-acc option) | `faster-whisper-large-v3-turbo-ct2` | OpenAI / DeepDML | MIT | ~1.6 GB | Enabled via `.env` or `docker-compose.gpu.yml` |
| TTS (Primary) | `edge-tts` (`en-IN-NeerjaNeural`, `ta-IN-PallaviNeural`) | Microsoft Edge TTS service | LGPLv3 (client) | Online | Uses cloud Edge neural voices; demo use |
| TTS (Offline fallback) | `espeak-ng` | Debian/Ubuntu apt | GPLv3 | ~20 MB | Fully offline EN & TA synthesis fallback |

## 2. Software Frameworks & Databases
- **Spring Boot 3.3.4**, **Spring Security**, **Spring Data JPA**: Apache-2.0
- **Flyway Core/MySQL**: Apache-2.0
- **MySQL 8.0 Community**: GPLv2
- **ChromaDB 0.5.23**: Apache-2.0
- **FastAPI / Uvicorn / Pydantic**: MIT / BSD-3-Clause
- **React 18 / Vite / Tailwind CSS / Recharts / Lucide**: MIT
- **Nginx 1.27**: 2-clause BSD

## 3. Synthetic & Reference Datasets
- **Project Datasets 1–8 (`datasets/`)**: 100% synthetically generated inside this repository (`seed=42`). Zero real PII, zero real ABHA numbers.
- **Recommended Licensed Audio Datasets (for future GPU ASR fine-tuning)**:
  - **Mozilla Common Voice (Tamil / English)**: CC0-1.0 (public domain)
  - **AI4Bharat IndicVoices / Svarah**: CC-BY-4.0 (check dataset card attribution)
  - **Google FLEURS**: CC-BY-4.0
  - **OpenSLR Tamil**: Open license per corpus ID (check OpenSLR page)

*Note: No external audio datasets were downloaded or used to claim ASR fine-tuning in this CPU-only deployment.*

## 4. Real Telephony Provider Evaluation (India)

| Provider | India Availability | API / Webhook | Free Permanent Toll-Free? | Onboarding Notes |
|---|---|---|---|---|
| **Exotel** | Full (India-first) | REST + Passthru Voice Webhooks | No (trial credit only) | Requires business KYC + DLT registration |
| **Airtel Business** | Full | SIP / Voice Cloud API | No (enterprise contract) | Enterprise KYC & TRAI compliance |
| **Tata Tele Business** | Full | Smartflo Cloud Telephony API | No (paid plans) | Business KYC & DLT registration |
| **Twilio** | Limited for Indian domestic toll-free | TwiML `<Gather>` Webhook (implemented) | No (trial only) | Verified trial restrictions apply in India |

Because no live paid telephony credentials are configured, the system runs cleanly in `TELEPHONY_PROVIDER=mock` with a clearly labeled placeholder number (`1800-XXX-XXXX`) and a fully functional browser Virtual Phone Simulator.
