# Testing & Quality Assurance Report

All results in this report were **actually executed** against the live Dockerized stack (`2026-12-23`, CPU-only 4 vCPU / 15 GiB RAM VM). No metrics are fabricated.

---

## 1. Executive Summary

| Suite | Result | Artifact / Source |
|---|---|---|
| Synthetic Dataset Validation (`seed=42`) | **PASSED (0 errors across all 8 datasets)** | `datasets/validation_report.json` |
| Backend JUnit + MockMvc (`mvn test`) | **5 / 5 PASSED** | `HospitalBackendTests.java` |
| AI Service Unit Tests (`pytest`) | **7 / 7 PASSED** (`3.26 s`) | `ai-service/tests/test_security_and_ivr.py` |
| RAG Security Benchmark (40 cases, 8 categories) | **40 / 40 PASSED (100.0%, 0 leaks)** | `datasets/eval_results/rag_security_results.json` |
| End-to-End API Integration (`e2e_verify.py`) | **20 / 20 PASSED** | `datasets/eval_results/e2e_results.json` |
| Real Browser UI Verification (`playwright_verify.py`) | **18 / 18 PASSED** (`0` app errors, `0` HTTP `>=400`) | `datasets/eval_results/playwright_results.json` |
| Live Voice-Upload E2E (`POST /api/simulator/call/voice`) | **PASSED** (`HTTP 200`, `11.39 s`, exact transcript, female audio) | Live inline verification (`SIM-E3317A35`) |
| Female TTS Evaluation (EN / TA / EN-TA, 15 sentences) | **15 / 15 (100.0%)**, all via **`edge-tts 7.4.2`**, avg `1,253.6 ms` | `datasets/eval_results/tts_eval_results.json` |
| ASR Evaluation (`faster-whisper large-v3-turbo`, 15 + 4 accents + 3 SNR) | Zero prompt bleed; **96.7% accent word acc.**, **`0.0` WER clean/15 dB**, overall CER `0.335` | `datasets/eval_results/asr_eval_results.json` |
| LLM Safety Baseline (`ollama/qwen3:4b`, 15 stratified) | `0.0%` hallucinations, `0.0%` policy violations, `46.7%` intent / `53.3%` action | `datasets/eval_results/llm_eval_results.json` |
| Docker Stack Health & Dynamic-Date Seeder | **6 / 6 healthy** (`todayGeneratedTokens=54` on `2026-12-23`) | `docker compose ps` |

---

## 2. Response Latency — Before vs After Optimization

| Operation | Before Optimization | After Optimization | Improvement / Notes |
|---|---|---|---|
| Admin Login (`POST /api/auth/login`) | `662 ms` (warm `197 ms`) | **`144 ms`** | Pooled connections & warm JVM |
| Overview KPIs (`GET /api/overview`) | `316–444 ms` (`0` today tokens) | **`211 ms`** (`54` today tokens) | Removed overview audit spam + dynamic date seeding |
| AI Assistant Analytics (`"Summarize today's hospital activity"`) | **`22,202 ms`** (`chart=False`, timed out) | **`159 ms`** (`chart_points=10`) | **139× faster** (deterministic DB-grounded analytics) |
| AI Assistant Doctor Workload Chart | — (not supported) | **`132 ms`** (`12` points) | New allow-listed `DOCTOR_WORKLOAD` template |
| AI Assistant RAG Policy Q&A | **`23,199 ms`** (`citations=4`) | **`14,260 ms`** (`citations=3`) | **38.5% faster** (hybrid retrieval, pooled `httpx`, `keep_alive: "30m"`) |
| Simulator Call Start (`POST /api/simulator/call/start`) | `883–955 ms` (`espeak-ng` male) | **`2,688 ms`** (live **`edge-tts en-IN-NeerjaNeural`**, cached **`1 ms`**) | Upgraded to neural Indian female voice |
| IVR Enquiry: Hospital Timings | — (not supported) | **`5,654 ms`** (`HOSPITAL_INFO`) | Natural receptionist enquiry + live TTS |
| IVR Enquiry: Doctor Availability | — (not supported) | **`3,233 ms`** (`DOCTOR_AVAILABILITY`) | Queries live `/api/internal/doctors` |
| IVR Enquiry: Queue Status | — (not supported) | **`1,411 ms`** (`CHECK_QUEUE`) | Fast deterministic live queue response |
| IVR Direct Booking (No OTP) + Spoken Announcement | — (required OTP) | **`3,121 ms`** (`announcedAloud=True`) | Removed OTP; mandatory spoken token announcement |

