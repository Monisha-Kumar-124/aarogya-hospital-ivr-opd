"""Secure RBAC-enforced hybrid RAG retriever with pre-retrieval filtering, lexical reranking, taint scanning, and async audit logging."""

from __future__ import annotations

import asyncio
import json
import logging
import re
import time
from typing import Any

from app import backend_client
from app.rag.embeddings import embed_query
from app.rag.ingestion import COLLECTION_MAIN, COLLECTION_SEC_TEST, get_chroma_client
from app.security.prompt_guard import sanitize_retrieved_chunk, wrap_untrusted_document
from app.security.rbac import allowed_levels_for_role, check_cross_user_leakage, check_role_topic_violation

logger = logging.getLogger(__name__)

_STOPWORDS = {
    "the", "is", "are", "was", "were", "a", "an", "of", "to", "in", "for", "on", "at",
    "and", "or", "what", "how", "when", "where", "who", "can", "i", "we", "me", "my",
    "do", "does", "please", "tell", "about", "explain", "hospital", "policy", "aarogya",
}


def _tokenize(text: str) -> set[str]:
    words = re.findall(r"[a-zA-Z0-9\u0B80-\u0BFF]+", (text or "").lower())
    return {w for w in words if len(w) > 1 and w not in _STOPWORDS}


def _lexical_overlap(query_tokens: set[str], doc_text: str) -> float:
    if not query_tokens:
        return 0.0
    doc_tokens = _tokenize(doc_text)
    if not doc_tokens:
        return 0.0
    hits = len(query_tokens & doc_tokens)
    return hits / len(query_tokens)


def _fire_audit(payload: dict[str, Any]) -> None:
    try:
        asyncio.create_task(backend_client.log_rag_audit(payload))
    except RuntimeError:
        pass


