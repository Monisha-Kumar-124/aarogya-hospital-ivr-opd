"""Multilingual Text-to-Speech service (edge-tts primary + offline espeak-ng fallback)."""

from __future__ import annotations

import base64
import logging
import subprocess
import tempfile
import time
from pathlib import Path
from typing import Any

from app.config import settings

logger = logging.getLogger(__name__)


async def synthesize_speech(text: str, language: str = "en") -> dict[str, Any]:
    t0 = time.perf_counter()
    clean_text = (text or "").strip()[:700]
    if not clean_text:
        return {"available": False, "error": "Empty text"}

    voice = settings.tts_ta_voice if language == "ta" else settings.tts_en_voice

    # Primary: Microsoft Edge neural TTS (natural EN-IN & TA-IN voices)
    try:
        import edge_tts

        communicate = edge_tts.Communicate(clean_text, voice)
        audio_chunks = bytearray()
        async for chunk in communicate.stream():
            if chunk["type"] == "audio":
                audio_chunks.extend(chunk["data"])
        if audio_chunks:
            latency_ms = int((time.perf_counter() - t0) * 1000)
            return {
                "available": True,
                "engine": "edge-tts",
                "voice": voice,
                "mimeType": "audio/mpeg",
                "bytesLength": len(audio_chunks),
                "latencyMs": latency_ms,
                "audioBase64": base64.b64encode(bytes(audio_chunks)).decode("ascii"),
            }
    except Exception as exc:
        logger.debug("edge-tts failed, falling back to offline espeak-ng: %s", exc)

    # Fallback: Offline espeak-ng (works without internet)
    try:
        espeak_voice = "ta" if language == "ta" else "en"
        with tempfile.TemporaryDirectory() as td:
            wav_path = Path(td) / "tts.wav"
            proc = subprocess.run(
                ["espeak-ng", "-v", espeak_voice, "-s", "150", "-w", str(wav_path), clean_text],
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                timeout=15,
            )
            if proc.returncode == 0 and wav_path.exists():
                mp3_path = Path(td) / "tts.mp3"
                enc = subprocess.run(
                    ["ffmpeg", "-y", "-i", str(wav_path), "-codec:a", "libmp3lame", "-b:a", "32k", "-ac", "1", str(mp3_path)],
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    timeout=15,
                )
                if enc.returncode == 0 and mp3_path.exists() and mp3_path.stat().st_size > 0:
                    data = mp3_path.read_bytes()
                    mime = "audio/mpeg"
                else:
                    data = wav_path.read_bytes()
                    mime = "audio/wav"
                latency_ms = int((time.perf_counter() - t0) * 1000)
                return {
                    "available": True,
                    "engine": "espeak-ng",
                    "voice": espeak_voice,
                    "mimeType": mime,
                    "bytesLength": len(data),
                    "latencyMs": latency_ms,
                    "audioBase64": base64.b64encode(data).decode("ascii"),
                }
    except Exception as exc:
        logger.warning("Offline espeak-ng fallback failed: %s", exc)

    return {"available": False, "engine": "none", "error": "All TTS engines failed"}
