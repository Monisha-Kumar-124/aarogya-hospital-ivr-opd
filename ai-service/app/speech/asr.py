"""Speech-to-Text service backed by faster-whisper (INT8 CPU / configurable model)."""

from __future__ import annotations

import logging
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


def get_whisper_model():
    global _whisper_model, _whisper_error
    if _whisper_model is not None:
        return _whisper_model
    with _lock:
        if _whisper_model is not None:
            return _whisper_model
        try:
            from faster_whisper import WhisperModel

            logger.info("Loading faster-whisper model '%s' (%s, threads=%d)...",
                        settings.whisper_model, settings.whisper_compute_type, settings.whisper_cpu_threads)
            _whisper_model = WhisperModel(
                settings.whisper_model,
                device="cpu",
                compute_type=settings.whisper_compute_type,
                cpu_threads=settings.whisper_cpu_threads,
                download_root=settings.whisper_cache_dir,
            )
            _whisper_error = None
            logger.info("Whisper model loaded.")
        except Exception as exc:
            _whisper_error = str(exc)
            logger.error("Failed to load Whisper model: %s", exc)
            raise
    return _whisper_model


def asr_status() -> dict[str, Any]:
    return {
        "model": settings.whisper_model,
        "computeType": settings.whisper_compute_type,
        "loaded": _whisper_model is not None,
        "error": _whisper_error,
    }


def _to_wav_16k(input_path: Path, output_path: Path) -> None:
    cmd = ["ffmpeg", "-y", "-i", str(input_path), "-ar", "16000", "-ac", "1", "-f", "wav", str(output_path)]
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
        if language in ("en", "ta"):
            lang_arg = language
        elif language == "en-ta":
            lang_arg = None  # allow auto code-switch detection

        segments, info = model.transcribe(
            waveform,
            language=lang_arg,
            beam_size=1,
            vad_filter=True,
            initial_prompt="Hospital OPD token booking, General Medicine, Cardiology, Orthopedics, Pediatrics, ENT, Dermatology, Neurology, ABHA, OTP.",
        )
        text = " ".join(s.text.strip() for s in segments).strip()
        latency_ms = int((time.perf_counter() - t0) * 1000)
        return {
            "text": text,
            "detected_language": getattr(info, "language", lang_arg or "unknown"),
            "language_probability": round(float(getattr(info, "language_probability", 0.0)), 3),
            "model": settings.whisper_model,
            "latency_ms": latency_ms,
        }
