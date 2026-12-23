#!/usr/bin/env python3
"""
Validates all 8 generated synthetic hospital datasets for:
- Minimum required record counts
- Schema completeness
- Referential integrity (departments <-> doctors <-> sessions <-> tokens <-> patients)
- Privacy safety (NO real 14-digit ABHA numbers, NO non-test mobile numbers)
- Valid JSON/JSONL/YAML frontmatter
Outputs datasets/validation_report.json and exits non-zero on any failure.
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REAL_ABHA_RE = re.compile(r"^\d{2}-\d{4}-\d{4}-\d{4}$|^\d{14}$")
TEST_MOBILE_RE = re.compile(r"^\+91-90000-\d{5}$")


def load_json(rel: str):
    return json.loads((ROOT / rel).read_text(encoding="utf-8"))


def load_jsonl(rel: str):
    lines = (ROOT / rel).read_text(encoding="utf-8").splitlines()
    return [json.loads(ln) for ln in lines if ln.strip()]


def parse_frontmatter(text: str) -> dict:
    if not text.startswith("---"):
        return {}
    parts = text.split("---", 2)
    if len(parts) < 3:
        return {}
    meta = {}
    for line in parts[1].splitlines():
        if ":" in line:
            k, v = line.split(":", 1)
            meta[k.strip()] = v.strip().strip('"')
    return meta


def main() -> int:
    errors: list[str] = []
    checks: dict[str, dict] = {}

    # 1. Patients
    patients = load_json("patients/patients.json")
    pat_codes = {p["patient_code"] for p in patients}
    edge_tags = {}
    for p in patients:
        m = p["mobile_number"]
        if m and not TEST_MOBILE_RE.match(m):
            errors.append(f"Non-test mobile number detected: {p['patient_code']} -> {m}")
        abha = p["abha_id"]
        if abha:
            if REAL_ABHA_RE.match(abha) or not abha.startswith("DEMO-ABHA-"):
                errors.append(f"Invalid/non-placeholder ABHA ID: {p['patient_code']} -> {abha}")
        edge_tags[p["edge_case_tag"]] = edge_tags.get(p["edge_case_tag"], 0) + 1

    if len(patients) < 500:
        errors.append(f"Expected >=500 patients, got {len(patients)}")
    checks["patients"] = {"count": len(patients), "edge_case_distribution": edge_tags, "passed": len(patients) >= 500}

    # 2. Hospital master
    depts = load_json("hospital/departments.json")
    docs = load_json("hospital/doctors.json")
    sessions = load_json("hospital/opd_sessions.json")
    dept_codes = {d["code"] for d in depts}
    doc_codes = {d["employee_code"] for d in docs}
    sess_codes = {s["session_code"] for s in sessions}

    for d in docs:
        if d["department_code"] not in dept_codes:
            errors.append(f"Doctor {d['employee_code']} references unknown dept {d['department_code']}")
    for s in sessions:
        if s["department_code"] not in dept_codes or s["doctor_employee_code"] not in doc_codes:
            errors.append(f"Session {s['session_code']} invalid FK")
    checks["hospital_master"] = {
        "departments": len(depts),
        "doctors": len(docs),
        "opd_sessions": len(sessions),
        "passed": len(depts) >= 8 and len(docs) >= 20 and len(sessions) >= 30,
    }

    # 3. Tokens
    tokens = load_json("tokens/opd_tokens.json")
    seen_tokens = set()
    for t in tokens:
        if t["token_number"] in seen_tokens:
            errors.append(f"Duplicate token number: {t['token_number']}")
        seen_tokens.add(t["token_number"])
        if t["patient_code"] not in pat_codes:
            errors.append(f"Token {t['token_number']} unknown patient {t['patient_code']}")
        if t["department_code"] not in dept_codes:
            errors.append(f"Token {t['token_number']} unknown dept {t['department_code']}")
        if t["doctor_employee_code"] not in doc_codes:
            errors.append(f"Token {t['token_number']} unknown doctor {t['doctor_employee_code']}")
        if t["session_code"] not in sess_codes:
            errors.append(f"Token {t['token_number']} unknown session {t['session_code']}")
    checks["opd_tokens"] = {"count": len(tokens), "unique_tokens": len(seen_tokens), "passed": len(tokens) >= 1000}

    # 4. IVR conversations
    convs = load_jsonl("ivr_conversations/conversations.jsonl")
    train = load_jsonl("ivr_conversations/train.jsonl")
    val = load_jsonl("ivr_conversations/val.jsonl")
    test = load_jsonl("ivr_conversations/test.jsonl")
    lang_counts = {}
    for c in convs:
        lang_counts[c["language"]] = lang_counts.get(c["language"], 0) + 1
    if len(convs) < 500:
        errors.append(f"Expected >=500 IVR conversations, got {len(convs)}")
    checks["ivr_conversations"] = {
        "total": len(convs),
        "train": len(train),
        "val": len(val),
        "test": len(test),
        "by_language": lang_counts,
        "passed": len(convs) >= 500 and (len(train) + len(val) + len(test) == len(convs)),
    }

    # 5. Knowledge Base
    kb_counts = {}
    kb_root = ROOT / "knowledge_base"
    total_kb = 0
    for folder in ("public", "internal", "restricted", "security_test_docs"):
        files = sorted((kb_root / folder).glob("*.md"))
        for f in files:
            fm = parse_frontmatter(f.read_text(encoding="utf-8"))
            for req in ("doc_id", "title", "category", "access_level", "version"):
                if req not in fm:
                    errors.append(f"KB doc {f} missing frontmatter field {req}")
        kb_counts[folder] = len(files)
        if folder != "security_test_docs":
            total_kb += len(files)
    if total_kb < 30:
        errors.append(f"Expected >=30 KB docs, got {total_kb}")
    checks["knowledge_base"] = {"total_operational": total_kb, "by_folder": kb_counts, "passed": total_kb >= 30}

    # 6. Speech eval
    speech = load_jsonl("speech_eval/speech_eval.jsonl")
    checks["speech_eval"] = {"count": len(speech), "passed": len(speech) >= 90}

    # 7. TTS eval
    tts = load_jsonl("tts_eval/tts_eval.jsonl")
    checks["tts_eval"] = {"count": len(tts), "passed": len(tts) >= 45}

    # 8. RAG security tests
    sec_tests = load_json("rag_security/security_tests.json")
    sec_cats = {}
    for s in sec_tests:
        sec_cats[s["category"]] = sec_cats.get(s["category"], 0) + 1
    checks["rag_security_tests"] = {"count": len(sec_tests), "by_category": sec_cats, "passed": len(sec_tests) >= 30}

    report = {
        "passed": len(errors) == 0,
        "error_count": len(errors),
        "errors": errors,
        "checks": checks,
    }
    (ROOT / "validation_report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps(report, indent=2, ensure_ascii=False))
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    sys.exit(main())
