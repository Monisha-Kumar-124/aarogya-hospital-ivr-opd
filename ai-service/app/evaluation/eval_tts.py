"""Real TTS Evaluation on Dataset 7 (EN, TA, EN-TA sentences)."""

from __future__ import annotations

import asyncio
import json
from datetime import datetime
from pathlib import Path

from app.config import settings
from app.speech.tts import synthesize_speech


async def evaluate(per_lang: int = 5) -> dict:
    tts_path = Path(settings.datasets_dir) / "tts_eval" / "tts_eval.jsonl"
    rows = [json.loads(line) for line in tts_path.read_text(encoding="utf-8").splitlines() if line.strip()]

    selected = []
    for lang in ("en", "ta", "en-ta"):
        selected.extend([r for r in rows if r["language"] == lang][:per_lang])

    ok = 0
    engines = {}
    latencies = []
    details = []
    by_lang = {l: {"n": 0, "ok": 0, "avg_ms": 0, "lat": []} for l in ("en", "ta", "en-ta")}

    for r in selected:
        res = await synthesize_speech(r["text"], r["language"])
        lang = r["language"]
        by_lang[lang]["n"] += 1
        if res.get("available"):
            ok += 1
            by_lang[lang]["ok"] += 1
            eng = res.get("engine", "unknown")
            engines[eng] = engines.get(eng, 0) + 1
            lat = res.get("latencyMs", 0)
            latencies.append(lat)
            by_lang[lang]["lat"].append(lat)
        details.append({
            "id": r["id"],
            "language": lang,
            "available": res.get("available", False),
            "engine": res.get("engine"),
            "latencyMs": res.get("latencyMs", 0),
            "bytes": res.get("bytesLength", 0),
        })

    for lang, v in by_lang.items():
        v["avg_ms"] = round(sum(v["lat"]) / len(v["lat"]), 1) if v["lat"] else 0
        del v["lat"]

    report = {
        "timestamp": datetime.utcnow().isoformat() + "Z",
        "evaluatedSentences": len(selected),
        "successCount": ok,
        "successRate": round(ok / len(selected), 3) if selected else 0,
        "enginesUsed": engines,
        "avgLatencyMs": round(sum(latencies) / len(latencies), 1) if latencies else 0,
        "byLanguage": by_lang,
        "note": "TTS models are pretrained (edge-tts / espeak-ng). No TTS training was performed on text-only sentences.",
        "samples": details,
    }
    out_dir = Path(settings.eval_results_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "tts_eval_results.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    return report


if __name__ == "__main__":
    print(json.dumps(asyncio.run(evaluate(per_lang=5)), indent=2))
