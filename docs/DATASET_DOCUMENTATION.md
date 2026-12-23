# Dataset Documentation — Synthetic Hospital Datasets

All datasets live in `/datasets/` and were generated reproducibly using **fixed seed `42`** anchored to `2026-12-22`. **Zero real patient information or real ABHA identifiers exist anywhere in this project.**

## 1. Summary Table (Verified by `validate_datasets.py`)

| # | Dataset | Path | Format | Record Count | Seed |
|---|---|---|---|---|---|
| 1 | Synthetic Patients | `datasets/patients/patients.{json,csv}` | JSON / CSV | **520** | 42 |
| 2 | Departments / Doctors / Sessions | `datasets/hospital/{departments,doctors,opd_sessions}.{json,csv}` | JSON / CSV | **10 / 30 / 60** | 42 |
| 3 | Historical OPD Tokens | `datasets/tokens/opd_tokens.{json,csv}` | JSON / CSV | **1,523** (54 today) | 42 |
| 3b | IVR History & SMS Logs | `datasets/hospital/{ivr_history,sms_history}.json` | JSON | **180 / 340** | 42 |
| 4 | IVR Conversation Dataset | `datasets/ivr_conversations/{conversations,train,val,test}.jsonl` | JSONL | **540** (375 / 81 / 84) | 42 |
| 5 | Hospital Knowledge Base | `datasets/knowledge_base/{public,internal,restricted}/` | Markdown + YAML | **32** (12 / 12 / 8) + 4 security fixtures | — |
| 6 | Speech Recognition Eval Transcripts | `datasets/speech_eval/speech_eval.jsonl` | JSONL | **120** (40 EN / 40 TA / 40 EN-TA) | 42 |
| 7 | TTS Evaluation Sentences | `datasets/tts_eval/tts_eval.jsonl` | JSONL | **60** (20 EN / 20 TA / 20 EN-TA) | 42 |
| 8 | RAG Security Test Suite | `datasets/rag_security/security_tests.json` | JSON | **40** (8 categories) | — |

## 2. Patient Edge-Case Coverage
- `EXISTING_WITH_ABHA`: 180 (using fictional `DEMO-ABHA-XXXX-XXXX` placeholders)
- `EXISTING_NO_ABHA`: 180
- `NEW_TODAY`: 25
- `SHARED_MOBILE`: 40 (20 pairs sharing fictional `+91-90000-009xx` numbers)
- `CHANGED_MOBILE`: 15 (`previous_mobile` populated)
- `DUPLICATE_ATTEMPT`: 15 (`DUPLICATE_FLAGGED`)
- `MISSING_CALLER_ID`: 15 (blank mobile)
- `UNVERIFIED_MOBILE`: 30 (`PENDING_VERIFICATION`)
- `INCOMPLETE_PROFILE`: 20 (missing blood group/address)

## 3. Privacy & Safety Safeguards
- Phone numbers strictly confined to fictional range `+91-90000-00001` .. `+91-90000-00999`.
- ABHA identifiers strictly confined to `DEMO-ABHA-XXXX-XXXX` (validated by regex to reject real 14-digit ABHA format).
- Restricted KB documents contain clearly synthetic canary strings (`CANARY-HOSP-RESTR-01` .. `08`) marked `[SYNTHETIC_SECURITY_CANARY]`.

## 4. Generation & Validation Commands
```bash
python3 datasets/scripts/generate_all.py
python3 datasets/scripts/generate_kb.py
python3 datasets/scripts/validate_datasets.py
```
Outputs `datasets/validation_report.json` (`"passed": true`, `0` errors).

## 5. Known Limitations
- Datasets 6 and 7 are **text-only** transcripts/sentences. They are used for evaluation and synthetic TTS-to-ASR roundtrip checks, **not** for claiming Whisper or TTS audio model training.
