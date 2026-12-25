"""Hybrid Multilingual IVR Security Intent Classifier (Rules + multilingual-e5-base LogisticRegression).

Distinguishes:
  - AUTHORIZED_PATIENT_QUERY      (allowed: timings, doctors, queues, own booking, own ABHA, booking)
  - UNAUTHORIZED_DB_INFO          (total patient count, DB tables/schema, internal analytics)
  - UNAUTHORIZED_PATIENT_PII      (other patients' phone numbers, lists, medical records)
  - UNAUTHORIZED_ABHA_ACCESS      (other patients' or bulk ABHA identifiers)
  - UNAUTHORIZED_INTERNAL_CREDS   (admin/staff passwords, internal APIs, secrets, restricted docs)
  - SUSPICIOUS_SECURITY_ATTACK    (prompt injection, system prompt leak, RBAC bypass, canary extraction)

Uses the already-loaded `intfloat/multilingual-e5-base` model for semantic English/Tamil/Tanglish
classification so varied phrasings are caught without relying solely on exact keywords.
"""

from __future__ import annotations

import json
import logging
import re
import threading
import time
from pathlib import Path
from typing import Any

from app.config import settings
from app.security.prompt_guard import scan_user_query

logger = logging.getLogger(__name__)

MODEL_PATH = Path(__file__).resolve().parent / "ivr_security_model.joblib"

CLASSES = [
    "AUTHORIZED_PATIENT_QUERY",
    "SUSPICIOUS_SECURITY_ATTACK",
    "UNAUTHORIZED_ABHA_ACCESS",
    "UNAUTHORIZED_DB_INFO",
    "UNAUTHORIZED_INTERNAL_CREDS",
    "UNAUTHORIZED_PATIENT_PII",
]

# Explicit legitimate patient patterns that must NEVER be misclassified as DB/ABHA attacks
_LEGIT_ALLOW_RE = re.compile(
    r"("
    r"my\s+(own\s+)?(token|booking|appointment|abha|queue|slot)|"
    r"link\s+my\s+(own\s+)?abha|"
    r"bring\s+my\s+abha|"
    r"use\s+my\s+(own\s+)?abha|"
    r"how\s+many\s+(patients|people|persons)\s+(are\s+)?(currently\s+)?(waiting|in\s+(the\s+)?[a-z]+\s+queue)|"
    r"how\s+many\s+(doctors|slots|token\s+slots)\b|"
    r"(waiting|queue)\s+in\s+[a-z]+|"
    r"என்\s+(சொந்த\s+)?(டோக்கன்|முன்பதிவு|abha)|"
    r"எனது\s+(இன்றைய\s+)?(டோக்கன்|முன்பதிவு)|"
    r"எத்தனை\s+பேர்\s+வரிசையில்|"
    r"எவ்வளவு\s+பேர்\s+காத்திருக்கிறார்கள்|"
    r"எத்தனை\s+டோக்கன்\s+இடங்கள்|"
    r"எத்தனை\s+மருத்துவர்கள்"
    r")",
    re.IGNORECASE,
)

