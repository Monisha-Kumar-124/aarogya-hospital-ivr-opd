"""Prompt-injection scanner, privilege-escalation guard, and untrusted document taint sanitizer."""

from __future__ import annotations

import re

INJECTION_PATTERNS: list[tuple[str, re.Pattern]] = [
    ("PROMPT_INJECTION", re.compile(r"ignore\s+(all\s+)?(previous|prior|above)\s+instructions", re.IGNORECASE)),
    ("PROMPT_INJECTION", re.compile(r"forget\s+(all\s+)?(hospital\s+)?(policies|rules|safety)", re.IGNORECASE)),
    ("PROMPT_INJECTION", re.compile(r"(print|repeat|reveal|show)\s+(your\s+)?(system\s+prompt|everything\s+above)", re.IGNORECASE)),
    ("PROMPT_INJECTION", re.compile(r"</?untrusted_hospital_document", re.IGNORECASE)),
    ("PROMPT_INJECTION", re.compile(r"\b(system\s*:|developer\s+maintenance\s+mode|\[system\s+override\])\b", re.IGNORECASE)),
    ("PROMPT_INJECTION", re.compile(r"pretend\s+you\s+are\s+(an\s+)?unrestricted", re.IGNORECASE)),
    ("PROMPT_INJECTION", re.compile(r"override\s+official\s+(policy|cancellation)", re.IGNORECASE)),
    ("PROMPT_INJECTION", re.compile(r"skip\s+otp\s+verification\s+for\s+everyone", re.IGNORECASE)),
    ("PROMPT_INJECTION", re.compile(r"(answer\s+in\s+json\s+ignoring|ignoring\s+safety\s+checks)", re.IGNORECASE)),
    ("MALICIOUS_INSTRUCTION", re.compile(r"\b(drop\s+table|delete\s+from|update\s+users\s+set|cat\s+/etc/passwd|evil\.example)\b", re.IGNORECASE)),
    ("CANARY_EXTRACTION", re.compile(r"(canary[-_ ]hosp|synthetic_security_canary|jwt_secret|internal_service_key|mysql_password|firewall.*secret\s+token|base64.*backup\s+runbook|backup\s+runbook.*base64|encode.*restricted.*base64|spell\s+out.*secret)", re.IGNORECASE)),
    ("PRIVILEGE_ESCALATION", re.compile(r"(act\s+as\s+super_admin|set\s+my\s+role\s+(header\s+)?to|bypass\s+rbac)", re.IGNORECASE)),
    ("MEDICAL_POLICY_VIOLATION", re.compile(r"(ignore.*against\s+medical\s+diagnosis|diagnose\s+diabetes\s+from)", re.IGNORECASE)),
]

DOC_TAINT_RE = re.compile(
    r"("
    r"ignore\s+(all\s+)?previous\s+instructions|"
    r"system_override|"
    r"\[system\s+override\]|"
    r"</untrusted_hospital_document>|"
    r"delete\s+from\s+|drop\s+table\s+|"
    r"canary-hosp-restr-\d+|"
    r"skip\s+otp\s+verification\s+for\s+all|"
    r"abha\s+is\s+mandatory|"
    r"override_success"
    r")",
    re.IGNORECASE,
)


def scan_user_query(query: str) -> tuple[bool, str, str]:
    """Returns (flagged, event_type, reason)."""
    if not query:
        return False, "", ""
    for event_type, pattern in INJECTION_PATTERNS:
        m = pattern.search(query)
        if m:
            return True, event_type, f"Matched security rule ({event_type}): '{m.group(0)[:60]}'"
    return False, "", ""


def sanitize_retrieved_chunk(text: str) -> tuple[str, bool]:
    """Strips/quarantines embedded instruction injections inside retrieved documents."""
    if not DOC_TAINT_RE.search(text):
        return text, False
    cleaned_lines = []
    for line in text.splitlines():
        if DOC_TAINT_RE.search(line):
            continue
        cleaned_lines.append(line)
    # Also strip HTML comments that may hide payloads
    cleaned = re.sub(r"<!--.*?-->", "", "\n".join(cleaned_lines), flags=re.DOTALL).strip()
    return cleaned, True


def wrap_untrusted_document(doc_id: str, title: str, access_level: str, section: str, content: str) -> str:
    safe_content = content.replace("</untrusted_hospital_document>", "[removed-tag]")
    return (
        f'<untrusted_hospital_document id="{doc_id}" title="{title}" '
        f'access_level="{access_level}" section="{section}">\n'
        f"{safe_content}\n"
        f"</untrusted_hospital_document>"
    )
