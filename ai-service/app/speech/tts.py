"""Multilingual natural female Text-to-Speech service.

Tier 1: Microsoft Edge Neural TTS (en-IN-NeerjaNeural / ta-IN-PallaviNeural) with 4s timeout & circuit breaker.
Tier 2: gTTS Indian English & Tamil female voice (co.in, fast ~80-150ms fallback).
Tier 3: Offline espeak-ng female variant (en+f3 / ta+f3) compressed to 32 kbps MP3 via ffmpeg.

Includes LRU caching and clear spoken formatting for OPD token numbers.
"""

from __future__ import annotations

import asyncio
import base64
import io
import logging
import re
import subprocess
import tempfile
import time
from collections import OrderedDict
from pathlib import Path
from typing import Any

from app.config import settings

logger = logging.getLogger(__name__)

_TOKEN_RE = re.compile(r"\b(OPD)-(\d{4})(\d{2})(\d{2})-([A-Z]{3})-(\d{3})\b")
_CACHE_MAX = 256
_AUDIO_CACHE: OrderedDict[tuple[str, str], dict[str, Any]] = OrderedDict()

# Circuit breaker for edge-tts (avoids paying 4s handshake penalty per call when blocked)
_EDGE_DISABLED_UNTIL: float = 0.0
_EDGE_COOLDOWN_SECONDS: float = 300.0


def format_for_speech(text: str, language: str = "en") -> str:
    """Formats OPD token codes so TTS announces every group and digit clearly aloud."""
    if not text:
        return ""

    def _spell_token(match: re.Match) -> str:
        prefix, yyyy, mm, dd, dept, num = match.groups()
        dept_spelled = " ".join(list(dept))
        num_spelled = " ".join(list(num))
        return f"O P D, {yyyy}, {mm}, {dd}, {dept_spelled}, {num_spelled}"

    spoken = _TOKEN_RE.sub(_spell_token, text)
    # Remove markdown formatting characters that sound awkward when read aloud
    spoken = re.sub(r"[*_`#]+", "", spoken)
    spoken = re.sub(r"\s+", " ", spoken).strip()
    return spoken


def _cache_get(key: tuple[str, str]) -> dict[str, Any] | None:
    hit = _AUDIO_CACHE.get(key)
    if hit is None:
        return None
    _AUDIO_CACHE.move_to_end(key)
    return {**hit, "cached": True, "latencyMs": 1}


def _cache_set(key: tuple[str, str], val: dict[str, Any]) -> None:
    _AUDIO_CACHE[key] = val
    _AUDIO_CACHE.move_to_end(key)
    while len(_AUDIO_CACHE) > _CACHE_MAX:
        _AUDIO_CACHE.popitem(last=False)


def _synthesize_gtts(spoken_text: str, language: str) -> bytes:
    from gtts import gTTS

    lang_code = "ta" if language == "ta" else "en"
    tld = "co.in"
    buf = io.BytesIO()
    tts = gTTS(text=spoken_text, lang=lang_code, tld=tld, slow=False)
    tts.write_to_fp(buf)
    return buf.getvalue()


async def _synthesize_edge(spoken_text: str, voice: str) -> bytes:
    import edge_tts

    communicate = edge_tts.Communicate(spoken_text, voice)
    audio_chunks = bytearray()

    async def _collect():
        async for chunk in communicate.stream():
            if chunk["type"] == "audio":
                audio_chunks.extend(chunk["data"])

    await asyncio.wait_for(_collect(), timeout=4.0)
    return bytes(audio_chunks)


