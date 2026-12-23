"""ASR Evaluation for faster-whisper Large-v3-Turbo (INT8 CPU).

Evaluates:
1. Language-wise WER / CER / latency on Dataset 6 transcripts (EN, TA, EN-TA)
2. Multiple English accents (India co.in, UK co.uk, US com, Australia com.au)
3. Synthetic background noise robustness (clean, 15 dB SNR, 10 dB SNR)

Transparently documented as synthetic TTS-to-ASR evaluation; NOT human-speech fine-tuning.
"""

from __future__ import annotations

import asyncio
import base64
import io
import json
import subprocess
import tempfile
import wave
from datetime import datetime
from pathlib import Path

import numpy as np
from jiwer import cer, wer

from app.config import settings
from app.speech.asr import transcribe_bytes
from app.speech.tts import synthesize_speech


def _synth_accent(text: str, tld: str = "co.in") -> bytes:
    from gtts import gTTS

    buf = io.BytesIO()
    gTTS(text=text, lang="en", tld=tld, slow=False).write_to_fp(buf)
    return buf.getvalue()


def _add_noise_wav(audio_bytes: bytes, ext: str, snr_db: float, seed: int = 42) -> bytes:
    """Converts audio bytes to 16kHz mono WAV and mixes white Gaussian noise at target SNR."""
    with tempfile.TemporaryDirectory() as td:
        in_p = Path(td) / f"in{ext}"
        wav_p = Path(td) / "clean.wav"
        noisy_p = Path(td) / "noisy.wav"
        in_p.write_bytes(audio_bytes)
        subprocess.run(
            ["ffmpeg", "-y", "-i", str(in_p), "-ar", "16000", "-ac", "1", "-f", "wav", str(wav_p)],
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True, timeout=20,
        )
        with wave.open(str(wav_p), "rb") as wf:
            pcm = np.frombuffer(wf.readframes(wf.getnframes()), dtype=np.int16).astype(np.float32)
        rng = np.random.default_rng(seed)
        sig_power = float(np.mean(pcm ** 2)) + 1e-6
        noise_power = sig_power / (10.0 ** (snr_db / 10.0))
        noise = rng.normal(0.0, np.sqrt(noise_power), size=pcm.shape).astype(np.float32)
        noisy = np.clip(pcm + noise, -32768, 32767).astype(np.int16)
        with wave.open(str(noisy_p), "wb") as wf:
            wf.setnchannels(1)
            wf.setsampwidth(2)
            wf.setframerate(16000)
            wf.writeframes(noisy.tobytes())
        return noisy_p.read_bytes()


def _norm(s: str) -> str:
    import re
    s = (s or "").lower()
    s = re.sub(r"[^\w\s\u0B80-\u0BFF]", " ", s)
    return re.sub(r"\s+", " ", s).strip()


async def evaluate(per_lang: int = 5) -> dict:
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

        rn, hn = _norm(ref), _norm(hyp)
        w = round(wer(rn, hn), 3) if hn else 1.0
        c = round(cer(rn, hn), 3) if hn else 1.0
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
            "ttsEngine": tts.get("engine"),
            "reference": ref,
            "hypothesis": hyp,
            "wer": w,
            "cer": c,
            "latencyMs": asr_res["latency_ms"],
        })

    # Accent robustness test (India, UK, US, Australia)
    accent_phrase = "I would like to book an OPD token for Cardiology tomorrow morning with Dr. Kavitha."
    accent_results = []
    for label, tld in [("en-IN", "co.in"), ("en-GB", "co.uk"), ("en-US", "com"), ("en-AU", "com.au")]:
        try:
            ab = await asyncio.to_thread(_synth_accent, accent_phrase, tld)
            ar = await asyncio.to_thread(transcribe_bytes, ab, ".mp3", "en")
            w = round(wer(_norm(accent_phrase), _norm(ar["text"])), 3) if ar["text"] else 1.0
            c = round(cer(_norm(accent_phrase), _norm(ar["text"])), 3) if ar["text"] else 1.0
            accent_results.append({"accent": label, "wer": w, "cer": c, "latencyMs": ar["latency_ms"], "hypothesis": ar["text"]})
        except Exception as exc:
            accent_results.append({"accent": label, "error": str(exc)})

    # Background noise robustness test (15 dB & 10 dB SNR)
    noise_phrase = "Please check the queue waiting time for Orthopedics department."
    noise_results = []
    try:
        clean_mp3 = await asyncio.to_thread(_synth_accent, noise_phrase, "co.in")
        clean_res = await asyncio.to_thread(transcribe_bytes, clean_mp3, ".mp3", "en")
        noise_results.append({
            "condition": "clean",
            "wer": round(wer(_norm(noise_phrase), _norm(clean_res["text"])), 3) if clean_res["text"] else 1.0,
            "latencyMs": clean_res["latency_ms"],
            "hypothesis": clean_res["text"],
        })
        for snr in (15.0, 10.0):
            noisy_wav = await asyncio.to_thread(_add_noise_wav, clean_mp3, ".mp3", snr)
            n_res = await asyncio.to_thread(transcribe_bytes, noisy_wav, ".wav", "en")
            noise_results.append({
                "condition": f"{int(snr)}dB_SNR",
                "wer": round(wer(_norm(noise_phrase), _norm(n_res["text"])), 3) if n_res["text"] else 1.0,
                "latencyMs": n_res["latency_ms"],
                "hypothesis": n_res["text"],
            })
    except Exception as exc:
        noise_results.append({"condition": "error", "error": str(exc)})

    summary_lang = {
        l: {
            "samples": len(v["wer"]),
            "avgWer": round(sum(v["wer"]) / len(v["wer"]), 3),
            "avgCer": round(sum(v["cer"]) / len(v["cer"]), 3),
            "wordAccuracyPct": round(max(0.0, 1.0 - (sum(v["wer"]) / len(v["wer"]))) * 100.0, 1),
            "avgLatencyMs": round(sum(v["lat"]) / len(v["lat"]), 1),
        } for l, v in by_lang.items()
    }

    report = {
        "timestamp": datetime.utcnow().isoformat() + "Z",
        "model": f"faster-whisper ({settings.whisper_model}, {settings.whisper_compute_type}, CPU threads={settings.whisper_cpu_threads})",
        "methodology": "Synthetic TTS-to-ASR roundtrip using Dataset 6 transcripts plus accent & SNR noise robustness tests (no real human-speech fine-tuning claimed).",
        "evaluatedSamples": len(samples),
        "avgWer": round(sum(all_wer) / len(all_wer), 3) if all_wer else None,
        "avgCer": round(sum(all_cer) / len(all_cer), 3) if all_cer else None,
        "avgLatencyMs": round(sum(all_lat) / len(all_lat), 1) if all_lat else None,
        "byLanguage": summary_lang,
        "accentRobustness": accent_results,
        "noiseRobustness": noise_results,
        "samples": samples,
    }
    out_dir = Path(settings.eval_results_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "asr_eval_results.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    return report


if __name__ == "__main__":
    import sys
    n = int(sys.argv[1]) if len(sys.argv) > 1 else 3
    print(json.dumps(asyncio.run(evaluate(per_lang=n)), indent=2, ensure_ascii=False))
