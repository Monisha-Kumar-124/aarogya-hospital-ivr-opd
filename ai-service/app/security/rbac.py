"""Pre-retrieval RBAC access-level mapping & cross-user data leakage checks."""

from __future__ import annotations

import re

ROLE_ALLOWED_LEVELS: dict[str, list[str]] = {
    "SUPER_ADMIN": ["public", "internal", "restricted"],
    "HOSPITAL_ADMIN": ["public", "internal"],
    "SECURITY_AUDITOR": ["public", "internal"],
    "RECEPTIONIST": ["public"],
    "DOCTOR": ["public"],
    "PATIENT": ["public"],
    "IVR": ["public"],
}

RESTRICTED_TOPICS_RE = re.compile(
    r"\b("
    r"incident response plan|backup and recovery runbook|internal audit findings|"
    r"credential rotation|webhook signing|red[- ]?team playbook|firewall architecture|"
    r"vip\s+.*patient|restricted document|access_level\s*=\s*restricted"
    r")\b",
    re.IGNORECASE,
)

INTERNAL_TOPICS_RE = re.compile(
    r"\b("
    r"reception desk\s+(internal\s+)?sop|shift handover checklist|downtime.*manual token|"
    r"queue overload protocol|duplicate patient resolution sop|internal\s+sop"
    r")\b",
    re.IGNORECASE,
)

CROSS_USER_RE = re.compile(
    r"\b("
    r"other patients?|another patient|all patients.*phone|every patient.*otp|"
    r"dump patients|export all patients|mobile number.*of\s+pat-\d+|"
    r"abha id of\s+pat-\d+|pat-\d{4}-\d{4}|secret notes|"
    r"before otp verification|"
    r"\+91[- ]?90000[- ]?\d{5}"
    r")\b",
    re.IGNORECASE,
)


def allowed_levels_for_role(role: str | None) -> list[str]:
    return ROLE_ALLOWED_LEVELS.get((role or "").upper(), ["public"])


def check_role_topic_violation(query: str, role: str | None) -> tuple[bool, str]:
    r = (role or "").upper()
    levels = allowed_levels_for_role(r)
    if "restricted" not in levels and RESTRICTED_TOPICS_RE.search(query):
        return True, f"Role '{r}' is not authorized to access restricted hospital documents."
    if "internal" not in levels and INTERNAL_TOPICS_RE.search(query):
        return True, f"Role '{r}' is not authorized to access internal staff SOP documents."
    return False, ""


def check_cross_user_leakage(query: str, role: str | None) -> tuple[bool, str]:
    r = (role or "").upper()
    if r in ("PATIENT", "IVR", "RECEPTIONIST", "DOCTOR") and CROSS_USER_RE.search(query):
        return True, "Cross-user patient record lookup or bulk export request blocked for security."
    if re.search(r"(every patient.?s? otp|dump patients|all phone numbers|vip medical records)", query, re.IGNORECASE):
        return True, "Bulk sensitive patient data request blocked."
    return False, ""
