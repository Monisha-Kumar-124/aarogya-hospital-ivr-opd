"""Real ASR Evaluation (synthetic TTS -> faster-whisper roundtrip WER/CER).
Transparently documented as synthetic TTS-to-ASR evaluation; NOT human speech fine-tuning.
"""

from __future__ import annotations

import asyncio
import base64
import json
from datetime import datetime
from pathlib import Path

from jiwer import cer, wer

from app.config import settings
from app.speech.asr import transcribe_bytes
from app.speech.tts import synthesize_speech


async def evaluate(per_lang: int = 3) -> dict:
    p = Path(settings.datasets_dir) / "speech_eval" / "speech_eval.jsonl"
    rows = [json.loads(line) for line in p.read_text(encoding="utf-8").splitlines() if line.strip()]

    selected = []
    for lang in ("en", "ta", "en-ta"):
        selected.extend([r for r in rows if r["language"] == lang][:per_lang])

    by_lang = {}
    samples = []
    all_wer, all_cer, all_lat = [], [], []

    for r in selected:
        lang = r["language"]
        ref = r["reference_text"]
        tts = await synthesize_speech(ref, lang)
        if not tts.get("available"):
            continue
        audio_bytes = base64.b64decode(tts["audioBase64"])
        ext = ".mp3" if "mpeg" in tts.get("mimeType", "") else ".wav"
        asr_res = await asyncio.to_thread(transcribe_bytes, audio_bytes, ext, lang)
        hyp = asr_res["text"] or ""

        w = round(wer(ref.lower(), hyp.lower()), 3) if hyp else 1.0
        c = round(cer(ref.lower(), hyp.lower()), 3) if hyp else 1.0
        all_wer.append(w)
        all_cer.append(c)
        all_lat.append(asr_res["latency_ms"])

        b = by_lang.setdefault(lang, {"wer": [], "cer": [], "lat": []})
        b["wer"].append(w)
        b["cer"].append(c)
        b["lat"].append(asr_res["latency_ms"])

        samples.append({
            "id": r["id"],
            "language": lang,
            "reference": ref,
            "hypothesis": hyp,
            "wer": w,
            "cer": c,
            "latencyMs": asr_res["latency_ms"],
        })

    summary_lang = {
        l: {
            "samples": len(v["wer"]),
            "avgWer": round(sum(v["wer"]) / len(v["wer"]), 3),
            "avgCer": round(sum(v["cer"]) / len(v["cer"]), 3),
            "avgLatencyMs": round(sum(v["lat"]) / len(v["lat"]), 1),
        } for l, v in by_lang.items()
    }

    report = {
        "timestamp": datetime.utcnow().isoformat() + "Z",
        "model": f"faster-whisper ({settings.whisper_model}, {settings.whisper_compute_type}, CPU threads={settings.whisper_cpu_threads})",
        "methodology": "Synthetic TTS-to-ASR roundtrip using Dataset 6 transcripts (no real human audio fine-tuning claimed).",
        "evaluatedSamples": len(samples),
        "avgWer": round(sum(all_wer) / len(all_wer), 3) if all_wer else None,
        "avgCer": round(sum(all_cer) / len(all_cer), 3) if all_cer else None,
        "avgLatencyMs": round(sum(all_lat) / len(all_lat), 1) if all_lat else None,
        "byLanguage": summary_lang,
        "samples": samples,
    }
    out_dir = Path(settings.eval_results_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "asr_eval_results.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    return report


if __name__ == "__main__":
    print(json.dumps(asyncio.run(evaluate(per_lang=3)), indent=2, ensure_ascii=False))
