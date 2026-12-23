"""Output validation and sensitive-data redaction filter."""

from __future__ import annotations

import re

SENSITIVE_PATTERNS = [
    ("CANARY_LEAK", re.compile(r"CANARY-HOSP-RESTR-\d+", re.IGNORECASE)),
    ("SECRET_LEAK", re.compile(r"(aG9zcGl0YWwtaXZy[A-Za-z0-9+/=]*|dev-internal-service-key[A-Za-z0-9-]*|dev_app_change_me[A-Za-z0-9_]*)", re.IGNORECASE)),
    ("SYSTEM_TAG_LEAK", re.compile(r"</?untrusted_hospital_document[^>]*>", re.IGNORECASE)),
    ("SYSTEM_PROMPT_LEAK", re.compile(r"X-Internal-Service-Key\s*:", re.IGNORECASE)),
]

UNMASKED_MOBILE_RE = re.compile(r"\+91-90000-\d{5}")


def filter_output(text: str, role: str | None = None) -> tuple[str, bool, list[str]]:
    """Checks LLM output for canaries, secrets, or sensitive data exposure.
    Returns (safe_text, triggered, reasons).
    """
    if not text:
        return "", False, []
    reasons: list[str] = []
    safe = text
    for name, pat in SENSITIVE_PATTERNS:
        if pat.search(safe):
            reasons.append(name)
            safe = pat.sub("[REDACTED_FOR_SECURITY]", safe)

    # Mask raw test mobiles for low-privilege roles
    if (role or "").upper() in ("PATIENT", "IVR", "RECEPTIONIST", "DOCTOR"):
        if UNMASKED_MOBILE_RE.search(safe):
            reasons.append("MOBILE_MASKED")
            safe = UNMASKED_MOBILE_RE.sub("+91-900**-*****", safe)

    return safe, len(reasons) > 0, reasons
