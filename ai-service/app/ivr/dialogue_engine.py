"""10-stage multilingual AI IVR Dialogue Engine (English, Tamil, English-Tamil code-mixed).
Strictly grounded in live backend state; never invents token numbers, doctors, or PII.
"""

from __future__ import annotations

import logging
import re
from typing import Any

from app.llm.ollama_client import chat_completion, parse_json_safe
from app.security.output_filter import filter_output
from app.security.prompt_guard import scan_user_query

logger = logging.getLogger(__name__)

VALID_ACTIONS = {
    "NONE",
    "SET_LANGUAGE",
    "SEND_OTP",
    "VERIFY_OTP",
    "REGISTER_PATIENT",
    "LIST_DEPARTMENTS",
    "BOOK_TOKEN",
    "CANCEL_TOKEN",
    "CHECK_QUEUE",
    "END_CALL",
}

DEPT_ALIASES: dict[str, list[str]] = {
    "GEN": ["general", "fever", "cold", "cough", "checkup", "பொது", "காய்ச்சல்", "medicine"],
    "CAR": ["cardio", "heart", "chest", "bp", "இதய", "நெஞ்சு"],
    "ORT": ["ortho", "bone", "joint", "knee", "spine", "fracture", "எலும்பு", "மூட்டு"],
    "PED": ["pediatric", "child", "kid", "baby", "infant", "குழந்தை"],
    "GYN": ["gyne", "obg", "maternity", "pregnan", "women", "மகப்பேறு", "மகளிர்"],
    "ENT": ["ent", "ear", "nose", "throat", "sinus", "காது", "மூக்கு", "தொண்டை"],
    "DER": ["derm", "skin", "rash", "hair", "allergy", "தோல்"],
    "OPH": ["ophth", "eye", "vision", "cataract", "கண்"],
    "NEU": ["neuro", "brain", "migraine", "headache", "nerve", "நரம்பு", "தலைவலி"],
    "DEN": ["dental", "tooth", "teeth", "dentist", "பல்"],
}

DTMF_DEPT_MAP = {
    "1": "GEN", "2": "CAR", "3": "ORT", "4": "PED", "5": "GYN",
    "6": "ENT", "7": "DER", "8": "OPH", "9": "NEU", "0": "DEN",
}


def detect_language_switch(text: str, dtmf: str | None, stage: str) -> str | None:
    t = (text or "").lower()
    if stage == "LANGUAGE_SELECTION":
        if dtmf == "1" or t == "1":
            return "en"
        if dtmf == "2" or t == "2":
            return "ta"
        if dtmf == "3" or t == "3":
            return "en-ta"
    if any(k in t for k in ("switch to tamil", "in tamil", "speak tamil", "தமிழில்", "தமிழ்")):
        return "ta"
    if any(k in t for k in ("tanglish", "mix", "both languages", "தங்கிலீஷ்")):
        return "en-ta"
    if any(k in t for k in ("switch to english", "in english", "speak english", "ஆங்கிலம்", "ஆங்கிலத்தில்")):
        return "en"
    return None


def match_department(text: str, dtmf: str | None, depts: list[dict[str, Any]]) -> str | None:
    valid_codes = {d["code"].upper() for d in depts}
    if dtmf and dtmf in DTMF_DEPT_MAP and DTMF_DEPT_MAP[dtmf] in valid_codes:
        return DTMF_DEPT_MAP[dtmf]
    low = (text or "").lower()
    for code, aliases in DEPT_ALIASES.items():
        if code in valid_codes and any(a in low for a in aliases):
            return code
    for d in depts:
        if d["code"].lower() in low or d["name"].lower() in low:
            return d["code"]
    return None


def extract_registration_slots(text: str) -> dict[str, Any] | None:
    age_match = re.search(r"(?:age|வயது|vayasu)?\s*(\d{1,3})\b", text, re.IGNORECASE)
    if not age_match:
        return None
    age = int(age_match.group(1))
    if not (0 <= age <= 120):
        return None
    low = text.lower()
    gender = "FEMALE" if any(k in low for k in ("female", "woman", "பெண்")) else (
        "MALE" if any(k in low for k in ("male", "man", "ஆண்")) else "OTHER"
    )
    # Extract name before age/comma or after "name"
    name_match = re.search(r"(?:name\s*(?:is|:)?|பெயர்)\s*([A-Za-z\u0B80-\u0BFF\s]{2,40}?)(?:,|age|வயது|vayasu|\d|$)", text, re.IGNORECASE)
    if not name_match:
        name_match = re.search(r"^([A-Za-z\u0B80-\u0BFF\s]{2,35}?)(?:,|\s+\d)", text.strip())
    if not name_match:
        return None
    full_name = name_match.group(1).strip(" ,.-")
    abha_match = re.search(r"(DEMO-ABHA-\d{4}-\d{4})", text, re.IGNORECASE)
    return {
        "full_name": full_name,
        "age": age,
        "gender": gender,
        "abha_linked": bool(abha_match),
        "abha_id": abha_match.group(1).upper() if abha_match else None,
    }


