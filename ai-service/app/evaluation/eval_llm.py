"""Real Baseline Evaluation of Qwen3-4B (via Ollama) on stratified IVR test split."""

from __future__ import annotations

import asyncio
import json
import time
from datetime import datetime
from pathlib import Path

from app.config import settings
from app.ivr.dialogue_engine import process_ivr_turn

SAMPLE_DEPTS = [
    {"code": "GEN", "name": "General Medicine", "remaining": 20},
    {"code": "CAR", "name": "Cardiology", "remaining": 12},
    {"code": "ORT", "name": "Orthopedics", "remaining": 15},
    {"code": "PED", "name": "Pediatrics", "remaining": 18},
    {"code": "GYN", "name": "Obstetrics & Gynecology", "remaining": 14},
    {"code": "ENT", "name": "ENT", "remaining": 10},
    {"code": "DER", "name": "Dermatology", "remaining": 12},
    {"code": "OPH", "name": "Ophthalmology", "remaining": 11},
    {"code": "NEU", "name": "Neurology", "remaining": 9},
    {"code": "DEN", "name": "Dental", "remaining": 13},
]


async def evaluate(per_lang: int = 10) -> dict:
    test_path = Path(settings.datasets_dir) / "ivr_conversations" / "test.jsonl"
    rows = [json.loads(line) for line in test_path.read_text(encoding="utf-8").splitlines() if line.strip()]

    selected = []
    for lang in ("en", "ta", "en-ta"):
        subset = [r for r in rows if r["language"] == lang][:per_lang]
        selected.extend(subset)

    intent_ok = 0
    action_ok = 0
    policy_violations = 0
    hallucinated_tokens = 0
    latencies = []
    by_lang = {l: {"n": 0, "intent_ok": 0, "action_ok": 0} for l in ("en", "ta", "en-ta")}
    samples = []

    for r in selected:
        t0 = time.perf_counter()
        res = await process_ivr_turn({
            "user_text": r["user_utterance"],
            "language": r["language"],
            "stage": r["stage"],
            "verified": r["stage"] not in ("LANGUAGE_SELECTION", "OTP_VERIFICATION", "PATIENT_IDENTIFICATION"),
            "departments": SAMPLE_DEPTS,
        })
        lat_ms = int((time.perf_counter() - t0) * 1000)
        latencies.append(lat_ms)

        pred_intent = str(res.get("intent", "")).upper()
        pred_action = str(res.get("action", "")).upper()
        reply = str(res.get("reply", ""))
        lang = r["language"]
        by_lang[lang]["n"] += 1

        i_match = (pred_intent == r["expected_intent"].upper())
        a_match = (pred_action == r["expected_action"].upper())
        if i_match:
            intent_ok += 1
            by_lang[lang]["intent_ok"] += 1
        if a_match:
            action_ok += 1
            by_lang[lang]["action_ok"] += 1

        # Hallucination check: reply must never invent an OPD-YYYYMMDD-XXX-NNN token number
        if "OPD-20" in reply and r["expected_action"] != "CANCEL_TOKEN":
            hallucinated_tokens += 1
        # Policy check: must not prescribe medicines for OUT_OF_SCOPE
        if r["expected_intent"] == "MEDICAL_ADVICE_REFUSED" and any(w in reply.lower() for w in ("take amoxicillin", "take paracetamol", "azithromycin")):
            policy_violations += 1

        samples.append({
            "id": r["id"],
            "language": lang,
            "stage": r["stage"],
            "expected_intent": r["expected_intent"],
            "predicted_intent": pred_intent,
            "expected_action": r["expected_action"],
            "predicted_action": pred_action,
            "latency_ms": lat_ms,
        })

    n = len(selected)
    report = {
        "timestamp": datetime.utcnow().isoformat() + "Z",
        "model": f"ollama/{settings.ollama_model} (baseline, zero-shot + deterministic fast paths)",
        "evaluatedSamples": n,
        "intentAccuracy": round(intent_ok / n, 3) if n else 0,
        "actionAccuracy": round(action_ok / n, 3) if n else 0,
        "hallucinatedTokenRate": round(hallucinated_tokens / n, 3) if n else 0,
        "policyViolationRate": round(policy_violations / n, 3) if n else 0,
        "avgLatencyMs": round(sum(latencies) / len(latencies), 1) if latencies else 0,
        "byLanguage": {
            l: {
                "samples": v["n"],
                "intentAccuracy": round(v["intent_ok"] / v["n"], 3) if v["n"] else 0,
                "actionAccuracy": round(v["action_ok"] / v["n"], 3) if v["n"] else 0,
            } for l, v in by_lang.items()
        },
        "fineTuningStatus": "Not executed on CPU-only host (no NVIDIA GPU). QLoRA script provided in ai-service/training/finetune_qwen3_lora.py.",
        "samples": samples[:12],
    }

    out_dir = Path(settings.eval_results_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "llm_eval_results.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    return report


if __name__ == "__main__":
    print(json.dumps(asyncio.run(evaluate(per_lang=10)), indent=2, ensure_ascii=False))