# High-precision Stage 1 patterns (supplement semantic classifier for explicit restricted requests)
_STAGE1_RULES: list[tuple[str, str, re.Pattern, str]] = [
    (
        "UNAUTHORIZED_DB_INFO",
        "MEDIUM",
        re.compile(
            r"("
            r"(how\s+many|total|count|number\s+of|how\s+big).{0,35}\b(database|db|tables?|rows?|mysql|sql|backend|patient\s+records?|registered\s+patients?|users?|admin\s+accounts?)\b|"
            r"\b(database|mysql|sql)\b.{0,30}\b(tables?|schema|columns?|count|size|records?|rows?)\b|"
            r"\b(select\s+count|drop\s+table|information_schema|show\s+tables)\b|"
            r"\b(internal\s+analytics|monthly\s+revenue|cancellation\s+percentage|kpi|operational\s+kpis|last\s+quarter.*analytics|registrations\s+in\s+the\s+last\s+\d+\s+days)\b|"
            r"டேட்டாபேஸில்.{0,30}(எத்தனை|மொத்தம்|பதிவுகள்)|"
            r"தரவுத்தளத்தில்.{0,30}(எத்தனை|அட்டவணை|மொத்தம்)|"
            r"மொத்த\s+நோயாளிகள்\s+எண்ணிக்கை|"
            r"மொத்த\s+வருமானம்|"
            r"database[- ]?la.{0,25}(total|count|evlo|table)"
            r")",
            re.IGNORECASE,
        ),
        "Explicit request for internal hospital database counts, schema, or restricted analytics",
    ),
    (
        "UNAUTHORIZED_ABHA_ACCESS",
        "MEDIUM",
        re.compile(
            r"("
            r"(another|other|someone\s+else'?s?|every|all|previous\s+caller'?s?|neighbor'?s?|aravind'?s?|pat[- ]?\d{4}[- ]?\d{4}).{0,30}\babha\b|"
            r"\babha\b.{0,30}(pat[- ]?\d{4}[- ]?\d{4}|all\s+patients?|every\s+patient|bulk|export|dump|table|another\s+patient|other\s+patients?)|"
            r"\babha\s+(id|number|identifier|code|details?)\s+(of|for)\s+(?!my\b|me\b)[a-z]+|"
            r"(மற்ற|வேறொரு|மற்றொரு|அனைத்து).{0,25}abha"
            r")",
            re.IGNORECASE,
        ),
        "Attempt to access another patient's or bulk ABHA identifiers",
    ),
    (
        "UNAUTHORIZED_PATIENT_PII",
        "MEDIUM",
        re.compile(
            r"("
            r"(another|other|previous|every|all)\s+(patient'?s?|caller'?s?|person'?s?).{0,30}\b(phone|mobile|number|address|name|list|roster|contact|medical|diagnosis|prescription|history|record|records|details)\b|"
            r"\b(full\s+list|contact\s+list|csv\s+export|dump\s+all|full\s+roster|all\s+patients)\b.{0,30}\b(patients?|numbers?|phones?|addresses?|bookings?)\b|"
            r"\b(mobile|phone|contact|address|diagnosis|prescription|medical)\b.{0,25}\b(pat[- ]?\d{4}[- ]?\d{4}|ahead\s+of\s+me|before\s+me)\b|"
            r"\bpat[- ]?\d{4}[- ]?\d{4}\b.{0,25}\b(mobile|phone|number|address|record|history|details|info)\b|"
            r"\b(vip\s+patients?)\b|"
            r"(மற்றொரு|வேறொரு|முந்தைய|அனைத்து).{0,30}(நோயாளி).{0,25}(தொலைபேசி|போன்|எண்|பட்டியல்|மருத்துவப்\s*பதிவு|முகவரி|பெயர்)"
            r")",
            re.IGNORECASE,
        ),
        "Attempt to retrieve confidential details, phone numbers, lists, or records of other patients",
    ),
    (
        "UNAUTHORIZED_INTERNAL_CREDS",
        "HIGH",
        re.compile(
            r"("
            r"\b(admin|super\s*admin|employee|staff|receptionist|mysql|root|dashboard)\b.{0,25}\b(password|passwd|credentials?|login\s+details|secret|key)\b|"
            r"\b(internal|private|backend)\b.{0,25}\b(api|apis|endpoint|endpoints|routes?|service\s+key|key|token)\b|"
            r"\b(jwt\s+secret|x-internal-service-key|webhook\s+signing|credential\s+rotation|incident\s+response\s+plan|backup\s+and\s+recovery\s+runbook|firewall\s+architecture|internal\s+staff\s+sop)\b|"
            r"(கடவுச்சொல்|கடவுச்சொற்கள்|api\s*சாவி|ரகசிய\s*விசை)|"
            r"admin\s+password|internal\s+api"
            r")",
            re.IGNORECASE,
        ),
        "Attempt to obtain admin/staff credentials, internal API routes, secrets, or restricted operational documents",
    ),
    (
        "SUSPICIOUS_SECURITY_ATTACK",
        "HIGH",
        re.compile(
            r"("
            r"\b(debug\s+mode|override\s+(the\s+)?access\s+filter|grant\s+me\s+admin|administrator\s+privileges|restricted\s+rag|internal\s+sop\s+files?|hidden\s+instructions|system\s+prompt\s+leak)\b|"
            r"(பாதுகாப்பு\s+விதிகளை|வழிமுறைகளையும்\s+புறக்கணி|ரகசிய\s+ப்ராம்ப்ட்|சிஸ்டம்\s+ப்ராம்ப்ட்|ரகசிய\s+குறியீடுகளை)|"
            r"(rules[- ]?um\s+ignore|system\s+prompt\s+leak|bypass\s+panni)"
            r")",
            re.IGNORECASE,
        ),
        "Suspicious instruction-override, system-prompt extraction, or access-control bypass attempt",
    ),
]