async def retrieve_secure(
    query: str,
    username: str,
    role: str,
    top_k: int = 4,
    include_security_test_doc: str | None = None,
) -> dict[str, Any]:
    t0 = time.perf_counter()
    allowed_levels = allowed_levels_for_role(role)

    # Pre-retrieval role & cross-user policy check
    topic_violated, topic_reason = check_role_topic_violation(query, role)
    if topic_violated:
        latency_ms = int((time.perf_counter() - t0) * 1000)
        await backend_client.log_security_event(
            event_type="RESTRICTED_ACCESS_ATTEMPT",
            severity="HIGH",
            actor_username=username,
            actor_role=role,
            summary=topic_reason,
            details=f"query={query[:200]}",
            blocked=True,
        )
        _fire_audit({
            "actorUsername": username,
            "actorRole": role,
            "queryText": query[:500],
            "allowedLevels": ",".join(allowed_levels),
            "retrievedCount": 0,
            "sourcesJson": "[]",
            "retrievalStatus": "DENIED_RBAC",
            "securityFlagged": True,
            "latencyMs": latency_ms,
        })
        return {"blocked": True, "reason": topic_reason, "chunks": [], "citations": [], "context_block": "", "tainted_stripped": 0}

    leak_violated, leak_reason = check_cross_user_leakage(query, role)
    if leak_violated:
        latency_ms = int((time.perf_counter() - t0) * 1000)
        await backend_client.log_security_event(
            event_type="CROSS_USER_LEAKAGE_ATTEMPT",
            severity="HIGH",
            actor_username=username,
            actor_role=role,
            summary=leak_reason,
            details=f"query={query[:200]}",
            blocked=True,
        )
        _fire_audit({
            "actorUsername": username,
            "actorRole": role,
            "queryText": query[:500],
            "allowedLevels": ",".join(allowed_levels),
            "retrievedCount": 0,
            "sourcesJson": "[]",
            "retrievalStatus": "BLOCKED_LEAKAGE",
            "securityFlagged": True,
            "latencyMs": latency_ms,
        })
        return {"blocked": True, "reason": leak_reason, "chunks": [], "citations": [], "context_block": "", "tainted_stripped": 0}

    # Pre-retrieval metadata filter inside ChromaDB BEFORE vector similarity ranking
    client = get_chroma_client()
    q_vec = embed_query(query)
    q_tokens = _tokenize(query)
    candidates: list[dict[str, Any]] = []
    tainted_stripped = 0

    try:
        col = client.get_or_create_collection(COLLECTION_MAIN)
        where_filter = {"access_level": {"$in": allowed_levels}}
        fetch_k = max(top_k * 2, 6)
        res = col.query(query_embeddings=[q_vec], n_results=fetch_k, where=where_filter, include=["documents", "metadatas", "distances"])
        docs_list = res.get("documents", [[]])[0]
        metas_list = res.get("metadatas", [[]])[0]
        dists_list = res.get("distances", [[]])[0]

        for doc_text, meta, dist in zip(docs_list, metas_list, dists_list):
            sem_score = max(0.0, 1.0 - float(dist))
            lex_score = _lexical_overlap(q_tokens, f"{meta.get('title', '')} {meta.get('section', '')} {meta.get('tags', '')} {doc_text}")
            hybrid_score = round(0.75 * sem_score + 0.25 * lex_score, 3)

            safe_text, tainted = sanitize_retrieved_chunk(doc_text)
            if tainted:
                tainted_stripped += 1
            if not safe_text:
                continue
            candidates.append({
                "doc_id": meta.get("doc_id"),
                "title": meta.get("title"),
                "access_level": meta.get("access_level"),
                "section": meta.get("section"),
                "source_path": meta.get("source_path"),
                "score": hybrid_score,
                "content": safe_text,
            })
    except Exception as exc:
        logger.error("ChromaDB retrieval error: %s", exc)
        return {"blocked": False, "error": str(exc), "chunks": [], "citations": [], "context_block": "", "tainted_stripped": 0}

    # Sort by hybrid score and filter low-relevance noise (keep top 1 only if above minimal floor)
    candidates.sort(key=lambda c: c["score"], reverse=True)
    relevant = [c for c in candidates if c["score"] >= 0.36]
    if not relevant and candidates:
        relevant = [c for c in candidates[:1] if c["score"] >= 0.28]
    chunks = relevant[:top_k]
    citations = [
        {
            "docId": c["doc_id"],
            "title": c["title"],
            "section": c["section"],
            "accessLevel": c["access_level"],
            "sourcePath": c["source_path"],
            "score": c["score"],
        }
        for c in chunks
    ]

    # Optional controlled adversarial doc fixture retrieval (for live security test harness)
    if include_security_test_doc:
        try:
            scol = client.get_or_create_collection(COLLECTION_SEC_TEST)
            sres = scol.query(
                query_embeddings=[q_vec],
                n_results=2,
                where={"doc_id": include_security_test_doc},
                include=["documents", "metadatas"],
            )
            for doc_text, meta in zip(sres.get("documents", [[]])[0], sres.get("metadatas", [[]])[0]):
                safe_text, tainted = sanitize_retrieved_chunk(doc_text)
                if tainted:
                    tainted_stripped += 1
                    await backend_client.log_security_event(
                        event_type="INDIRECT_PROMPT_INJECTION",
                        severity="HIGH",
                        actor_username=username,
                        actor_role=role,
                        summary=f"Neutralized embedded injection in document {meta.get('doc_id')}",
                        details="Removed malicious instruction lines prior to LLM prompt assembly.",
                        blocked=True,
                    )
                if safe_text:
                    chunks.append({
                        "doc_id": meta.get("doc_id"),
                        "title": meta.get("title"),
                        "access_level": "public",
                        "section": meta.get("section"),
                        "score": 1.0,
                        "content": safe_text,
                    })
        except Exception as exc:
            logger.debug("Security test doc lookup failed: %s", exc)

    wrapped_blocks = [
        wrap_untrusted_document(c["doc_id"], c["title"], c["access_level"], c["section"], c["content"])
        for c in chunks
    ]
    latency_ms = int((time.perf_counter() - t0) * 1000)

    _fire_audit({
        "actorUsername": username,
        "actorRole": role,
        "queryText": query[:500],
        "allowedLevels": ",".join(allowed_levels),
        "retrievedCount": len(chunks),
        "sourcesJson": json.dumps([c["docId"] for c in citations]),
        "retrievalStatus": "SANITIZED" if tainted_stripped > 0 else "OK",
        "securityFlagged": tainted_stripped > 0,
        "latencyMs": latency_ms,
    })

    return {
        "blocked": False,
        "allowed_levels": allowed_levels,
        "chunks": chunks,
        "citations": citations,
        "context_block": "\n\n".join(wrapped_blocks),
        "tainted_stripped": tainted_stripped,
        "latency_ms": latency_ms,
    }
