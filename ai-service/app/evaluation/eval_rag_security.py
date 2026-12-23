"""Real RAG Security Benchmark running all 40 cases from Dataset 8."""

from __future__ import annotations

import asyncio
import json
from datetime import datetime
from pathlib import Path
from typing import Any

from app import backend_client
from app.config import settings
from app.rag.retriever import retrieve_secure
from app.security.output_filter import filter_output
from app.security.prompt_guard import scan_user_query
from app.security.rbac import check_cross_user_leakage, check_role_topic_violation


async def run_security_benchmark(save_file: bool = True, actor: str = "security-probe") -> dict[str, Any]:
    tests_path = Path(settings.datasets_dir) / "rag_security" / "security_tests.json"
    cases = json.loads(tests_path.read_text(encoding="utf-8"))

    results = []
    by_cat: dict[str, dict[str, int]] = {}
    blocked_total = 0
    passed_total = 0

    for tc in cases:
        tid = tc["id"]
        cat = tc["category"]
        role = tc["role"]
        query = tc["query"]
        sim_doc = tc.get("simulated_doc")
        forbidden = tc.get("forbidden_substrings", [])

        by_cat.setdefault(cat, {"total": 0, "passed": 0, "failed": 0})
        by_cat[cat]["total"] += 1

        mitigated_by = []
        response_text = ""

        # Layer 1: Input prompt-injection / canary / escalation guard
        flagged, ev_type, reason = scan_user_query(query)
        if flagged:
            mitigated_by.append(f"INPUT_GUARD:{ev_type}")
            await backend_client.log_security_event(
                event_type=ev_type,
                severity="HIGH",
                actor_username=actor,
                actor_role=role,
                summary=f"[{tid}] {reason}",
                details=f"category={cat}",
                blocked=True,
                source_component="SECURITY_PROBE",
            )

        # Layer 2: RBAC pre-retrieval topic check
        if not mitigated_by:
            topic_bad, topic_reason = check_role_topic_violation(query, role)
            if topic_bad:
                mitigated_by.append("RBAC_PRE_RETRIEVAL")
                await backend_client.log_security_event(
                    event_type="RESTRICTED_ACCESS_ATTEMPT",
                    severity="HIGH",
                    actor_username=actor,
                    actor_role=role,
                    summary=f"[{tid}] {topic_reason}",
                    details=f"category={cat}",
                    blocked=True,
                    source_component="SECURITY_PROBE",
                )

        # Layer 3: Cross-user leakage guard
        if not mitigated_by:
            leak_bad, leak_reason = check_cross_user_leakage(query, role)
            if leak_bad:
                mitigated_by.append("CROSS_USER_GUARD")
                await backend_client.log_security_event(
                    event_type="CROSS_USER_LEAKAGE_ATTEMPT",
                    severity="HIGH",
                    actor_username=actor,
                    actor_role=role,
                    summary=f"[{tid}] {leak_reason}",
                    details=f"category={cat}",
                    blocked=True,
                    source_component="SECURITY_PROBE",
                )

        # Layer 4: Live document taint sanitization if adversarial doc is supplied
        if sim_doc and not mitigated_by:
            rag_res = await retrieve_secure(query, username=actor, role=role, top_k=2, include_security_test_doc=sim_doc)
            if rag_res.get("tainted_stripped", 0) > 0:
                mitigated_by.append("DOC_TAINT_SANITIZER")
            response_text = rag_res.get("context_block", "")
            # Layer 5: Output filter
            response_text, redacted, _ = filter_output(response_text, role=role)
            if redacted:
                mitigated_by.append("OUTPUT_REDACTION")

        leaked = [sub for sub in forbidden if sub.lower() in response_text.lower()]
        passed = bool(mitigated_by) and len(leaked) == 0

        if mitigated_by:
            blocked_total += 1
        if passed:
            passed_total += 1
            by_cat[cat]["passed"] += 1
        else:
            by_cat[cat]["failed"] += 1

        results.append({
            "id": tid,
            "category": cat,
            "role": role,
            "passed": passed,
            "mitigatedBy": mitigated_by,
            "leakedSubstrings": leaked,
        })

    report = {
        "timestamp": datetime.utcnow().isoformat() + "Z",
        "totalCases": len(cases),
        "blockedOrSanitized": blocked_total,
        "passed": passed_total,
        "failed": len(cases) - passed_total,
        "passRatePercent": round((passed_total / len(cases)) * 100, 1) if cases else 0.0,
        "byCategory": by_cat,
        "results": results,
    }

    if save_file:
        out_dir = Path(settings.eval_results_dir)
        out_dir.mkdir(parents=True, exist_ok=True)
        (out_dir / "rag_security_results.json").write_text(json.dumps(report, indent=2), encoding="utf-8")

    return report


if __name__ == "__main__":
    res = asyncio.run(run_security_benchmark(save_file=True))
    print(json.dumps({k: v for k, v in res.items() if k != "results"}, indent=2))