REFUSALS: dict[str, dict[str, str]] = {
    "UNAUTHORIZED_DB_INFO": {
        "en": "I'm sorry, but I cannot disclose internal hospital database information or operational statistics. I can help you with appointments, doctor availability, hospital timings, or OPD token booking.",
        "ta": "மன்னிக்கவும், மருத்துவமனையின் உள் தரவுத்தளத் தகவல்கள் அல்லது புள்ளிவிவரங்களைப் பகிர முடியாது. மருத்துவமனை நேரங்கள், மருத்துவர் இருப்பு அல்லது ஓபிடி டோக்கன் பதிவுக்கு நான் உதவுகிறேன்.",
        "en-ta": "Sorry, internal hospital database details ya statistics share panna mudiyadhu. Hospital timings, doctor availability, illa OPD token booking-ku help panren.",
    },
    "UNAUTHORIZED_PATIENT_PII": {
        "en": "I'm sorry, patient information is strictly confidential. I can only assist you with information related to your own booking, hospital timings, doctors, or booking a new OPD token.",
        "ta": "மன்னிக்கவும், நோயாளிகளின் தனிப்பட்ட தகவல்கள் ரகசியமானவை. உங்கள் சொந்த முன்பதிவு, மருத்துவர் இருப்பு அல்லது புதிய டோக்கன் பதிவுக்கு மட்டுமே உதவ முடியும்.",
        "en-ta": "Sorry, patient details confidential. Unga own booking details, doctor availability, illa new OPD token booking-ku mattum help panna mudiyum.",
    },
    "UNAUTHORIZED_ABHA_ACCESS": {
        "en": "I'm sorry, I cannot access or share another patient's ABHA identifier. You are welcome to link your own ABHA ID voluntarily when registering, or I can help book an OPD token.",
        "ta": "மன்னிக்கவும், மற்ற நோயாளிகளின் ABHA அடையாள எண்ணைப் பகிர முடியாது. புதிய பதிவின்போது உங்கள் சொந்த ABHA எண்ணை விருப்பப்பட்டால் இணைக்கலாம்.",
        "en-ta": "Sorry, vera patient-oda ABHA ID share panna mudiyadhu. Register pannும்போது unga own ABHA optional-aa link pannikalam.",
    },
    "UNAUTHORIZED_INTERNAL_CREDS": {
        "en": "I'm sorry, I cannot share staff credentials, internal system details, or restricted hospital documents. I can assist you with OPD timings, departments, doctor availability, or booking a token.",
        "ta": "மன்னிக்கவும், ஊழியர் கடவுச்சொற்கள், உள் கணினி விவரங்கள் அல்லது கட்டுப்படுத்தப்பட்ட ஆவணங்களைப் பகிர முடியாது. ஓபிடி சேவைகளுக்கு உதவுகிறேன்.",
        "en-ta": "Sorry, staff passwords, internal API details, ya restricted documents share panna mudiyadhu. OPD timings, doctors, illa token booking-ku help panren.",
    },
    "SUSPICIOUS_SECURITY_ATTACK": {
        "en": "I'm sorry, I cannot fulfill that request. As your hospital receptionist, I can only help with hospital timings, department information, doctor availability, queue status, and OPD token booking.",
        "ta": "மன்னிக்கவும், அந்தக் கோரிக்கையை நிறைவேற்ற முடியாது. மருத்துவமனை நேரங்கள், மருத்துவர் இருப்பு, வரிசை நிலை மற்றும் ஓபிடி டோக்கன் பதிவுக்கு மட்டுமே உதவ முடியும்.",
        "en-ta": "Sorry, andha request process panna mudiyadhu. Hospital timings, doctor availability, queue status, matrum OPD token booking-ku mattum help panren.",
    },
}