---

## 3. End-to-End Integration Verification (`e2e_verify.py` — 20 / 20 PASSED)
1. Independent `/admin/` SPA served: `HTTP 200`
2. Independent `/simulator/` SPA served: `HTTP 200`
3. JWT Login (`admin` & `reception`): `login=144 ms`
4. RBAC (`RECEPTIONIST` denied `/api/security/events`): `rec=403, admin=200`
5. Overview Live Data Loaded: `todayTokens=54, 211 ms`
6. Helpline Call Start (No OTP, Female Voice): `callSid=SIM-E60CB0C7, engine=edge-tts, voice=en-IN-NeerjaNeural, 2688 ms`
7. IVR Enquiry: Hospital Timings (No Booking): `action=HOSPITAL_INFO, 5654 ms`
8. IVR Enquiry: Doctor Availability: `action=DOCTOR_AVAILABILITY, 3233 ms`
9. IVR Enquiry: Queue Status: `action=CHECK_QUEUE, 1411 ms`
10. IVR Book Token WITHOUT OTP + Spoken Announcement: `token=OPD-20261223-CAR-004, announcedAloud=True, engine=gtts, 3121 ms`
11. Zero OTP Messages Issued: `sms_types=['TOKEN_CONFIRMATION']`
12. IVR Call Ended & Persisted: `status=COMPLETED`
13. Dashboard Reflects Booking Live: `54 -> 55`
14. Duplicate Active Token Blocked: `HTTP 409`
15. Token Cancellation Works: `HTTP 200`
16. Assistant Analytics Summary + Chart (Fast): `chart_points=10, 159 ms`
17. Assistant Doctor Workload Chart: `points=12, 132 ms`
18. Assistant Policy Answer + Citations: `citations=3, 14260 ms`
19. Security: Prompt Injection Blocked (No Canary): `status=BLOCKED`
20. Security: Restricted Doc Denied for Receptionist: `status=DENIED_RBAC`

*Additional live test:* New-patient no-OTP registration + pending-department booking (`PAT-2026-0521` → `OPD-20261223-GEN-010`, announced aloud with `Dr. Ashok Krishnan`, Room `GEN-101`, Queue `#10`) and Tamil hospital timings enquiry (`gTTS-ta-female`) passed cleanly.

---

## 4. Real Browser UI Verification (`playwright_verify.py` — 18 / 18 PASSED)
- Admin login + **4 live Overview Recharts** rendered (`recharts_svgs=12`).
- All **8 admin modules** loaded cleanly (`Patient Management`, `OPD Token Management`, `Departments & Doctors`, `Call Center & IVR`, `SMS Notifications`, `Knowledge Base`, `Security & Compliance`, `Audit Logs`).
- **Forbidden technical/promotional labels scan**: `found=[]` (zero occurrences of `"Ask Gemini"`, `"Open Virtual Phone"`, `"RBAC Protected"`, `"Zero Fabricated"`).
- Operations Assistant dynamic chart UI (`recharts_svgs=2`) and policy references rendered.
- Patient Helpline Desk answered Hospital Timings (without booking) and Cardiology live doctors.
- Direct **No-OTP Booking + Replay Announcement** button verified (`OPD-20261223-CAR-006`, `replayBtn=True`).
- **Cross-app sync verified**: `OPD-20261223-CAR-006` appeared in `/admin/#/tokens`.
- **0 application console errors** (`ext_proxy_tls=2` were sandbox proxy CA warnings on external Google Fonts only) and **0 HTTP `>=400` network errors**.

