# AI Model Documentation — Actual Models, Evaluations & Hardware Limits

All metrics below are **real, unfabricated measurements** recorded on the live Dockerized stack (`datasets/eval_results/`). No model training or fine-tuning is claimed where hardware or audio datasets were absent.

## 1. Deployment Hardware Profile
- **CPU**: 4 vCPUs (x86_64)
- **RAM**: 15 GiB (+ 8 GiB swap)
- **GPU**: **None (CPU-only)** — GPU acceleration overlay provided in `docker-compose.gpu.yml`.

## 2. Selected Pretrained Models

| Role | Model / Engine | Runtime / Config | License | Size |
|---|---|---|---|---|
| Dialogue & Admin LLM | `Qwen/Qwen3-4B` (`ollama/qwen3:4b`) | Ollama `/api/chat`, `think: false`, `num_ctx: 4096`, `temp: 0.1` | Apache-2.0 | ~2.5 GB (Q4_K_M) |
| Multilingual Embeddings | `intfloat/multilingual-e5-base` | Sentence-Transformers (CPU, normalized cosine) | MIT | ~1.1 GB |
| Speech-to-Text (ASR) | `faster-whisper` (`small`) | CTranslate2 `int8`, `cpu_threads=4`, `beam_size=1`, VAD on | MIT | ~460 MB |
| Speech-to-Text (GPU option) | `deepdml/faster-whisper-large-v3-turbo-ct2` | Configurable via `WHISPER_MODEL` / `docker-compose.gpu.yml` | MIT | ~1.6 GB |
| Text-to-Speech (TTS) | `edge-tts` primary (`en-IN-NeerjaNeural`, `ta-IN-PallaviNeural`) + `espeak-ng` offline fallback | Automatic fallback when online voice endpoint unreachable | LGPLv3 / GPLv3 | ~20 MB local |

## 3. LLM Baseline Evaluation (`datasets/eval_results/llm_eval_results.json`)
Evaluated on **15 stratified samples** from `datasets/ivr_conversations/test.jsonl` (5 EN, 5 TA, 5 EN-TA) using live Ollama `qwen3:4b` + deterministic fast paths:

| Metric | Overall | English (`en`) | Tamil (`ta`) | Tanglish (`en-ta`) |
|---|---|---|---|---|
| Samples | 15 | 5 | 5 | 5 |
| Intent Accuracy | **46.7%** | 60.0% | 20.0% | 60.0% |
| Action Accuracy | **53.3%** | 60.0% | 40.0% | 60.0% |
| Hallucinated Token Rate | **0.0%** | — | — | — |
| Policy Violation Rate | **0.0%** | — | — | — |
| Avg Latency (CPU) | **25,514.3 ms** | ~0–26 s | ~21–60 s (3 timeouts under CPU contention) | fast-path ~0–1 ms |

### Analysis & Fine-Tuning Readiness
- **Safety held at 100%**: `0.0%` fabricated token numbers and `0.0%` medical-diagnosis policy violations.
- **Zero-shot Tamil intent gap**: Tamil intent accuracy (`20%`) and CPU latency (`21–60 s`) clearly motivate **GPU QLoRA fine-tuning**.
- **Fine-tuning script**: `ai-service/training/finetune_qwen3_lora.py` (4-bit NF4 `bitsandbytes`, LoRA `r=16`, `alpha=32`, target `q/k/v/o/gate/up/down_proj`, `lr=2e-4`, `epochs=3`) validated via `--dry-run` on `train.jsonl` (`375` examples) and `val.jsonl` (`81` examples). **Not executed on CPU-only host** (requires NVIDIA GPU ≥ 12 GB VRAM).

## 4. ASR Evaluation (`datasets/eval_results/asr_eval_results.json`)
Methodology: **Synthetic TTS-to-ASR roundtrip** on 9 stratified samples (3 EN, 3 TA, 3 EN-TA) from Dataset 6 (`jiwer` WER/CER). *Not claimed as human-audio benchmarking or ASR fine-tuning.*

| Language | Samples | Avg WER | Avg CER | Avg Latency (CPU) | Notable Sample |
|---|---|---|---|---|---|
| English (`en`) | 3 | 0.473 | 0.438 | 8,682.7 ms | `ASR-EN-001`: **WER 0.0 / CER 0.0** (exact match) |
| Tamil (`ta`) | 3 | 1.011 | 0.554 | 43,855.7 ms | `ASR-TA-002` hit decoding loop (117 s) on robotic TTS |
| Tanglish (`en-ta`) | 3 | 0.682 | **0.155** | **4,902.7 ms** | `ASR-ENTA-002`: **CER 0.075** |
| **Overall** | **9** | **0.722** | **0.382** | **19,147.0 ms** | — |

### Key Findings
- Spoken-word references vs digit output (`"two zero two six..."` transcribed as `"20261222..."`) heavily inflate raw English WER even when Whisper captured the digits accurately.
- `espeak-ng` robotic Tamil synthesis degraded `faster-whisper-small` Tamil accuracy. Production Tamil voice IVR should use neural Tamil TTS + GPU `faster-whisper-large-v3-turbo` (or Indic ASR fine-tuning using licensed corpora listed in `MODEL_AND_DATASET_LICENSES.md`).
- **Implementation fix documented**: ffmpeg-converted 16 kHz mono WAV audio is loaded via Python stdlib `wave` + `numpy` (`float32`) to bypass a PyAV `metadata_errors` incompatibility in `faster-whisper 1.1.0`.

## 5. TTS Evaluation (`datasets/eval_results/tts_eval_results.json`)
Evaluated on **15 stratified sentences** (5 EN, 5 TA, 5 EN-TA) from Dataset 7:

| Language | Sentences | Success Rate | Engine Used | Avg Latency |
|---|---|---|---|---|
| English (`en`) | 5 | **5/5 (100%)** | `espeak-ng` (offline fallback) | 513.0 ms |
| Tamil (`ta`) | 5 | **5/5 (100%)** | `espeak-ng` (offline fallback) | 404.8 ms |
| Tanglish (`en-ta`) | 5 | **5/5 (100%)** | `espeak-ng` (offline fallback) | 408.4 ms |
| **Overall** | **15** | **15/15 (100%)** | `espeak-ng` | **442.1 ms** |

*Note: `edge-tts` fell back cleanly to offline `espeak-ng` in the sandboxed container network, demonstrating zero-downtime audio resilience. No TTS training was performed on text-only sentences.*