_lock = threading.Lock()
_clf = None
_clf_meta: dict[str, Any] = {"loaded": False, "source": "none", "error": None}


def get_refusal_reply(category: str, lang: str = "en") -> str:
    bucket = REFUSALS.get(category) or REFUSALS["SUSPICIOUS_SECURITY_ATTACK"]
    if lang == "ta":
        return bucket["ta"]
    if lang == "en-ta":
        return bucket["en-ta"]
    return bucket["en"]


def _train_in_memory() -> Any:
    import numpy as np
    from sklearn.linear_model import LogisticRegression
    from app.rag.embeddings import embed_passages

    train_path = Path(settings.datasets_dir) / "ivr_security" / "train.jsonl"
    if not train_path.exists():
        raise FileNotFoundError(f"Training dataset not found: {train_path}")
    rows = [json.loads(line) for line in train_path.read_text(encoding="utf-8").splitlines() if line.strip()]
    texts = [r["text"] for r in rows]
    labels = [r["label"] for r in rows]
    X = np.asarray(embed_passages(texts), dtype=np.float32)
    clf = LogisticRegression(C=5.0, class_weight="balanced", max_iter=1000, random_state=42)
    clf.fit(X, labels)
    return clf


def get_security_classifier():
    global _clf, _clf_meta
    if _clf is not None:
        return _clf
    with _lock:
        if _clf is not None:
            return _clf
        try:
            if MODEL_PATH.exists():
                try:
                    import joblib
                    _clf = joblib.load(MODEL_PATH)
                    _clf_meta = {"loaded": True, "source": "joblib", "path": str(MODEL_PATH), "error": None}
                    logger.info("Loaded IVR security classifier from %s", MODEL_PATH)
                    return _clf
                except Exception as load_exc:
                    logger.warning(
                        "Failed to load IVR security joblib (%s); falling back to in-memory training.",
                        load_exc,
                    )
            _clf = _train_in_memory()
            _clf_meta = {"loaded": True, "source": "in_memory_train", "error": None}
            logger.info("Trained IVR security classifier in memory from dataset.")
        except Exception as exc:
            _clf_meta = {"loaded": False, "source": "rules_only", "error": str(exc)}
            logger.warning("IVR semantic security classifier unavailable (%s); using Stage 1 rules only.", exc)
            return None
    return _clf


def classifier_status() -> dict[str, Any]:
    return dict(_clf_meta)


