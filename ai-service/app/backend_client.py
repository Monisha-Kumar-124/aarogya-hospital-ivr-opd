"""Authenticated HTTP client calling Spring Boot internal endpoints.
Uses a pooled AsyncClient and guarantees ai-service never accesses MySQL directly.
"""

from __future__ import annotations

import logging
from typing import Any

import httpx

from app.config import settings

logger = logging.getLogger(__name__)

_client: httpx.AsyncClient | None = None


def _get_client() -> httpx.AsyncClient:
    global _client
    if _client is None or _client.is_closed:
        _client = httpx.AsyncClient(
            base_url=settings.backend_url,
            limits=httpx.Limits(max_keepalive_connections=10, max_connections=20),
            timeout=httpx.Timeout(15.0, connect=5.0),
        )
    return _client


async def close_client() -> None:
    global _client
    if _client is not None and not _client.is_closed:
        await _client.aclose()
        _client = None


def _headers() -> dict[str, str]:
    return {
        "X-Internal-Service-Key": settings.internal_service_key,
        "Content-Type": "application/json",
    }


async def query_analytics(template: str, days: int, actor: str, role: str) -> dict[str, Any]:
    client = _get_client()
    resp = await client.post(
        "/api/internal/analytics/query",
        headers=_headers(),
        json={"template": template, "days": days, "actor": actor, "role": role},
        timeout=15.0,
    )
    resp.raise_for_status()
    return resp.json()


async def get_live_departments() -> list[dict[str, Any]]:
    client = _get_client()
    resp = await client.get("/api/internal/departments", headers=_headers(), timeout=10.0)
    resp.raise_for_status()
    return resp.json()


async def get_live_doctors() -> list[dict[str, Any]]:
    client = _get_client()
    resp = await client.get("/api/internal/doctors", headers=_headers(), timeout=10.0)
    resp.raise_for_status()
    return resp.json()


async def log_rag_audit(payload: dict[str, Any]) -> None:
    try:
        client = _get_client()
        await client.post("/api/internal/rag/audit", headers=_headers(), json=payload, timeout=5.0)
    except Exception as exc:
        logger.debug("RAG audit log failed (non-fatal): %s", exc)


async def log_security_event(
    event_type: str,
    severity: str,
    actor_username: str,
    actor_role: str,
    summary: str,
    details: str = "",
    blocked: bool = True,
    source_component: str = "RAG_SECURITY",
) -> None:
    try:
        client = _get_client()
        await client.post(
            "/api/internal/security/events",
            headers=_headers(),
            json={
                "eventType": event_type,
                "severity": severity,
                "actorUsername": actor_username,
                "actorRole": actor_role,
                "sourceComponent": source_component,
                "blocked": blocked,
                "summary": summary[:250],
                "details": details[:1500],
            },
            timeout=5.0,
        )
    except Exception as exc:
        logger.debug("Security event log failed (non-fatal): %s", exc)
