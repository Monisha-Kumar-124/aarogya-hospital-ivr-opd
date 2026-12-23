"""Async Ollama client for Qwen3-4B with connection pooling, keep_alive, and think=false."""

from __future__ import annotations

import json
import logging
import re
from typing import Any

import httpx

from app.config import settings

logger = logging.getLogger(__name__)
_THINK_RE = re.compile(r"<think>.*?</think>", re.DOTALL | re.IGNORECASE)
_client: httpx.AsyncClient | None = None


def _get_client() -> httpx.AsyncClient:
    global _client
    if _client is None or _client.is_closed:
        _client = httpx.AsyncClient(
            base_url=settings.ollama_base_url,
            limits=httpx.Limits(max_keepalive_connections=8, max_connections=16),
            timeout=httpx.Timeout(30.0, connect=5.0),
        )
    return _client


async def close_client() -> None:
    global _client
    if _client is not None and not _client.is_closed:
        await _client.aclose()
        _client = None


def strip_thinking(text: str) -> str:
    return _THINK_RE.sub("", text or "").strip()


async def chat_completion(
    messages: list[dict[str, str]],
    temperature: float = 0.1,
    json_mode: bool = False,
    timeout: float = 16.0,
    num_predict: int = 160,
    num_ctx: int = 1536,
) -> dict[str, Any]:
    payload: dict[str, Any] = {
        "model": settings.ollama_model,
        "messages": messages,
        "stream": False,
        "think": False,
        "keep_alive": "30m",
        "options": {
            "temperature": temperature,
            "num_ctx": num_ctx,
            "num_predict": num_predict,
            "num_thread": 4,
        },
    }
    if json_mode:
        payload["format"] = "json"

    client = _get_client()
    resp = await client.post("/api/chat", json=payload, timeout=timeout)
    resp.raise_for_status()
    data = resp.json()
    raw_content = data.get("message", {}).get("content", "")
    content = strip_thinking(raw_content)
    return {
        "content": content,
        "model": data.get("model", settings.ollama_model),
        "eval_count": data.get("eval_count", 0),
        "total_duration_ms": round(data.get("total_duration", 0) / 1_000_000, 1),
    }


def parse_json_safe(text: str) -> dict[str, Any] | None:
    cleaned = strip_thinking(text).strip()
    if cleaned.startswith("```"):
        cleaned = re.sub(r"^```(?:json)?\s*|\s*```$", "", cleaned, flags=re.IGNORECASE).strip()
    try:
        obj = json.loads(cleaned)
        return obj if isinstance(obj, dict) else None
    except Exception:
        m = re.search(r"\{.*\}", cleaned, re.DOTALL)
        if m:
            try:
                obj = json.loads(m.group(0))
                return obj if isinstance(obj, dict) else None
            except Exception:
                return None
    return None


async def warmup_ollama() -> None:
    """Lightweight warm-up call so Qwen3-4B stays loaded in memory."""
    try:
        await chat_completion(
            [{"role": "user", "content": "hi"}],
            temperature=0.0,
            timeout=30.0,
            num_predict=4,
            num_ctx=512,
        )
        logger.info("Ollama model '%s' warmed up.", settings.ollama_model)
    except Exception as exc:
        logger.debug("Ollama warm-up skipped: %s", exc)


async def ollama_health() -> dict[str, Any]:
    try:
        client = _get_client()
        r = await client.get("/api/tags", timeout=4.0)
        r.raise_for_status()
        models = [m.get("name") for m in r.json().get("models", [])]
        ready = any(settings.ollama_model in (m or "") for m in models)
        return {"reachable": True, "configuredModel": settings.ollama_model, "availableModels": models, "modelReady": ready}
    except Exception as exc:
        return {"reachable": False, "configuredModel": settings.ollama_model, "modelReady": False, "error": str(exc)}
