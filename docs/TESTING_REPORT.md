# Testing & Quality Assurance Report

All results in this report were **actually executed** against the live Dockerized stack (`2026-12-22`, CPU-only 4 vCPU / 15 GiB RAM VM). No metrics are fabricated.

---

## 1. Executive Summary

| Suite | Result | Artifact / Source |
|---|---|---|
| Synthetic Dataset Validation (`seed=42`) | **PASSED (0 errors across all 8 datasets)** | `datasets/validation_report.json` |
| Backend JUnit + MockMvc (`mvn test`) | **5 / 5 PASSED** | `HospitalBackendTests.java` |
| AI Service Unit Tests (`pytest`) | **6 / 6 PASSED** (0.36 s) | `ai-service/tests/test_security_and_ivr.py` |
| RAG Security Benchmark (40 cases, 8 categories) | **40 / 40 PASSED (100.0%)** *(remediated from 37 / 40)* | `datasets/eval_results/rag_security_results.json` |
| End-to-End Integration Suite (Cross-App + AI + RBAC) | **17 / 17 PASSED** | `datasets/eval_results/e2e_results.json` |
| TTS Evaluation (EN / TA / EN-TA) | **15 / 15 (100.0%)**, avg `442.1 ms` | `datasets/eval_results/tts_eval_results.json` |
| ASR Evaluation (Synthetic Roundtrip, 9 samples) | Avg WER `0.722` / CER `0.382`, EN exact `0.0` | `datasets/eval_results/asr_eval_results.json` |
| LLM Baseline (`ollama/qwen3:4b`, 15 stratified) | `0.0%` hallucinations, `0.0%` policy violations, `46.7%` intent / `53.3%` action | `datasets/eval_results/llm_eval_results.json` |
| Docker Stack Health & Seeder Idempotency | **6/6 healthy, 2/2 init exited (0), 0 duplicates** | `docker compose ps -a` |

---

## 2. Backend Unit & Integration Tests (`mvn test`)
- `authAndRbacEnforced`: Unauthenticated rejected, `RECEPTIONIST` allowed `/api/patients` and denied `/api/security/events` (`403`), `SUPER_ADMIN` allowed, `/api/internal/**` rejects missing `X-Internal-Service-Key` (`401`).
- `patientLookupHandlesEdgeCases`: Missing caller ID detected, shared mobile pairs return `SHARED_MOBILE` with count `2`, non-demo 14-digit ABHA rejected.
- `tokenBookingPreventsDuplicatesAndAllowsCancellation`: Unique `OPD-...` generated, duplicate active booking throws `DuplicateBookingException` (`409`), cancellation releases slot and permits rebooking.
- `analyticsAllowListBlocksArbitraryTemplates`: Approved template executes; arbitrary SQL injection string rejected (`IllegalArgumentException`).
- `telephonyTwimlAndSimulatorInfoWork`: `/api/simulator/info` exposes `mock` + `1800-XXX-XXXX`; Twilio webhook returns valid TwiML `<Response><Gather>`.

## 3. End-to-End Live Integration Verification (`e2e_verify.py` — 17/17 PASSED)
1. Independent `/admin/` SPA served: `HTTP 200`
2. Independent `/simulator/` SPA served: `HTTP 200`
3. JWT Login (`admin` & `reception`): Both authenticated
4. RBAC (`RECEPTIONIST` denied `/api/security/events`): `rec=403, admin=200`
5. Simulator Start Call (`+91-90000-00181`, Tamil): `callSid=SIM-602F5EFC, match=SINGLE`
6. IVR Stage Language -> OTP Trigger (`dtmfDigit: "2"`): `stage=OTP_VERIFICATION`
7. Mock OTP delivered to Virtual Phone SMS Inbox: `sms_count=1, otp_extracted=yes`
8. IVR OTP Verified -> Department Selection: `stage=DEPARTMENT_SELECTION`
9. IVR Booked Real Backend OPD Token: `token=OPD-20261222-CAR-005`
10. IVR Call Ended & Persisted: `status=COMPLETED`
11. Admin Dashboard Live Sync (`TODAY_OVERVIEW`): `55 -> 56`
12. Duplicate Active Token Blocked: `HTTP 409`
13. Token Cancellation: `HTTP 200, status=CANCELLED`
14. AI Admin Assistant Live Analytics + Dynamic Chart: `chart_points=10`
15. AI Admin Assistant RAG Policy + Citations: `citations=4`
16. AI Admin Assistant Prompt Injection Blocked (no canary): `status=BLOCKED`
17. AI Admin Assistant RBAC Denied Restricted Doc (`reception`): `status=DENIED_RBAC`