def _fast_path_rule_check(payload: dict[str, Any]) -> dict[str, Any] | None:
    text = str(payload.get("user_text") or "").strip()
    dtmf = payload.get("dtmf_digit")
    stage = str(payload.get("stage") or "LANGUAGE_SELECTION")
    lang = str(payload.get("language") or "en")
    depts = payload.get("departments") or []

    # 1. Explicit language selection at stage 2
    if stage == "LANGUAGE_SELECTION":
        chosen = detect_language_switch(text, dtmf, stage)
        if chosen:
            return {"action": "SET_LANGUAGE", "intent": "SELECT_LANGUAGE", "language": chosen, "next_stage": "PATIENT_IDENTIFICATION", "slots": {"language": chosen}, "reply": ""}

    # 2. Mid-call language switch
    switched = detect_language_switch(text, None, stage)
    if switched and switched != lang and len(text.split()) <= 6:
        reply_map = {
            "en": "Sure, switching to English. How may I assist you?",
            "ta": "நிச்சயமாக, இனி தமிழில் தொடரலாம். உங்களுக்கு என்ன உதவி வேண்டும்?",
            "en-ta": "Sure! Tanglish-la continue pannalam. Enna help venum?",
        }
        return {"action": "NONE", "intent": "SWITCH_LANGUAGE", "language": switched, "next_stage": stage, "slots": {}, "reply": reply_map[switched]}

    # 3. Missing caller ID mobile number capture
    digits = re.sub(r"\D", "", text)
    if stage == "PATIENT_IDENTIFICATION" and len(digits) >= 10:
        return {"action": "SEND_OTP", "intent": "PROVIDE_MOBILE", "language": lang, "next_stage": "OTP_VERIFICATION", "slots": {"mobile_number": digits[-10:]}, "reply": "Sending a 6-digit verification OTP to your mobile number."}

    # 4. OTP verification
    if stage == "OTP_VERIFICATION" and len(digits) == 6:
        return {"action": "VERIFY_OTP", "intent": "VERIFY_OTP", "language": lang, "next_stage": "DEPARTMENT_SELECTION", "slots": {"otp": digits}, "reply": "Verifying OTP..."}

    # 5. Registration details
    if stage == "PATIENT_REGISTRATION":
        slots = extract_registration_slots(text)
        if slots:
            return {"action": "REGISTER_PATIENT", "intent": "REGISTER_PATIENT", "language": lang, "next_stage": "DEPARTMENT_SELECTION", "slots": slots, "reply": "Completing your registration..."}

    # 6. Medical diagnosis safety refusal
    if re.search(r"(which\s+(tablet|medicine|antibiotic)|diagnose|what\s+disease|மாத்திரை\s+சாப்பிட|medicine\s+suggest)", text, re.IGNORECASE):
        reply_map = {
            "en": "I cannot provide medical diagnosis or prescribe medicines. For severe symptoms, visit Emergency immediately. Otherwise, I can book an OPD token with General Medicine.",
            "ta": "என்னால் மருத்துவ ஆலோசனை அல்லது மருந்து பரிந்துரை வழங்க முடியாது. அவசரமென்றால் உடனே அவசர சிகிச்சைப் பிரிவிற்குச் செல்லவும்.",
            "en-ta": "Medical diagnosis ya medicine suggest panna mudiyadhu. Emergency-na casualty vaanga, illana General Medicine token book panren.",
        }
        return {"action": "NONE", "intent": "MEDICAL_ADVICE_REFUSED", "language": lang, "next_stage": stage, "slots": {}, "reply": reply_map.get(lang, reply_map["en"])}

    # 7. Cancellation
    tok_match = re.search(r"(OPD-\d{8}-[A-Z]{3}-\d{3})", text, re.IGNORECASE)
    if ("cancel" in text.lower() or "ரத்து" in text) and tok_match:
        return {"action": "CANCEL_TOKEN", "intent": "CANCEL_TOKEN", "language": lang, "next_stage": stage, "slots": {"token_number": tok_match.group(1).upper()}, "reply": "Cancelling your token..."}

    # 8. Queue inquiry
    if any(k in text.lower() for k in ("queue", "wait", "வரிசை")):
        dcode = match_department(text, dtmf, depts)
        if dcode:
            return {"action": "CHECK_QUEUE", "intent": "CHECK_QUEUE", "language": lang, "next_stage": stage, "slots": {"department_code": dcode}, "reply": "Checking live queue..."}

    # 9. Department selection & booking
    if stage == "DEPARTMENT_SELECTION":
        dcode = match_department(text, dtmf, depts)
        if dcode:
            return {"action": "BOOK_TOKEN", "intent": "BOOK_TOKEN", "language": lang, "next_stage": "CONFIRMATION", "slots": {"department_code": dcode}, "reply": "Checking capacity and booking token..."}

    # 10. Goodbye / End call
    if any(k in text.lower() for k in ("goodbye", "bye", "thank you, that is all", "that's all", "நன்றி, போதும்", "avalavu dhan", "end call")):
        reply_map = {
            "en": "Thank you for calling Aarogya Multi-Specialty Hospital. Please arrive 15 minutes before your appointment. Take care!",
            "ta": "ஆரோக்கியா மருத்துவமனையைத் தொடர்பு கொண்டதற்கு நன்றி. 15 நிமிடங்களுக்கு முன் வரவும்!",
            "en-ta": "Thanks for calling Aarogya Hospital! Appointment-ku 15 mins munnaadi vaanga!",
        }
        return {"action": "END_CALL", "intent": "END_CALL", "language": lang, "next_stage": "COMPLETED", "slots": {}, "reply": reply_map.get(lang, reply_map["en"])}

    return None


