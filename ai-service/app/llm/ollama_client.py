"""Async Ollama client for Qwen3-4B with connection pooling, keep_alive, and think=false."""

from __future__ import annotations

import json
import logging
import re
import time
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


def _has_balanced_json_object(text: str) -> bool:
    """Returns True as soon as a complete top-level JSON object appears in streamed output."""
    s = strip_thinking(text).strip()
    start = s.find("{")
    if start < 0:
        return False
    depth = 0
    in_str = False
    esc = False
    for ch in s[start:]:
        if esc:
            esc = False
            continue
        if ch == "\\" and in_str:
            esc = True
            continue
        if ch == '"':
            in_str = not in_str
            continue
        if in_str:
            continue
        if ch == "{":
            depth += 1
        elif ch == "}":
            depth -= 1
            if depth == 0:
                return True
    return False


async def chat_completion_stream(
    messages: list[dict[str, str]],
    temperature: float = 0.1,
    json_mode: bool = False,
    timeout: float = 8.5,
    num_predict: int = 75,
    num_ctx: int = 1024,
) -> dict[str, Any]:
    """Streaming Ollama completion that early-exits as soon as a balanced JSON object completes."""
    t0 = time.perf_counter()
    payload: dict[str, Any] = {
        "model": settings.ollama_model,
        "messages": messages,
        "stream": True,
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
    chunks: list[str] = []
    eval_count = 0
    model_name = settings.ollama_model
    async with client.stream("POST", "/api/chat", json=payload, timeout=timeout) as resp:
        resp.raise_for_status()
        async for line in resp.aiter_lines():
            if not line:
                continue
            try:
                data = json.loads(line)
            except Exception:
                continue
            model_name = data.get("model", model_name)
            delta = (data.get("message") or {}).get("content", "")
            if delta:
                chunks.append(delta)
                if json_mode and "}" in delta and _has_balanced_json_object("".join(chunks)):
                    eval_count += len(chunks)
                    break
            if data.get("done"):
                eval_count = data.get("eval_count", len(chunks))
                break

    elapsed_ms = round((time.perf_counter() - t0) * 1000, 1)
    return {
        "content": strip_thinking("".join(chunks)),
        "model": model_name,
        "eval_count": eval_count,
        "total_duration_ms": elapsed_ms,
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
