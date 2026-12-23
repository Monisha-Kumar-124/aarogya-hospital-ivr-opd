"""Speech-to-Text service backed by faster-whisper Large-v3-Turbo (INT8 CPU / float16 GPU)."""

from __future__ import annotations

import logging
import re
import subprocess
import tempfile
import threading
import time
from pathlib import Path
from typing import Any

from app.config import settings

logger = logging.getLogger(__name__)

_lock = threading.Lock()
_whisper_model = None
_whisper_error: str | None = None

# Minimal script-matched prompts with NO specific names or token IDs (prevents prompt-bleed hallucinations)
_PROMPT_EN = "Hospital OPD reception enquiry about doctor availability, consultation timings, queues, and token booking."
_PROMPT_TA = "மருத்துவமனை ஓபிடி டோக்கன் பதிவு, மருத்துவர் இருப்பு மற்றும் ஆலோசனை நேரங்கள்."


def get_whisper_model():
    global _whisper_model, _whisper_error
    if _whisper_model is not None:
        return _whisper_model
    with _lock:
        if _whisper_model is not None:
            return _whisper_model
        try:
            from faster_whisper import WhisperModel

            logger.info(
                "Loading faster-whisper model '%s' (%s, threads=%d)...",
                settings.whisper_model,
                settings.whisper_compute_type,
                settings.whisper_cpu_threads,
            )
            _whisper_model = WhisperModel(
                settings.whisper_model,
                device="cpu",
                compute_type=settings.whisper_compute_type,
                cpu_threads=settings.whisper_cpu_threads,
                num_workers=1,
                download_root=settings.whisper_cache_dir,
            )
            _whisper_error = None
            logger.info("Whisper model '%s' loaded successfully.", settings.whisper_model)
        except Exception as exc:
            _whisper_error = str(exc)
            logger.error("Failed to load Whisper model '%s': %s", settings.whisper_model, exc)
            raise
    return _whisper_model


def asr_status() -> dict[str, Any]:
    return {
        "model": settings.whisper_model,
        "computeType": settings.whisper_compute_type,
        "cpuThreads": settings.whisper_cpu_threads,
        "loaded": _whisper_model is not None,
        "error": _whisper_error,
    }


def _to_wav_16k(input_path: Path, output_path: Path) -> None:
    # Single-pass bandpass filter (avoids 2-pass dynaudnorm CPU overhead while cutting hum/hiss)
    cmd = [
        "ffmpeg",
        "-y",
        "-i",
        str(input_path),
        "-af",
        "highpass=f=80,lowpass=f=7800",
        "-ar",
        "16000",
        "-ac",
        "1",
        "-f",
        "wav",
        str(output_path),
    ]
    proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=30)
    if proc.returncode != 0:
        raise RuntimeError(f"ffmpeg conversion failed: {proc.stderr.decode(errors='ignore')[:300]}")


def _load_wav_float32(wav_path: Path):
    import wave
    import numpy as np

    with wave.open(str(wav_path), "rb") as wf:
        frames = wf.readframes(wf.getnframes())
        audio = np.frombuffer(frames, dtype=np.int16).astype(np.float32) / 32768.0
    return audio


def _normalize_hospital_transcript(text: str, language: str | None = None) -> str:
    """Light post-processing for common spoken hospital tokens & phrasing."""
    if not text:
        return ""
    out = re.sub(r"\s+", " ", text).strip()
    out = re.sub(r"\bO\s*\.?\s*P\s*\.?\s*D\b", "OPD", out, flags=re.IGNORECASE)
    out = re.sub(r"\bE\s*\.?\s*N\s*\.?\s*T\b", "ENT", out, flags=re.IGNORECASE)
    out = re.sub(r"\bA\s*\.?\s*B\s*\.?\s*H\s*\.?\s*A\b", "ABHA", out, flags=re.IGNORECASE)
    out = re.sub(
        r"\bOPD[\s-]+(\d{8})[\s-]+([A-Z]{3})[\s-]+(\d{3})\b",
        lambda m: f"OPD-{m.group(1)}-{m.group(2).upper()}-{m.group(3)}",
        out,
        flags=re.IGNORECASE,
    )
    for term in (
        "Cardiology",
        "Orthopedics",
        "Pediatrics",
        "Gynecology",
        "Dermatology",
        "Ophthalmology",
        "Neurology",
        "Dental",
        "General Medicine",
    ):
        out = re.sub(rf"\b{re.escape(term)}\b", term, out, flags=re.IGNORECASE)
    return out


def transcribe_bytes(audio_bytes: bytes, suffix: str = ".webm", language: str | None = "auto") -> dict[str, Any]:
    t0 = time.perf_counter()
    model = get_whisper_model()
    with tempfile.TemporaryDirectory() as td:
        in_file = Path(td) / f"input{suffix or '.webm'}"
        wav_file = Path(td) / "clean.wav"
        in_file.write_bytes(audio_bytes)
        _to_wav_16k(in_file, wav_file)
        waveform = _load_wav_float32(wav_file)

        lang_arg = None
        prompt_arg = None
        if language == "en":
            lang_arg = "en"
            prompt_arg = _PROMPT_EN
        elif language == "ta":
            lang_arg = "ta"
            prompt_arg = _PROMPT_TA
        elif language == "en-ta":
            # Auto language detect without forcing mismatched script prompt
            lang_arg = None
            prompt_arg = None

        segments, info = model.transcribe(
            waveform,
            language=lang_arg,
            beam_size=1,
            best_of=1,
            temperature=0.0,
            condition_on_previous_text=False,
            without_timestamps=True,
            max_new_tokens=64,
            no_speech_threshold=0.6,
            compression_ratio_threshold=2.2,
            vad_filter=True,
            vad_parameters={"min_silence_duration_ms": 250, "speech_pad_ms": 150},
            initial_prompt=prompt_arg,
        )
        raw_text = " ".join(s.text.strip() for s in segments).strip()
        text = _normalize_hospital_transcript(raw_text, language)
        latency_ms = int((time.perf_counter() - t0) * 1000)
        return {
            "text": text,
            "detected_language": getattr(info, "language", lang_arg or "unknown"),
            "language_probability": round(float(getattr(info, "language_probability", 0.0)), 3),
            "model": settings.whisper_model,
            "latency_ms": latency_ms,
        }
