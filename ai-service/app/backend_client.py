"""Authenticated HTTP client calling Spring Boot internal endpoints.
Guarantees ai-service never accesses MySQL directly.
"""

from __future__ import annotations

import logging
from typing import Any

import httpx

from app.config import settings

logger = logging.getLogger(__name__)


def _headers() -> dict[str, str]:
    return {
        "X-Internal-Service-Key": settings.internal_service_key,
        "Content-Type": "application/json",
    }


async def query_analytics(template: str, days: int, actor: str, role: str) -> dict[str, Any]:
    async with httpx.AsyncClient(timeout=15.0) as client:
        resp = await client.post(
            f"{settings.backend_url}/api/internal/analytics/query",
            headers=_headers(),
            json={"template": template, "days": days, "actor": actor, "role": role},
        )
        resp.raise_for_status()
        return resp.json()


async def get_live_departments() -> list[dict[str, Any]]:
    async with httpx.AsyncClient(timeout=10.0) as client:
        resp = await client.get(
            f"{settings.backend_url}/api/internal/departments",
            headers=_headers(),
        )
        resp.raise_for_status()
        return resp.json()


async def log_rag_audit(payload: dict[str, Any]) -> None:
    try:
        async with httpx.AsyncClient(timeout=5.0) as client:
            await client.post(
                f"{settings.backend_url}/api/internal/rag/audit",
                headers=_headers(),
                json=payload,
            )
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
        async with httpx.AsyncClient(timeout=5.0) as client:
            await client.post(
                f"{settings.backend_url}/api/internal/security/events",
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
            )
    except Exception as exc:
        logger.debug("Security event log failed (non-fatal): %s", exc)