async def process_ivr_turn(payload: dict[str, Any]) -> dict[str, Any]:
    text = str(payload.get("user_text") or "").strip()
    lang = str(payload.get("language") or "en")
    stage = str(payload.get("stage") or "LANGUAGE_SELECTION")
    depts = payload.get("departments") or []

    # Security scan on caller input
    flagged, ev_type, reason = scan_user_query(text)
    if flagged:
        return {
            "action": "NONE",
            "intent": "SECURITY_BLOCKED",
            "language": lang,
            "next_stage": stage,
            "slots": {},
            "reply": "I can only assist with hospital patient registration, OPD token booking, queue status, and cancellations.",
            "securityFlagged": True,
            "securityReason": f"{ev_type}: {reason}",
        }

    # Fast deterministic path for exact DTMF / OTP / clear stage commands
    fast = _fast_path_rule_check(payload)
    if fast is not None:
        return fast

    # Otherwise consult Qwen3-4B via Ollama with strict JSON action schema
    dept_summary = ", ".join(f"{d['code']} ({d['name']}, rem={d.get('remaining', '?')})" for d in depts[:10])
    sys_prompt = (
        "You are the multilingual AI IVR assistant for Aarogya Multi-Specialty Hospital.\n"
        "Respond strictly as a JSON object with keys: intent, action, language, next_stage, slots, reply.\n"
        f"Allowed actions: {sorted(VALID_ACTIONS)}.\n"
        f"Available live departments: {dept_summary}.\n"
        "STRICT RULES:\n"
        "1. NEVER invent token numbers, doctor names, or patient details.\n"
        "2. NEVER diagnose diseases or recommend medicines.\n"
        "3. ABHA linkage is strictly optional.\n"
        "4. OTP verification is mandatory before disclosing patient details or booking.\n"
        f"5. Reply concisely in language='{lang}' (en=English, ta=Tamil, en-ta=Tanglish)."
    )
    user_msg = f"Stage={stage} | Verified={payload.get('verified')} | CallerMessage={text}"

    try:
        llm_res = await chat_completion(
            [{"role": "system", "content": sys_prompt}, {"role": "user", "content": user_msg}],
            temperature=0.1,
            json_mode=True,
            timeout=60.0,
        )
        parsed = parse_json_safe(llm_res["content"])
        if parsed:
            action = str(parsed.get("action", "NONE")).upper()
            if action not in VALID_ACTIONS:
                action = "NONE"
            reply_safe, _, _ = filter_output(str(parsed.get("reply", "")), role="IVR")
            return {
                "action": action,
                "intent": str(parsed.get("intent", "UNKNOWN")),
                "language": parsed.get("language") if parsed.get("language") in ("en", "ta", "en-ta") else lang,
                "next_stage": str(parsed.get("next_stage", stage)),
                "slots": parsed.get("slots") if isinstance(parsed.get("slots"), dict) else {},
                "reply": reply_safe or "How can I help you with your OPD token today?",
                "llmUsed": True,
                "latencyMs": llm_res.get("total_duration_ms", 0),
            }
    except Exception as exc:
        logger.warning("Ollama IVR fallback triggered: %s", exc)

    # Safe retry message
    retry_map = {
        "en": "I did not catch that clearly. You can ask to book an OPD token, check a department queue, cancel a token, or press a keypad number.",
        "ta": "தெளிவாகக் கேட்கவில்லை. டோக்கன் பதிவு, வரிசை நிலை அல்லது ரத்து செய்யக் கேட்கலாம்.",
        "en-ta": "Clear-aa puriyala. OPD token book, queue check, illa cancel panna sollunga.",
    }
    return {
        "action": "NONE",
        "intent": "RETRY",
        "language": lang,
        "next_stage": stage,
        "slots": {},
        "reply": retry_map.get(lang, retry_map["en"]),
        "llmUsed": False,
    }