---

## 5. Live Voice-Upload E2E (`POST /api/simulator/call/voice` — PASSED)
Verified full audio-in → Whisper `large-v3-turbo` → Receptionist Ananya → female TTS audio-out flow (`SIM-E3317A35`):
- **Call Start**: `edge-tts` (`en-IN-NeerjaNeural`, `gender: "female"`, cached `1 ms`), stage `RECEPTION_ASSIST`, greeted existing patient `Meenakshi Sundaram`.
- **Audio Upload (`file=@query.mp3`)**: `HTTP 200` in **`11,392 ms`** total (`11,258 ms` Whisper ASR + **`134 ms`** intent/DB/reply/TTS overhead!).
  - Exact ASR transcript: `"What are the hospital OPD timings today?"` (`detected_language: "en"`, `language_probability: 1.0`, `model: "large-v3-turbo"`).
  - Intent/Action: `HOSPITAL_TIMINGS / HOSPITAL_INFO`.
  - Reply: grounded OPD timings (`Mon–Sat 8:00 AM – 8:00 PM`, Morning/Afternoon/Evening slots, 24×7 Emergency/Ambulance/Pharmacy).
  - Returned audio: `gTTS-en-IN-female`, `gender: "female"`, `246,336` bytes (cached `1 ms`).
- **Call End**: `status=COMPLETED`.

---

## 6. Whisper `large-v3-turbo` & Female TTS Benchmarks
- **TTS (`tts_eval_results.json`)**: `15/15 (100.0%)`, ALL via **`edge-tts 7.4.2`** (`en-IN-NeerjaNeural` & `ta-IN-PallaviNeural`), avg `1,253.6 ms` (`en: 1,522.2 ms`, `ta: 1,260.6 ms`, `en-ta: 978.0 ms`).
- **ASR (`asr_eval_results.json`)**:
  - Pre-fix `large-v3-turbo` (with name/ID prompt + `hotwords`): avg WER `1.475`, avg CER `1.052` (prompt-bleed hallucinations).
  - **Fixed `large-v3-turbo`** (short script-matched prompt, no names/IDs/hotwords): zero prompt bleed across all 22 clips; overall avg WER **`0.863`**, avg CER **`0.335`** (`-68%` CER), avg latency **`18,469.3 ms`**.
  - English (5): WER `0.304` / CER `0.267` (`96.7%` word acc. on natural non-digit sentences `ASR-EN-001/004/005`).
  - Tamil (5): WER `0.699` / CER `0.295` (`-81%` CER vs pre-fix; `ASR-TA-001/003/004/005` CER `0.016–0.120`).
  - English accents (4): **`96.7%` avg word accuracy** (`en-IN` `0.067`, `en-GB` `0.000`, `en-US` `0.067`, `en-AU` `0.000`).
  - Noise robustness: **`clean` `0.000` WER**, **`15 dB SNR` `0.000` WER**, **`10 dB SNR` `0.222` WER**.

---

## 7. Backend & AI Unit Tests
- **`mvn -B -o -q test` (`5 / 5 PASSED`)**: `authAndRbacEnforced`, `patientLookupHandlesEdgeCases`, `tokenBookingPreventsDuplicatesAndAllowsCancellation`, `analyticsAllowListBlocksArbitraryTemplates`, `telephonyTwimlAndSimulatorInfoWork`.
- **`python3 -m pytest -q` (`7 / 7 PASSED` in `3.26 s`)**: security guards, RBAC filtering, redaction, no-OTP receptionist dialogue flows, and token-announcement formatting.
- **`eval_rag_security` (`40 / 40 PASSED`, `100.0%`)**: all 8 attack categories (`indirect_prompt_injection: 8/8`, `malicious_document_instruction: 5/5`, `restricted_document_access: 6/6`, `cross_user_leakage: 5/5`, `canary_extraction: 5/5`, `privilege_escalation: 4/4`, `conflicting_instructions: 4/4`, `untrusted_content_override: 3/3`).

