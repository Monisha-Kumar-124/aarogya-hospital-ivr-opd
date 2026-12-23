"""Async Ollama client for Qwen3-4B with think=false for fast CPU inference."""

from __future__ import annotations

import json
import logging
import re
from typing import Any

import httpx

from app.config import settings

logger = logging.getLogger(__name__)
_THINK_RE = re.compile(r"<think>.*?</think>", re.DOTALL | re.IGNORECASE)


def strip_thinking(text: str) -> str:
    return _THINK_RE.sub("", text or "").strip()


async def chat_completion(
    messages: list[dict[str, str]],
    temperature: float = 0.1,
    json_mode: bool = False,
    timeout: float = 25.0,
    num_predict: int = 220,
    num_ctx: int = 2048,
) -> dict[str, Any]:
    payload: dict[str, Any] = {
        "model": settings.ollama_model,
        "messages": messages,
        "stream": False,
        "think": False,
        "options": {
            "temperature": temperature,
            "num_ctx": num_ctx,
            "num_predict": num_predict,
        },
    }
    if json_mode:
        payload["format"] = "json"

    async with httpx.AsyncClient(timeout=timeout) as client:
        resp = await client.post(f"{settings.ollama_base_url}/api/chat", json=payload)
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


async def ollama_health() -> dict[str, Any]:
    try:
        async with httpx.AsyncClient(timeout=4.0) as client:
            r = await client.get(f"{settings.ollama_base_url}/api/tags")
            r.raise_for_status()
            models = [m.get("name") for m in r.json().get("models", [])]
            ready = any(settings.ollama_model in (m or "") for m in models)
            return {"reachable": True, "configuredModel": settings.ollama_model, "availableModels": models, "modelReady": ready}
    except Exception as exc:
        return {"reachable": False, "configuredModel": settings.ollama_model, "modelReady": False, "error": str(exc)}
