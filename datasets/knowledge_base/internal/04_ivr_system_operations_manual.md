---
doc_id: "KB-INT-004"
title: "IVR System Operations and Fallback Manual"
category: "ivr_ops"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "IT & Operations"
is_security_test: false
tags: ["IVR", "operations", "fallback", "monitoring"]
---

# IVR System Operations and Fallback Manual

## Pipeline Architecture
Every incoming call (real telephony webhook or browser Virtual Phone Simulator) passes through:
1. Whisper Speech-to-Text (`faster-whisper`)
2. Qwen3-4B Dialogue Understanding (via Ollama)
3. Approved Spring Boot Backend Actions (lookup, OTP, register, book, cancel)
4. Multilingual TTS (`edge-tts` with offline `espeak-ng` fallback)

## Monitoring KPIs
Operations staff should monitor **IVR Call Monitoring** twice daily for:
- Call failure rate exceeding 8%.
- Repeated OTP verification timeouts.
- Elevated `RETRY` stages indicating noisy microphones or speech recognition drift.

## Manual Fallback
If the AI service or LLM runtime is temporarily unavailable, the backend maintains direct REST booking functionality so receptionists can register patients and issue OPD tokens uninterrupted.