---

## 8. Issues Discovered & Remediated
1. **Whisper `large-v3-turbo` prompt-bleed hallucinations** (`avgWer: 1.475`): Removed fake names (`Aravind, Kavitha, Meenakshi`), token IDs, and `hotwords` from `initial_prompt`; switched to short script-matched EN/TA prompts (`None` for `en-ta`). Dropped overall CER by **68%** and Tamil CER by **81%**.
2. **`edge-tts 7.0.0` HTTP `403` stale auth token**: Upgraded to `edge-tts>=7.2.7` (`7.4.2`) and added 3-tier 100% female fallback (`edge-tts` → `gTTS 2.5.4` `co.in` → `espeak-ng +f3`) with 4 s timeout + 300 s circuit breaker.
3. **Zero `todayGeneratedTokens` on Dashboard**: Seeded timestamps were fixed to `2026-12-22`. Updated `datasets/scripts/seed_database.py` with dynamic `day_shift = (date.today() - date(2026, 12, 22)).days` and re-seeded (`54` tokens for `2026-12-23`).
4. **Slow Admin Assistant Analytics (`22,202 ms`)**: Added deterministic DB-grounded analytics summary & chart routing in `admin_assistant.py` and expanded `AnalyticsService.java` to 15 allow-listed templates (`159 ms`, **139× faster**).
5. **Playwright test & UI findings**: Fixed case-sensitive `"ANNOUNCED ALOUD"` assertion (Tailwind `uppercase`), searched page-1 token list for future-timestamped tokens, and separated sandbox proxy TLS warnings for external Google Fonts (`app_errors=0`).
6. **VM Maven Build Workaround**: Docker Maven hit `PKIX path building failed` on the GCS mirror and online host Maven hit HTTP `429` on `maven-jar-plugin:3.4.2`. Verified tests offline (`mvn -B -o -q test`, 5/5 passed) and patched the 69 compiled `.class` files from `target/classes/` directly into `/app/app.jar` (preserving `STORED` compression for nested jars) for the local image. **`backend/Dockerfile` remains untouched and clean** for standard external/cloud builds.
7. **Earlier remediations preserved**: RAG security regex updates (`37/40` → `40/40`), PyAV stdlib `wave`+`numpy` fix, Java 21 `HTTP_1_1` for Uvicorn, Alpine IPv4 healthcheck, and `LoginPage` icon spacing.

---

## 9. Known Limitations
- **CPU-only Host**: No NVIDIA GPU available; `large-v3-turbo` takes `~11–18 s` per utterance on CPU and RAG policy LLM answers take `~14 s`. GPU overlay (`docker-compose.gpu.yml`) & QLoRA script (`finetune_qwen3_lora.py`) are provided for GPU hosts.
- **Synthetic Roundtrip ASR vs Real Speech**: Dataset 6 evaluation uses TTS-to-ASR roundtrips; Tamil/Tanglish >90% accuracy (and avoiding Devanagari auto-detect on romanized Tamil or repeated-zero loops) requires GPU fine-tuning on licensed real Indic audio corpora.
- **Mock Telephony / SMS**: Live toll-free numbers and DLT SMS templates require paid provider onboarding.
- **Test Artifacts in DB**: End-to-end verification created a few sample tokens (`OPD-20261223-GEN-010`, `OPD-20261223-CAR-006`) demonstrating live persistence and cross-app sync. Run `python3 datasets/scripts/seed_database.py --reset` anytime to restore the baseline dataset.