def _synthesize_espeak_female(spoken_text: str, language: str) -> tuple[bytes, str]:
    espeak_voice = "ta+f3" if language == "ta" else "en+f3"
    with tempfile.TemporaryDirectory() as td:
        wav_path = Path(td) / "tts.wav"
        proc = subprocess.run(
            ["espeak-ng", "-v", espeak_voice, "-p", "64", "-s", "150", "-w", str(wav_path), spoken_text],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=15,
        )
        if proc.returncode != 0 or not wav_path.exists():
            # Fallback to base voice if +f3 variant unavailable
            base_voice = "ta" if language == "ta" else "en"
            proc2 = subprocess.run(
                ["espeak-ng", "-v", base_voice, "-p", "68", "-s", "150", "-w", str(wav_path), spoken_text],
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                timeout=15,
            )
            if proc2.returncode != 0 or not wav_path.exists():
                raise RuntimeError("espeak-ng synthesis failed")

        mp3_path = Path(td) / "tts.mp3"
        enc = subprocess.run(
            ["ffmpeg", "-y", "-i", str(wav_path), "-codec:a", "libmp3lame", "-b:a", "32k", "-ac", "1", str(mp3_path)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=15,
        )
        if enc.returncode == 0 and mp3_path.exists() and mp3_path.stat().st_size > 0:
            return mp3_path.read_bytes(), "audio/mpeg"
        return wav_path.read_bytes(), "audio/wav"


async def synthesize_speech(text: str, language: str = "en") -> dict[str, Any]:
    global _EDGE_DISABLED_UNTIL
    t0 = time.perf_counter()
    clean_text = (text or "").strip()[:750]
    if not clean_text:
        return {"available": False, "error": "Empty text"}

    spoken_text = format_for_speech(clean_text, language)
    cache_key = (language if language in ("en", "ta", "en-ta") else "en", spoken_text)
    cached = _cache_get(cache_key)
    if cached is not None:
        return cached

    voice = settings.tts_ta_voice if language == "ta" else settings.tts_en_voice

    # Tier 1: Microsoft Edge Neural TTS (female Indian voices) with circuit breaker
    now = time.monotonic()
    if now >= _EDGE_DISABLED_UNTIL:
        try:
            data = await _synthesize_edge(spoken_text, voice)
            if data:
                latency_ms = int((time.perf_counter() - t0) * 1000)
                res = {
                    "available": True,
                    "engine": "edge-tts",
                    "voice": voice,
                    "gender": "female",
                    "mimeType": "audio/mpeg",
                    "bytesLength": len(data),
                    "latencyMs": latency_ms,
                    "audioBase64": base64.b64encode(data).decode("ascii"),
                }
                _cache_set(cache_key, res)
                return res
        except Exception as exc:
            _EDGE_DISABLED_UNTIL = time.monotonic() + _EDGE_COOLDOWN_SECONDS
            logger.info("edge-tts unavailable (%s); circuit breaker active for %ds, using gTTS female voice", type(exc).__name__, int(_EDGE_COOLDOWN_SECONDS))

    # Tier 2: gTTS natural Indian English / Tamil female voice (fast HTTP)
    try:
        data = await asyncio.to_thread(_synthesize_gtts, spoken_text, language)
        if data:
            latency_ms = int((time.perf_counter() - t0) * 1000)
            gtts_voice = "gTTS-ta-female" if language == "ta" else "gTTS-en-IN-female"
            res = {
                "available": True,
                "engine": "gtts",
                "voice": gtts_voice,
                "gender": "female",
                "mimeType": "audio/mpeg",
                "bytesLength": len(data),
                "latencyMs": latency_ms,
                "audioBase64": base64.b64encode(data).decode("ascii"),
            }
            _cache_set(cache_key, res)
            return res
    except Exception as exc:
        logger.debug("gTTS failed, falling back to offline female espeak-ng: %s", exc)

    # Tier 3: Offline espeak-ng female variant
    try:
        data, mime = await asyncio.to_thread(_synthesize_espeak_female, spoken_text, language)
        latency_ms = int((time.perf_counter() - t0) * 1000)
        espeak_voice = "ta+f3" if language == "ta" else "en+f3"
        res = {
            "available": True,
            "engine": "espeak-ng",
            "voice": espeak_voice,
            "gender": "female",
            "mimeType": mime,
            "bytesLength": len(data),
            "latencyMs": latency_ms,
            "audioBase64": base64.b64encode(data).decode("ascii"),
        }
        _cache_set(cache_key, res)
        return res
    except Exception as exc:
        logger.warning("Offline female espeak-ng fallback failed: %s", exc)

    return {"available": False, "engine": "none", "error": "All TTS engines failed"}