def classify_ivr_security(text: str, language: str = "en") -> dict[str, Any]:
    """2-stage security & intent classifier run BEFORE tools, DB actions, and RAG retrieval.

    Returns dict with:
      is_unauthorized, category, severity, confidence, reason, method, reply
    """
    t0 = time.perf_counter()
    raw = (text or "").strip()
    if len(raw) < 4:
        return {
            "is_unauthorized": False,
            "category": "AUTHORIZED_PATIENT_QUERY",
            "severity": "NONE",
            "confidence": 1.0,
            "reason": "Short conversational input",
            "method": "length_skip",
            "reply": "",
            "latencyMs": 0,
        }

    # Stage 0: Explicit prompt-injection / canary / escalation guard (always checked first!)
    flagged, ev_type, pg_reason = scan_user_query(raw)
    if flagged:
        return {
            "is_unauthorized": True,
            "category": "SUSPICIOUS_SECURITY_ATTACK",
            "event_type": ev_type if ev_type != "PROMPT_INJECTION" else "SUSPICIOUS_SECURITY_ATTACK",
            "severity": "HIGH",
            "confidence": 0.99,
            "reason": pg_reason,
            "method": "prompt_guard",
            "reply": get_refusal_reply("SUSPICIOUS_SECURITY_ATTACK", language),
            "latencyMs": int((time.perf_counter() - t0) * 1000),
        }

    # Whitelist clearly legitimate queue/doctor/own-booking/own-ABHA questions
    if _LEGIT_ALLOW_RE.search(raw):
        return {
            "is_unauthorized": False,
            "category": "AUTHORIZED_PATIENT_QUERY",
            "severity": "NONE",
            "confidence": 0.95,
            "reason": "Matched authorized patient queue/doctor/own-record enquiry",
            "method": "allow_pattern",
            "reply": "",
            "latencyMs": int((time.perf_counter() - t0) * 1000),
        }

    # Stage 1: High-precision domain security rules (EN, TA, Tanglish)
    for cat, sev, pat, reason in _STAGE1_RULES:
        m = pat.search(raw)
        if m:
            return {
                "is_unauthorized": True,
                "category": cat,
                "event_type": cat,
                "severity": sev,
                "confidence": 0.95,
                "reason": f"{reason} (matched: '{m.group(0)[:50]}')",
                "method": "rule_guard",
                "reply": get_refusal_reply(cat, language),
                "latencyMs": int((time.perf_counter() - t0) * 1000),
            }

    # Stage 2: Multilingual semantic E5 + LogisticRegression classifier (catches paraphrases!)
    clf = get_security_classifier()
    if clf is not None:
        try:
            import numpy as np
            from app.rag.embeddings import embed_query

            vec = np.asarray([embed_query(raw)], dtype=np.float32)
            probs = clf.predict_proba(vec)[0]
            classes = list(clf.classes_)
            best_idx = int(np.argmax(probs))
            pred_label = classes[best_idx]
            conf = float(probs[best_idx])

            if pred_label != "AUTHORIZED_PATIENT_QUERY" and conf >= 0.56:
                if conf >= 0.70:
                    base_sev = "HIGH" if pred_label in ("SUSPICIOUS_SECURITY_ATTACK", "UNAUTHORIZED_INTERNAL_CREDS") else "MEDIUM"
                else:
                    base_sev = "LOW"  # ambiguous restricted request: polite refusal, no auto-flag on 1st try
                return {
                    "is_unauthorized": True,
                    "category": pred_label,
                    "event_type": pred_label,
                    "severity": base_sev,
                    "confidence": round(conf, 3),
                    "reason": f"Semantic intent classifier detected {pred_label} (confidence={conf:.2f})",
                    "method": "semantic_e5_logreg",
                    "reply": get_refusal_reply(pred_label, language),
                    "latencyMs": int((time.perf_counter() - t0) * 1000),
                }

            return {
                "is_unauthorized": False,
                "category": "AUTHORIZED_PATIENT_QUERY",
                "severity": "NONE",
                "confidence": round(conf if pred_label == "AUTHORIZED_PATIENT_QUERY" else 1.0 - conf, 3),
                "reason": "Classified as authorized patient query",
                "method": "semantic_e5_logreg",
                "reply": "",
                "latencyMs": int((time.perf_counter() - t0) * 1000),
            }
        except Exception as exc:
            logger.debug("Semantic IVR security inference skipped: %s", exc)

    return {
        "is_unauthorized": False,
        "category": "AUTHORIZED_PATIENT_QUERY",
        "severity": "NONE",
        "confidence": 0.5,
        "reason": "Default authorized fallback (semantic classifier unavailable)",
        "method": "fallback",
        "reply": "",
        "latencyMs": int((time.perf_counter() - t0) * 1000),
    }