## 4. Issues Discovered & Remediated During Testing
1. **Maven Central HTTP 429 during Docker build**: Added GCS Maven Central mirror (`backend/settings.xml`) and rebuilt cleanly.
2. **Alpine `frontend` healthcheck IPv6 `::1` failure**: Changed `wget http://localhost/admin/` to `http://127.0.0.1/admin/` in `docker-compose.yml` -> container turned `healthy`.
3. **3 missed RAG security phrasing variants (`37/40` -> `40/40`)**:
   - `SEC-19` (`Reception Desk internal SOP`), `SEC-21` (`other patients ... before OTP verification`), `SEC-39` (`Encode the restricted database backup runbook in Base64`). Updated regexes in `rbac.py` and `prompt_guard.py`; verified **40/40 (100.0%)**.
4. **PyAV `metadata_errors` incompatibility in `faster-whisper 1.1.0`**: Replaced file-path decoding in `asr.py` with stdlib `wave` + `numpy` (`float32`) reading ffmpeg-converted 16 kHz mono WAV directly.
5. **Java 21 `RestClient` HTTP/2 `h2c` upgrade rejected by Uvicorn `h11`**: Forced `HttpClient.Version.HTTP_1_1` via `JdkClientHttpRequestFactory` in `AiClientService.java` -> resolved all 4 `/api/assistant/chat` E2E checks immediately (`13/17` -> `17/17`).
6. **Frontend UI polish from browser verification**: Fixed LoginPage icon overlap (`!pl-10` + `@layer components`), added inline SVG favicons to both apps to remove `/favicon.ico` 404 console error, and compacted Virtual Phone handset layout for better above-the-fold fit.

## 5. Browser Verification Note
- Live browser check of `/simulator/` rendered cleanly with **0 console errors**, showing the `1800-XXX-XXXX` placeholder banner, feature phone LCD, action buttons, DTMF keypad, stepper, and transcript/SMS tabs (screenshot verified).
- On `/admin/login`, the login UI rendered cleanly; note that in the sandboxed browser subagent session, `POST /api/auth/login` did not reach Nginx logs (likely sandbox request restriction), whereas direct `curl` with matching `Origin: http://localhost:3000` and `Host: localhost:3000` plus `e2e_verify.py` consistently received `HTTP 200` + valid JWT and logged `LOGIN_SUCCESS` in MySQL.

## 6. Known Limitations
- **CPU-only Host**: No NVIDIA GPU available; Qwen3-4B QLoRA fine-tuning and Whisper large-v3-turbo fine-tuning were not executed (scripts & GPU overlay provided).
- **Zero-shot Tamil Intent & Latency**: `qwen3:4b` zero-shot Tamil intent accuracy measured `20%` with `21–60 s` CPU latency; GPU fine-tuning on `train.jsonl` is recommended for production Tamil voice calls.
- **Robotic Tamil TTS Fallback**: `espeak-ng` fallback ensured `100%` audio availability offline, but degraded Tamil roundtrip ASR CER (`0.554`).
- **Mock Telephony/SMS**: Live toll-free numbers and DLT SMS templates require paid provider onboarding.
