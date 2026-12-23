"""Multilingual natural female Text-to-Speech service with +8% natural speaking pace.

Tier 1: Microsoft Edge Neural TTS (en-IN-NeerjaNeural / ta-IN-PallaviNeural) with 2.5s timeout & circuit breaker.
Tier 2: gTTS Indian English & Tamil female voice (co.in) with pitch-preserving ffmpeg atempo=1.08.
Tier 3: Offline espeak-ng female variant (en+f3 / ta+f3, -s 164) compressed to 32 kbps MP3 via ffmpeg.

Includes LRU caching (512 entries), startup pre-warming, and clear spoken formatting for OPD token numbers.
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
_CACHE_MAX = 512
_AUDIO_CACHE: OrderedDict[tuple[str, str, str], dict[str, Any]] = OrderedDict()

# Circuit breaker for edge-tts (avoids paying handshake penalty per call when blocked)
_EDGE_DISABLED_UNTIL: float = 0.0
_EDGE_COOLDOWN_SECONDS: float = 300.0

# Common receptionist phrases pre-warmed at startup for 1 ms TTS response
_COMMON_PHRASES: list[tuple[str, str]] = [
    ("en", "Aarogya Multi-Specialty Hospital OPD operates Monday to Saturday from 8 AM to 8 PM. Morning 9 to 1, Afternoon 2 to 5, Evening 5:30 to 8. Emergency and Pharmacy are open 24/7. Would you like to check a department or book a token?"),
    ("ta", "ஆரோக்கியா மருத்துவமனை ஓபிடி திங்கள் முதல் சனி வரை காலை 8 முதல் இரவு 8 மணி வரை செயல்படும். அவசர சிகிச்சை மற்றும் மருந்தகம் 24/7 திறந்திருக்கும். வேறு உதவி வேண்டுமா?"),
    ("en-ta", "Aarogya Hospital OPD Mon to Sat morning 8 AM to 8 PM open irukum. Emergency and Pharmacy 24/7. Department check pannalama illa token book pannalama?"),
    ("en", "Hello, thank you for calling Aarogya Hospital. I am Ananya at reception. Ask about hospital hours, doctors, or queues, or say a department to book an OPD token."),
    ("ta", "வணக்கம், ஆரோக்கியா மருத்துவமனையில் இருந்து அனன்யா பேசுகிறேன். மருத்துவர் இருப்பு, நேரங்கள் பற்றி கேட்கலாம் அல்லது ஓபிடி டோக்கன் பதிவு செய்யலாம்."),
    ("en-ta", "Vanakkam! Aarogya Hospital reception-la irundhu Ananya pesuren. Doctors, timings, queue pathi kekalam illa OPD token book pannalam."),
]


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


def _cache_get(key: tuple[str, str, str]) -> dict[str, Any] | None:
    hit = _AUDIO_CACHE.get(key)
    if hit is None:
        return None
    _AUDIO_CACHE.move_to_end(key)
    return {**hit, "cached": True, "latencyMs": 1}


def _cache_set(key: tuple[str, str, str], val: dict[str, Any]) -> None:
    _AUDIO_CACHE[key] = val
    _AUDIO_CACHE.move_to_end(key)
    while len(_AUDIO_CACHE) > _CACHE_MAX:
        _AUDIO_CACHE.popitem(last=False)


def _apply_atempo(mp3_bytes: bytes, tempo: float) -> bytes:
    """Applies pitch-preserving tempo adjustment (e.g. 1.08x) to MP3 bytes via ffmpeg."""
    clamped = max(0.95, min(1.25, float(tempo)))
    if abs(clamped - 1.0) < 0.01:
        return mp3_bytes
    try:
        with tempfile.TemporaryDirectory() as td:
            in_p = Path(td) / "in.mp3"
            out_p = Path(td) / "out.mp3"
            in_p.write_bytes(mp3_bytes)
            proc = subprocess.run(
                [
                    "ffmpeg", "-y", "-i", str(in_p),
                    "-filter:a", f"atempo={clamped:.2f}",
                    "-codec:a", "libmp3lame", "-b:a", "48k", "-ac", "1",
                    str(out_p),
                ],
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                timeout=12,
            )
            if proc.returncode == 0 and out_p.exists() and out_p.stat().st_size > 0:
                return out_p.read_bytes()
    except Exception as exc:
        logger.debug("ffmpeg atempo skipped (%s); returning original gTTS audio", exc)
    return mp3_bytes


def _synthesize_gtts(spoken_text: str, language: str, tempo: float) -> bytes:
    from gtts import gTTS

    lang_code = "ta" if language == "ta" else "en"
    tld = "co.in"
    buf = io.BytesIO()
    tts = gTTS(text=spoken_text, lang=lang_code, tld=tld, slow=False)
    tts.write_to_fp(buf)
    raw = buf.getvalue()
    return _apply_atempo(raw, tempo)


async def _synthesize_edge(spoken_text: str, voice: str, rate: str) -> bytes:
    import edge_tts

    communicate = edge_tts.Communicate(spoken_text, voice, rate=rate)
    audio_chunks = bytearray()

    async def _collect():
        async for chunk in communicate.stream():
            if chunk["type"] == "audio":
                audio_chunks.extend(chunk["data"])

    await asyncio.wait_for(_collect(), timeout=2.5)
    return bytes(audio_chunks)


def _synthesize_espeak_female(spoken_text: str, language: str, speed_wpm: int = 164) -> tuple[bytes, str]:
    espeak_voice = "ta+f3" if language == "ta" else "en+f3"
    spd = str(speed_wpm)
    with tempfile.TemporaryDirectory() as td:
        wav_path = Path(td) / "tts.wav"
        proc = subprocess.run(
            ["espeak-ng", "-v", espeak_voice, "-p", "64", "-s", spd, "-w", str(wav_path), spoken_text],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=15,
        )
        if proc.returncode != 0 or not wav_path.exists():
            # Fallback to base voice if +f3 variant unavailable
            base_voice = "ta" if language == "ta" else "en"
            proc2 = subprocess.run(
                ["espeak-ng", "-v", base_voice, "-p", "68", "-s", spd, "-w", str(wav_path), spoken_text],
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

    lang_norm = language if language in ("en", "ta", "en-ta") else "en"
    rate = settings.tts_speech_rate or "+8%"
    tempo = float(settings.tts_tempo_factor or 1.08)
    espeak_wpm = int(round(150 * max(0.95, min(1.25, tempo))))

    spoken_text = format_for_speech(clean_text, lang_norm)
    cache_key = (lang_norm, rate, spoken_text)
    cached = _cache_get(cache_key)
    if cached is not None:
        return cached

    voice = settings.tts_ta_voice if lang_norm == "ta" else settings.tts_en_voice

    # Tier 1: Microsoft Edge Neural TTS (female Indian voices, +8% natural rate) with circuit breaker
    now = time.monotonic()
    if now >= _EDGE_DISABLED_UNTIL:
        try:
            data = await _synthesize_edge(spoken_text, voice, rate)
            if data:
                latency_ms = int((time.perf_counter() - t0) * 1000)
                res = {
                    "available": True,
                    "engine": "edge-tts",
                    "voice": voice,
                    "gender": "female",
                    "speechRate": rate,
                    "mimeType": "audio/mpeg",
                    "bytesLength": len(data),
                    "latencyMs": latency_ms,
                    "audioBase64": base64.b64encode(data).decode("ascii"),
                }
                _cache_set(cache_key, res)
                return res
        except Exception as exc:
            _EDGE_DISABLED_UNTIL = time.monotonic() + _EDGE_COOLDOWN_SECONDS
            logger.info(
                "edge-tts unavailable (%s); circuit breaker active for %ds, using gTTS female voice",
                type(exc).__name__,
                int(_EDGE_COOLDOWN_SECONDS),
            )

    # Tier 2: gTTS natural Indian English / Tamil female voice with pitch-preserving tempo boost
    try:
        data = await asyncio.to_thread(_synthesize_gtts, spoken_text, lang_norm, tempo)
        if data:
            latency_ms = int((time.perf_counter() - t0) * 1000)
            gtts_voice = "gTTS-ta-female" if lang_norm == "ta" else "gTTS-en-IN-female"
            res = {
                "available": True,
                "engine": "gtts",
                "voice": gtts_voice,
                "gender": "female",
                "speechRate": rate,
                "mimeType": "audio/mpeg",
                "bytesLength": len(data),
                "latencyMs": latency_ms,
                "audioBase64": base64.b64encode(data).decode("ascii"),
            }
            _cache_set(cache_key, res)
            return res
    except Exception as exc:
        logger.debug("gTTS failed, falling back to offline female espeak-ng: %s", exc)

    # Tier 3: Offline espeak-ng female variant (+f3) at matching faster cadence
    try:
        data, mime = await asyncio.to_thread(_synthesize_espeak_female, spoken_text, lang_norm, espeak_wpm)
        latency_ms = int((time.perf_counter() - t0) * 1000)
        espeak_voice = "ta+f3" if lang_norm == "ta" else "en+f3"
        res = {
            "available": True,
            "engine": "espeak-ng",
            "voice": espeak_voice,
            "gender": "female",
            "speechRate": rate,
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


async def prewarm_common_phrases() -> int:
    """Pre-caches frequently used receptionist replies so live calls return TTS in ~1 ms."""
    warmed = 0
    for lang, phrase in _COMMON_PHRASES:
        try:
            r = await synthesize_speech(phrase, lang)
            if r.get("available"):
                warmed += 1
        except Exception:
            pass
    logger.info("Pre-warmed %d/%d common female TTS phrases (rate=%s).", warmed, len(_COMMON_PHRASES), settings.tts_speech_rate)
    return warmed
